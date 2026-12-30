package br.app.guardasenhas

import android.app.Activity
import android.app.Application
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.app.guardasenhas.crypto.BiometricKey
import br.app.guardasenhas.crypto.Bip39
import br.app.guardasenhas.crypto.DecodedWords
import br.app.guardasenhas.crypto.MasterPassword
import br.app.guardasenhas.crypto.WordList
import br.app.guardasenhas.vault.Entry
import br.app.guardasenhas.vault.Vault
import br.app.guardasenhas.vault.VaultDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher

sealed interface Screen {
    data object Loading : Screen
    data object Damaged : Screen
    data object Welcome : Screen

    /** [wordCount] nulo para um cofre só com senha mestra. */
    class NewPassword(val wordCount: Int?) : Screen
    class ShowWords(val words: List<String>) : Screen

    /** Posições a conferir, contando do zero. */
    class ConfirmWords(val words: List<String>, val positions: List<Int>) : Screen

    /** [askNow]: já abre o pedido de digital. Falso para quem acabou de trancar ou voltar. */
    class Locked(
        val fingerprintWorks: Boolean,
        val hasPassword: Boolean,
        val hasWords: Boolean,
        val askNow: Boolean,
    ) : Screen
    data object EnterPassword : Screen
    data object EnterWords : Screen
    data object Entries : Screen
    class Details(val id: String) : Screen

    /** [entry] nulo para uma senha nova. */
    class Edit(val entry: Entry?) : Screen
}

sealed interface Message {
    class Resource(@param:StringRes val id: Int, vararg val args: Any) : Message
    class Text(val text: String) : Message
    data object NoFingerprintEnrolled : Message
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val vault = Vault(app)

    private val _screen = MutableStateFlow<Screen>(Screen.Loading)
    val screen = _screen.asStateFlow()

    private val _message = MutableStateFlow<Message?>(null)
    val message = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    /** Nulo enquanto o banco ainda não respondeu. */
    private val _entries = MutableStateFlow<List<Entry>?>(null)
    val entries = _entries.asStateFlow()

    private var database: VaultDatabase? = null
    private var entriesJob: Job? = null
    private var newEntropy: ByteArray? = null
    private var newPassword: String? = null
    private var work: Job? = null

    init {
        viewModelScope.launch { showStart(askNow = true) }
    }

    private suspend fun showStart(askNow: Boolean = false) = go(
        withContext(Dispatchers.IO) {
            when (vault.status()) {
                Vault.Status.NONE -> Screen.Welcome
                Vault.Status.DAMAGED -> Screen.Damaged
                Vault.Status.READY -> lockedScreen(vault.biometricIv() != null, askNow)
            }
        },
    )

    private fun lockedScreen(fingerprintWorks: Boolean, askNow: Boolean) =
        Screen.Locked(fingerprintWorks, vault.hasPassword(), vault.hasRecovery(), askNow)

    private fun go(screen: Screen) {
        _message.value = null
        _screen.value = screen
    }

    /** Uma operação por vez: ignora toque repetido enquanto a anterior não termina. */
    private fun run(@StringRes failure: Int, block: suspend () -> Unit) {
        if (work?.isActive == true) return
        _message.value = null
        work = viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // Só o tipo do erro: a mensagem poderia citar algum dado do cofre.
                Log.e("GuardaSenhas", "Falha: ${e.javaClass.name}")
                _message.value = Message.Resource(failure)
            }
        }
    }

    // --- Criar o cofre ---

    /** Pelo menos uma das duas: senha mestra ou [wordCount] palavras. */
    fun startCreation(activity: Activity, withPassword: Boolean, wordCount: Int?) = run(R.string.create_failed) {
        when (fingerprintSupport(activity)) {
            FingerprintSupport.NONE_ENROLLED -> _message.value = Message.NoFingerprintEnrolled
            FingerprintSupport.UNAVAILABLE -> _message.value = Message.Resource(R.string.bio_unavailable)
            FingerprintSupport.READY ->
                if (withPassword) go(Screen.NewPassword(wordCount)) else showNewWords(activity, checkNotNull(wordCount))
        }
    }

    fun choosePassword(activity: Activity, screen: Screen.NewPassword, password: String, repeated: String) {
        if (password.length < MasterPassword.MIN_LENGTH) {
            return say(R.string.password_too_short, MasterPassword.MIN_LENGTH)
        }
        if (password != repeated) return say(R.string.password_mismatch)
        run(R.string.create_failed) {
            newPassword = password
            if (screen.wordCount != null) showNewWords(activity, screen.wordCount) else createVault(activity)
        }
    }

    private suspend fun showNewWords(activity: Activity, wordCount: Int) {
        val entropy = Bip39.newEntropy(wordCount)
        newEntropy = entropy
        val list = when (activity.resources.configuration.locales[0].language) {
            "pt" -> "portuguese"
            "es" -> "spanish"
            else -> "english"
        }
        go(Screen.ShowWords(withContext(Dispatchers.IO) { Bip39.encode(entropy, wordList(list)) }))
    }

    fun confirmWords(words: List<String>) {
        val positions = words.indices.shuffled(SecureRandom()).take(3).sorted()
        go(Screen.ConfirmWords(words, positions))
    }

    fun finishCreation(activity: Activity, screen: Screen.ConfirmWords, typed: List<String>) {
        val matches = screen.positions.zip(typed).all { (position, word) ->
            WordList.normalize(word) == WordList.normalize(screen.words[position])
        }
        if (!matches) {
            _message.value = Message.Resource(R.string.confirm_wrong)
            return
        }
        run(R.string.create_failed) { createVault(activity) }
    }

    private suspend fun createVault(activity: Activity) {
        val cipher = withContext(Dispatchers.IO) { BiometricKey.newEncryptCipher() }
        val released = fingerprint(activity, cipher, R.string.prompt_create) ?: return
        val opened = try {
            working { vault.create(newPassword, newEntropy, released) }
        } catch (e: Exception) {
            // As chaves podem já estar no disco: a tela inicial mostra em que pé ficou.
            forgetNewSecrets()
            showStart()
            throw e
        }
        forgetNewSecrets()
        showEntries(opened)
    }

    /** O Argon2 leva um instante: a tela mostra que o app não travou. */
    private suspend fun <T> working(block: () -> T): T {
        _busy.value = true
        try {
            return withContext(Dispatchers.Default) { block() }
        } finally {
            _busy.value = false
        }
    }

    // --- Abrir e trancar ---

    fun unlock(activity: Activity) = run(R.string.open_failed) {
        val cipher = withContext(Dispatchers.IO) { vault.biometricIv()?.let(BiometricKey::decryptCipher) }
        if (cipher == null) {
            go(withContext(Dispatchers.IO) { lockedScreen(fingerprintWorks = false, askNow = false) })
            return@run
        }
        val released = fingerprint(activity, cipher, R.string.prompt_unlock) ?: return@run
        showEntries(withContext(Dispatchers.IO) { vault.unlockWithBiometric(released) })
    }

    fun unlockWithWords(activity: Activity, text: String) = run(R.string.open_failed) {
        val decoded = withContext(Dispatchers.IO) {
            Bip39.decode(text, listOf("portuguese", "english", "spanish").map(::wordList))
        }
        val entropy = when (decoded) {
            is DecodedWords.Ok -> decoded.entropy
            is DecodedWords.WrongCount -> return@run say(R.string.words_wrong_count, decoded.count)
            is DecodedWords.UnknownWord -> return@run say(R.string.words_unknown, decoded.word)
            DecodedWords.BadChecksum -> return@run say(R.string.words_bad_checksum)
        }
        val masterKey = try {
            withContext(Dispatchers.IO) { vault.masterKeyFromRecovery(entropy) }
        } catch (_: GeneralSecurityException) {
            return@run say(R.string.words_other_vault)
        } finally {
            entropy.fill(0)
        }
        openWith(activity, masterKey)
    }

    fun unlockWithPassword(activity: Activity, password: String) = run(R.string.open_failed) {
        val masterKey = try {
            working { vault.masterKeyFromPassword(password) }
        } catch (_: GeneralSecurityException) {
            return@run say(R.string.password_wrong)
        }
        openWith(activity, masterKey)
    }

    private suspend fun openWith(activity: Activity, masterKey: ByteArray) {
        try {
            val opened = withContext(Dispatchers.IO) { vault.openDatabase(masterKey) }
            showEntries(opened)
            try {
                renewFingerprint(activity, masterKey)
            } catch (_: GeneralSecurityException) {
                // O cofre já está aberto; só a digital ficou para a próxima.
                say(R.string.bio_unavailable)
            }
        } finally {
            masterKey.fill(0)
        }
    }

    /** Depois de abrir com a senha mestra ou as palavras: se a digital não abre mais, registra outra. Cancelar não tranca o cofre. */
    private suspend fun renewFingerprint(activity: Activity, masterKey: ByteArray) {
        val stillWorks = withContext(Dispatchers.IO) { vault.biometricIv()?.let(BiometricKey::decryptCipher) != null }
        if (stillWorks || fingerprintSupport(activity) != FingerprintSupport.READY) return
        val cipher = withContext(Dispatchers.IO) {
            vault.clearBiometric()
            BiometricKey.newEncryptCipher()
        }
        val released = fingerprint(activity, cipher, R.string.prompt_renew) ?: return
        withContext(Dispatchers.IO) { vault.setBiometric(masterKey, released) }
    }

    private suspend fun fingerprint(activity: Activity, cipher: Cipher, @StringRes title: Int) =
        when (val result = askFingerprint(activity, cipher, activity.getString(title))) {
            is GateResult.Ok -> result.cipher
            GateResult.Cancelled -> null
            is GateResult.Failed -> null.also { _message.value = Message.Text(result.message) }
        }

    fun lock() {
        if (work?.isActive == true) return
        entriesJob?.cancel()
        _entries.value = null
        val closing = database
        database = null
        work = viewModelScope.launch {
            withContext(Dispatchers.IO) { closing?.close() }
            showStart()
        }
    }

    // --- Senhas ---

    private fun showEntries(opened: VaultDatabase) {
        database = opened
        entriesJob = viewModelScope.launch { opened.entries().all().collect { _entries.value = it } }
        go(Screen.Entries)
    }

    fun save(entry: Entry) = run(R.string.save_failed) {
        checkNotNull(database).entries().save(entry)
        go(Screen.Entries)
    }

    fun delete(id: String) = run(R.string.save_failed) {
        checkNotNull(database).entries().delete(id)
        go(Screen.Entries)
    }

    // --- Navegação ---

    fun openDetails(id: String) = go(Screen.Details(id))
    fun openEditor(entry: Entry?) = go(Screen.Edit(entry))
    fun openWordEntry() = go(Screen.EnterWords)
    fun openPasswordEntry() = go(Screen.EnterPassword)

    fun back() {
        if (work?.isActive == true) return
        when (val current = _screen.value) {
            is Screen.ConfirmWords -> go(Screen.ShowWords(current.words))
            is Screen.NewPassword, is Screen.ShowWords -> {
                forgetNewSecrets()
                go(Screen.Welcome)
            }
            Screen.EnterWords, Screen.EnterPassword -> viewModelScope.launch { showStart() }
            is Screen.Details -> go(Screen.Entries)
            is Screen.Edit -> go(if (current.entry == null) Screen.Entries else Screen.Details(current.entry.id))
            else -> Unit
        }
    }

    private fun say(@StringRes id: Int, vararg args: Any) {
        _message.value = Message.Resource(id, *args)
    }

    private fun forgetNewSecrets() {
        newEntropy?.fill(0)
        newEntropy = null
        newPassword = null
    }

    private fun wordList(name: String): WordList =
        getApplication<Application>().assets.open("bip39/$name.txt").bufferedReader().useLines { lines ->
            WordList(lines.filter { it.isNotBlank() }.toList())
        }

    override fun onCleared() {
        forgetNewSecrets()
        database?.close()
    }
}
