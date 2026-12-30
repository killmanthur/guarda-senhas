package br.app.guardasenhas

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.app.guardasenhas.autofill.AutofillRequest
import br.app.guardasenhas.autofill.Requester
import br.app.guardasenhas.autofill.hostOf
import br.app.guardasenhas.crypto.BiometricKey
import br.app.guardasenhas.crypto.Bip39
import br.app.guardasenhas.crypto.DecodedWords
import br.app.guardasenhas.crypto.MasterPassword
import br.app.guardasenhas.crypto.PasswordGenerator
import br.app.guardasenhas.crypto.VaultCrypto
import br.app.guardasenhas.crypto.WordList
import br.app.guardasenhas.csv.ChromeCsv
import br.app.guardasenhas.csv.ImportPlan
import br.app.guardasenhas.leaks.Health
import br.app.guardasenhas.leaks.LeakScan
import br.app.guardasenhas.leaks.LeakScanJob
import br.app.guardasenhas.leaks.Strength
import br.app.guardasenhas.leaks.covers
import br.app.guardasenhas.leaks.dueForCheck
import br.app.guardasenhas.leaks.hashesOf
import br.app.guardasenhas.leaks.healthOf
import br.app.guardasenhas.leaks.isFresh
import br.app.guardasenhas.leaks.leakHash
import br.app.guardasenhas.pc.PcCode
import br.app.guardasenhas.pc.PcRequest
import br.app.guardasenhas.pc.PcSync
import br.app.guardasenhas.pc.trustPc
import br.app.guardasenhas.sync.Drive
import br.app.guardasenhas.sync.DriveException
import br.app.guardasenhas.sync.GoogleAccess
import br.app.guardasenhas.sync.GoogleException
import br.app.guardasenhas.sync.RemoteVault
import br.app.guardasenhas.sync.SyncCrypto
import br.app.guardasenhas.sync.SyncResult
import br.app.guardasenhas.sync.VaultSync
import br.app.guardasenhas.vault.AppLink
import br.app.guardasenhas.vault.Entry
import br.app.guardasenhas.vault.EntryDao
import br.app.guardasenhas.vault.IgnoredAlert
import br.app.guardasenhas.vault.Pc
import br.app.guardasenhas.vault.SyncState
import br.app.guardasenhas.vault.Vault
import br.app.guardasenhas.vault.VaultDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.UUID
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

    /** [remote]: o cofre do Drive a trazer para cá, ou nulo para abrir o deste aparelho. */
    class EnterPassword(val remote: RemoteVault? = null) : Screen
    class EnterWords(val remote: RemoteVault? = null) : Screen

    /** Achou este cofre no Drive. */
    class Restore(val vault: RemoteVault) : Screen
    data object Entries : Screen
    class Details(val id: String) : Screen

    /** [entry] nulo para uma senha nova; com [isNew], é um rascunho a completar. */
    class Edit(val entry: Entry?, val isNew: Boolean = entry == null) : Screen

    /** Escolher a senha para outro app. [matching] são as que parecem ser dele. */
    class Pick(val requester: Requester, val matching: List<Entry>) : Screen
    data object Settings : Screen

    /** Senhas vazadas, repetidas e fracas. [from]: a tela para onde voltar. */
    class Check(val from: Screen) : Screen

    /** Um PC quer abrir o cofre. [from]: a tela para onde voltar. */
    class OpenPc(val request: PcRequest.Open, val from: Screen) : Screen

    /** Um PC quer criar, mudar ou apagar uma senha. */
    class ChangeFromPc(val request: PcRequest) : Screen

    /** Trocar a senha mestra, ou criar uma se o cofre só tem palavras. */
    data object ChangePassword : Screen
    class DeleteFromDrive(val done: Boolean = false) : Screen
    class ImportPreview(val file: Uri, val plan: ImportPlan) : Screen

    /** Depois de importar ou exportar: lembra que o arquivo tem as senhas abertas e oferece apagá-lo. */
    class FileLeft(val file: Uri, val exported: Boolean, val count: Int, val deleted: Boolean = false) : Screen
}

sealed interface Message {
    class Resource(@param:StringRes val id: Int, vararg val args: Any) : Message
    class Text(val text: String) : Message
    data object NoFingerprintEnrolled : Message
}

/** [state] nulo se a sincronização nunca foi ativada. */
data class SyncView(
    val state: SyncState? = null, val running: Boolean = false, val problem: Message.Resource? = null,
)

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

    /** Preenchido só quando outro app pediu ou enviou uma senha. */
    var request: AutofillRequest? = null

    /** A pessoa fechou o pedido de digital: quer abrir de outro jeito. */
    var fingerprintDeclined by mutableStateOf(false)
        private set

    /** A senha de [outcome] acabou de ser criada para um cadastro. */
    var created = false
        private set

    private val _outcome = MutableStateFlow<Entry?>(null)

    /** A senha escolhida ou guardada para [request]. */
    val outcome = _outcome.asStateFlow()

    private val strength = Strength()

    private val _health = MutableStateFlow(Health())
    val health = _health.asStateFlow()

    private val google = GoogleAccess(app)

    private val _sync = MutableStateFlow(SyncView())
    val sync = _sync.asStateFlow()

    private val _pcs = MutableStateFlow<List<Pc>>(emptyList())
    val pcs = _pcs.asStateFlow()

    /** O que os PCs pediram e ainda não foi respondido. */
    private val pcRequests = MutableStateFlow<List<PcRequest>>(emptyList())

    /** Os que a pessoa deixou para depois. Voltam na próxima vez que o cofre abrir. */
    private val postponed = mutableSetOf<Pair<String, Long>>()
    private val pcFiles = PcSync.Cache()
    private var wrongNumbers = 0

    /** A tela do Google que a pessoa precisa ver agora. */
    private val _consent = MutableStateFlow<IntentSender?>(null)
    val consent = _consent.asStateFlow()
    private var consentAnswer: CompletableDeferred<Intent?>? = null

    private var syncJob: Job? = null
    private var syncAgain = false

    var hasPassword = false
        private set
    var hasWords = false
        private set

    private var exportApproved = false
    private var database: VaultDatabase? = null
    private var entriesJob: Job? = null
    private var newEntropy: ByteArray? = null
    private var newPassword: String? = null
    private var work: Job? = null

    private var visible = false
    private var lastTouch = 0L
    private var idleJob: Job? = null
    private var locking = false

    /** O que está digitado na edição. Fica na memória se o cofre trancar no meio, para nada se perder. */
    private var draft: Screen.Edit? = null

    /** De onde a pessoa abriu os detalhes de uma senha: a lista ou a tela de senhas com problema. */
    private var home: Screen = Screen.Entries

    /** Para onde voltar depois de abrir um cofre que trancou sozinho. */
    private var resume: Screen? = null

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = lock(askNow = true)
    }

    init {
        ContextCompat.registerReceiver(
            app, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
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
                _message.value = driveProblem(e) ?: Message.Resource(failure)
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
        if (!checkNewPassword(password, repeated)) return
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
    private suspend fun <T> working(block: () -> T): T = waiting { withContext(Dispatchers.Default) { block() } }

    private suspend fun <T> waiting(block: suspend () -> T): T {
        _busy.value = true
        try {
            return block()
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
        val released = fingerprint(activity, cipher, R.string.prompt_unlock)
        if (released == null) {
            fingerprintDeclined = true
            return@run
        }
        showEntries(withContext(Dispatchers.IO) { vault.unlockWithBiometric(released) })
    }

    fun unlockWithWords(activity: Activity, text: String, remote: RemoteVault?) = run(R.string.open_failed) {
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
            withContext(Dispatchers.IO) {
                if (remote == null) vault.masterKeyFromRecovery(entropy)
                else VaultCrypto.unwrapWithRecovery(checkNotNull(remote.keys.recovery), entropy)
            }
        } catch (_: GeneralSecurityException) {
            return@run say(R.string.words_other_vault)
        } finally {
            entropy.fill(0)
        }
        if (remote == null) openWith(activity, masterKey) else restore(activity, remote, masterKey)
    }

    fun unlockWithPassword(activity: Activity, password: String, remote: RemoteVault?) = run(R.string.open_failed) {
        val masterKey = try {
            working {
                if (remote == null) vault.masterKeyFromPassword(password)
                else MasterPassword.unwrap(checkNotNull(remote.keys.password), password)
            }
        } catch (_: GeneralSecurityException) {
            return@run say(R.string.password_wrong)
        }
        if (remote == null) openWith(activity, masterKey) else restore(activity, remote, masterKey)
    }

    private suspend fun openWith(activity: Activity, masterKey: ByteArray) {
        try {
            val opened = withContext(Dispatchers.IO) { vault.openDatabase(masterKey) }
            database = opened // Desde já, para ser fechado mesmo se a tela sumir no meio.
            // No preenchimento, mostrar o cofre pode já fechar a tela: a digital vem antes.
            if (request == null) showEntries(opened)
            try {
                renewFingerprint(activity, masterKey)
            } catch (_: GeneralSecurityException) {
                // O cofre já está aberto; só a digital ficou para a próxima.
                say(R.string.bio_unavailable)
            }
            if (request != null) showEntries(opened)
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

    /** Pelo cadeado, por tempo parado ou porque a tela do celular apagou. */
    fun lock(askNow: Boolean = false) {
        if (database == null || locking) return
        locking = true
        idleJob?.cancel()
        exportApproved = false
        val leaving = _screen.value
        val running = work
        // Some da tela já, antes de esperar qualquer coisa.
        go(Screen.Loading)
        work = viewModelScope.launch {
            // Uma gravação termina em instantes; um pedido de digital aberto poderia esperar para sempre.
            withTimeoutOrNull(2_000) { running?.join() }
            running?.cancelAndJoin()
            resume = when {
                request != null -> null // Aqui, abrir de novo já volta ao pedido do outro app.
                _screen.value is Screen.FileLeft -> _screen.value
                leaving is Screen.FileLeft -> leaving
                else -> draft
            }
            syncAgain = false
            syncJob?.cancelAndJoin()
            LeakScan.stop()
            entriesJob?.cancel()
            _entries.value = null
            _health.value = Health()
            strength.forget()
            home = Screen.Entries
            _sync.value = SyncView()
            _pcs.value = emptyList()
            pcRequests.value = emptyList()
            postponed.clear()
            pcFiles.clear()
            withContext(NonCancellable + Dispatchers.IO) {
                database = null
                Vault.close()
            }
            locking = false
            showStart(askNow)
        }
    }

    /** Alguém tocou na tela ou digitou. */
    fun touched() {
        lastTouch = SystemClock.elapsedRealtime()
    }

    fun onVisible(visible: Boolean) {
        this.visible = visible
        // Em segundo plano, o Android pode ter congelado o app e o relógio de [watchIdle] com ele.
        if (visible && idleLeft() <= 0) lock(askNow = true)
    }

    private fun idleLeft() = lastTouch + IDLE_MILLIS - SystemClock.elapsedRealtime()

    private fun watchIdle() {
        touched()
        idleJob?.cancel()
        idleJob = viewModelScope.launch {
            while (idleLeft() > 0) delay(idleLeft())
            // Com o app na frente, pedir a digital sozinho só atrapalharia quem largou o celular na mesa.
            lock(askNow = !visible)
        }
    }

    // --- Senhas ---

    private suspend fun showEntries(opened: VaultDatabase) {
        database = opened
        readUnlockOptions()
        watchIdle()
        entriesJob?.cancel()
        entriesJob = viewModelScope.launch {
            launch { opened.entries().syncStates().collect { state -> _sync.update { it.copy(state = state) } } }
            if (request == null) {
                launch { watchHealth(opened) }
                launch { opened.entries().pcs().collect { _pcs.value = it } }
                launch { watchPcRequests() }
                launch { pollPcs() }
            }
            opened.entries().all().collect {
                _entries.value = it
                if (request == null) checkLeaks(opened, it)
            }
        }
        startSync()
        when (val request = request) {
            null -> {
                go(resume ?: Screen.Entries)
                resume = null
            }
            is AutofillRequest.Fill -> if (request.create) createForRequest() else {
                val matching = matching(opened, request.requester)
                // Uma só, e certa: a digital já foi a confirmação.
                if (matching.size == 1) fill(opened, matching.single())
                else go(Screen.Pick(request.requester, matching))
            }
            is AutofillRequest.Save -> {
                val matching = matching(opened, request.requester)
                val known = matching.find { it.username == request.username }
                    // Criada agora há pouco no cadastro: o Android não diz ali qual usuário foi digitado, só no envio.
                    ?: matching.find { it.username.isEmpty() && it.password == request.password }
                val entry = known?.copy(username = request.username, password = request.password)
                    ?: draft(request.requester, request.username, request.password)
                go(Screen.Edit(entry, isNew = known == null))
            }
        }
    }

    private suspend fun matching(opened: VaultDatabase, requester: Requester): List<Entry> {
        val links = opened.entries().links()
        return opened.entries().all().first().filter { requester.matches(it, links) }
    }

    /** Um cadastro em outro app ou site: sorteia a senha e mostra para salvar. */
    fun createForRequest() {
        val request = request as AutofillRequest.Fill
        created = true
        go(Screen.Edit(draft(request.requester, username = "", PasswordGenerator.generate()), isNew = true))
    }

    private fun draft(requester: Requester, username: String, password: String): Entry {
        val now = System.currentTimeMillis()
        val host = requester.host
        return Entry(
            title = host?.let(::hostOf) ?: requester.label,
            site = host.orEmpty(),
            username = username, password = password, notes = "",
            createdAt = now, updatedAt = now,
        )
    }

    fun pick(entry: Entry) = run(R.string.open_failed) {
        linkToApp(entry)
        fill(checkNotNull(database), entry)
    }

    /**
     * Da próxima vez, o mesmo app recebe esta senha direto. Só para telas do próprio app: se ele diz mostrar um
     * site sem ser um navegador conhecido, o site muda e a escolha não valeria para o seguinte.
     */
    private suspend fun linkToApp(entry: Entry) {
        val requester = checkNotNull(request).requester
        if (requester.host != null) return
        checkNotNull(database).entries()
            .saveLinks(requester.certificates.map { AppLink(entry.id, requester.packageName, it) })
    }

    fun save(entry: Entry) = run(R.string.save_failed) {
        checkNotNull(database).entries().save(entry)
        draft = null
        if (request != null) {
            linkToApp(entry)
            _outcome.value = entry
        } else {
            go(home)
            startSync()
        }
    }

    fun delete(entry: Entry) = run(R.string.save_failed) {
        checkNotNull(database).entries().delete(entry)
        go(home)
        startSync()
    }

    // --- Senhas vazadas, repetidas e fracas ---

    private suspend fun watchHealth(opened: VaultDatabase) =
        combine(
            opened.entries().all(), opened.entries().leaks(), opened.entries().ignoredAlerts(), ::Triple,
        ).collectLatest { (entries, leaks, ignored) ->
            _health.value = withContext(Dispatchers.Default) {
                healthOf(entries, leaks, ignored) {
                    ensureActive()
                    strength.isWeak(it)
                }
            }
        }

    /** Só as novas e as que não são conferidas há uma semana. */
    private suspend fun checkLeaks(opened: VaultDatabase, entries: List<Entry>) {
        val leaks = opened.entries().leaks().first()
        LeakScan.start(withContext(Dispatchers.Default) { dueForCheck(entries, leaks, System.currentTimeMillis()) })
    }

    fun ignoreAlerts(ids: Set<String>) = run(R.string.save_failed) {
        val chosen = _entries.value.orEmpty().filter { it.id in ids }
        checkNotNull(database).entries().ignoreAlerts(chosen.map { IgnoredAlert(it.id, leakHash(it.password)) })
    }

    fun restoreAlerts(ids: Set<String>) = run(R.string.save_failed) {
        checkNotNull(database).entries().restoreAlerts(ids)
    }

    fun checkAllLeaks() = LeakScan.start(hashesOf(_entries.value.orEmpty()))

    /** Devolve a senha ao outro app e avisa se ela vazou. As que faltam conferir ficam para o segundo plano. */
    private suspend fun fill(opened: VaultDatabase, entry: Entry) {
        val dao = opened.entries()
        val hash = leakHash(entry.password)
        val known = dao.leaks().first().find { it.hash == hash }
        val leak = when {
            entry.password.isEmpty() || dao.ignoredAlerts().first().any { it.covers(entry) } -> null
            // Uma senha que vazou continua vazada.
            known != null && (known.count > 0 || known.isFresh(System.currentTimeMillis())) -> known
            else -> try {
                // Sem internet, ou com ela lenta, a pessoa não pode ficar esperando para entrar.
                withTimeoutOrNull(FILL_WAIT_MILLIS) { LeakScan.check(hash) }?.also { dao.saveLeak(it) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                null
            } ?: known
        }
        if (leak != null && leak.count > 0) {
            val app = getApplication<Application>()
            val text = app.resources.getQuantityString(R.plurals.leaked_filled, leak.count, leak.count)
            Toast.makeText(app, text, Toast.LENGTH_LONG).show()
        }
        checkLeaks(opened, dao.list())
        if (LeakScan.state.value.running) LeakScanJob.keepAlive(getApplication())
        _outcome.value = entry
    }

    // --- PCs com a extensão do Chrome ---

    /** Só interrompe a lista: ninguém perde uma edição ou uma leitura porque o PC pediu algo. */
    private suspend fun watchPcRequests() = combine(_screen, pcRequests, ::Pair).collect { (screen, requests) ->
        if (screen != Screen.Entries || work?.isActive == true) return@collect
        when (val next = requests.find { (it.pcId to it.seq) !in postponed }) {
            null -> Unit
            is PcRequest.Open -> {
                wrongNumbers = 0
                go(Screen.OpenPc(next, from = Screen.Entries))
            }
            else -> go(Screen.ChangeFromPc(next))
        }
    }

    /** O PC não tem como chamar o celular: com o app aberto, ele olha o Drive de tempos em tempos. */
    private suspend fun pollPcs() {
        while (true) {
            delay(PC_POLL_MILLIS)
            if (visible && _pcs.value.isNotEmpty() && syncJob?.isActive != true) launchSync()
        }
    }

    fun readPcCode(text: String) {
        // O cofre pode ter trancado enquanto a câmera estava aberta.
        if (database == null || locking) return
        val code = PcCode.parse(text) ?: return say(R.string.pc_scan_wrong)
        touched()
        wrongNumbers = 0
        go(Screen.OpenPc(PcRequest.Open(code.id, 1, code.name, code.publicKey, code.number, code.secret), from = Screen.Settings))
    }

    fun approvePc(activity: Activity, screen: Screen.OpenPc, typed: String) = run(R.string.save_failed) {
        val request = screen.request
        if (typed != request.number) {
            // Sem limite, daria para acertar tentando.
            if (++wrongNumbers < MAX_WRONG_NUMBERS) return@run say(R.string.pc_wrong_number)
            answered(request) { it.refusePc(request.pcId, request.seq) }
            go(screen.from)
            return@run say(R.string.pc_too_many)
        }
        if (!approved(activity, R.string.pc_approve)) return@run
        answered(request) { it.trustPc(request, System.currentTimeMillis()) }
        go(screen.from)
    }

    fun refusePc(screen: Screen.OpenPc) = run(R.string.save_failed) {
        answered(screen.request) { it.refusePc(screen.request.pcId, screen.request.seq) }
        go(screen.from)
    }

    fun answerPcChange(request: PcRequest, accepted: Boolean) = run(R.string.save_failed) {
        answered(request) { dao ->
            val now = System.currentTimeMillis()
            when (request) {
                is PcRequest.Save -> {
                    val current = dao.list().find { it.id == request.entry.id }
                    // O horário é o do celular: com o relógio do PC errado, a mudança venceria ou perderia sempre.
                    val entry = request.entry.copy(
                        createdAt = current?.createdAt ?: now, updatedAt = maxOf(now, (current?.updatedAt ?: 0) + 1),
                    )
                    dao.answerPc(request.pcId, request.seq, accepted, save = entry)
                }
                is PcRequest.Delete ->
                    dao.answerPc(request.pcId, request.seq, accepted, delete = dao.list().find { it.id == request.entryId })
                is PcRequest.Open -> Unit
            }
        }
        go(Screen.Entries)
    }

    private suspend fun answered(request: PcRequest, answer: suspend (EntryDao) -> Unit) {
        answer(checkNotNull(database).entries())
        pcRequests.update { all -> all.filterNot { it.pcId == request.pcId && it.seq <= request.seq } }
        startSync()
    }

    fun removePc(pc: Pc) = run(R.string.save_failed) {
        checkNotNull(database).entries().removePc(pc.id)
        startSync()
    }

    private suspend fun syncPcs(opened: VaultDatabase) {
        val dao = opened.entries()
        if (dao.syncState()?.enabled != true) return
        val found = withDrive(ask = false) { PcSync(it, pcFiles).run(dao) } ?: return
        // De novo do banco: a pessoa pode ter respondido enquanto o Drive era lido.
        val answered = dao.pcList().associate { it.id to it.lastSeq }
        pcRequests.value = found.filter { it.seq > (answered[it.pcId] ?: Long.MAX_VALUE) }
    }

    // --- Importar e exportar ---

    fun readImport(file: Uri) = run(R.string.import_failed) {
        val plan = withContext(Dispatchers.IO) {
            val bytes = checkNotNull(resolver.openInputStream(file)).use(::readLimited) ?: return@withContext null
            ChromeCsv.plan(bytes.decodeToString(), checkNotNull(database).entries().all().first(), System.currentTimeMillis())
        }
        if (plan == null) say(R.string.import_not_csv) else go(Screen.ImportPreview(file, plan))
    }

    fun confirmImport(screen: Screen.ImportPreview) = run(R.string.save_failed) {
        // Uma transação: ou entram todas, ou nenhuma.
        checkNotNull(database).entries().addAll(screen.plan.new)
        go(Screen.FileLeft(screen.file, exported = false, screen.plan.new.size))
        startSync()
    }

    /** Pede a digital mesmo com o cofre aberto e, com ela, chama [then] para escolher onde salvar. */
    fun approveExport(activity: Activity, then: () -> Unit) = run(R.string.export_failed) {
        if (!approved(activity, R.string.prompt_export)) return@run
        exportApproved = true
        then()
    }

    /** A digital, pedida de novo com o cofre já aberto, para o que não tem volta. */
    private suspend fun approved(activity: Activity, @StringRes title: Int): Boolean {
        val cipher = biometricCipher() ?: return false
        val released = fingerprint(activity, cipher, title) ?: return false
        withContext(Dispatchers.IO) { vault.verifyBiometric(released) }
        return true
    }

    /** Nulo, com o aviso na tela, se a digital não abre mais este cofre. */
    private suspend fun biometricCipher(): Cipher? {
        val cipher = withContext(Dispatchers.IO) { vault.biometricIv()?.let(BiometricKey::decryptCipher) }
        if (cipher == null) say(R.string.needs_fingerprint)
        return cipher
    }

    fun export(file: Uri?) {
        val approved = exportApproved
        exportApproved = false
        if (file == null) return
        run(R.string.export_failed) {
            try {
                check(approved)
                val all = checkNotNull(database).entries().all().first()
                withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openOutputStream(file, "wt")).use { it.write(ChromeCsv.write(all).toByteArray()) }
                }
                go(Screen.FileLeft(file, exported = true, all.size))
            } catch (e: Exception) {
                // Não deixa para trás um arquivo vazio ou pela metade.
                withContext(NonCancellable + Dispatchers.IO) { deleteQuietly(file) }
                throw e
            }
        }
    }

    fun deleteFile(screen: Screen.FileLeft) = run(R.string.file_delete_failed) {
        if (withContext(Dispatchers.IO) { deleteQuietly(screen.file) }) {
            go(Screen.FileLeft(screen.file, screen.exported, screen.count, deleted = true))
        } else {
            say(R.string.file_delete_failed)
        }
    }

    private val resolver get() = getApplication<Application>().contentResolver

    /** Nulo se passar do limite: um arquivo de senhas não chega perto disso. */
    private fun readLimited(input: InputStream): ByteArray? {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return bytes.toByteArray()
            bytes.write(buffer, 0, read)
            if (bytes.size() > MAX_IMPORT_BYTES) return null
        }
    }

    private fun deleteQuietly(file: Uri): Boolean = try {
        DocumentsContract.deleteDocument(resolver, file)
    } catch (_: Exception) {
        false
    }

    // --- Senha mestra ---

    fun changePassword(activity: Activity, password: String, repeated: String) {
        if (!checkNewPassword(password, repeated)) return
        run(R.string.save_failed) {
            val cipher = biometricCipher() ?: return@run
            val released = fingerprint(activity, cipher, R.string.change_password) ?: return@run
            working { vault.changePassword(released, password) }
            readUnlockOptions()
            go(Screen.Settings)
            Toast.makeText(getApplication(), R.string.password_changed, Toast.LENGTH_LONG).show()
            startSync()
        }
    }

    private fun checkNewPassword(password: String, repeated: String): Boolean {
        if (password.length < MasterPassword.MIN_LENGTH) say(R.string.password_too_short, MasterPassword.MIN_LENGTH)
        else if (password != repeated) say(R.string.password_mismatch)
        else return true
        return false
    }

    private suspend fun readUnlockOptions() = withContext(Dispatchers.IO) {
        hasPassword = vault.hasPassword()
        hasWords = vault.hasRecovery()
    }

    // --- Google Drive ---

    /** Ativa ou, se já está ativada, sincroniza agora. */
    fun turnOnSync() = run(R.string.sync_failed) {
        val dao = checkNotNull(database).entries()
        _sync.update { it.copy(problem = null) }
        try {
            waiting { driveToken(ask = true) } ?: return@run
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // Junto do botão, e não no topo da página, que pode estar fora da vista.
            _sync.update { it.copy(problem = driveProblem(e) ?: Message.Resource(R.string.sync_failed)) }
            return@run
        }
        val state = dao.syncState()
        if (state?.enabled != true) dao.saveSyncState(
            SyncState(deviceId = state?.deviceId ?: UUID.randomUUID().toString(), enabled = true),
        )
        startSync()
    }

    /** Só para de sincronizar. O que está no Drive continua lá. */
    fun turnOffSync() = run(R.string.save_failed) {
        val dao = checkNotNull(database).entries()
        syncAgain = false
        syncJob?.cancelAndJoin()
        dao.syncState()?.let { dao.saveSyncState(it.copy(enabled = false, deletedElsewhere = false)) }
        _sync.update { it.copy(problem = null) }
    }

    fun deleteFromDrive(activity: Activity) = run(R.string.drive_delete_failed) {
        if (!approved(activity, R.string.drive_delete)) return@run
        val dao = checkNotNull(database).entries()
        // Espera terminar, em vez de cancelar: um envio no meio do caminho recriaria o arquivo depois de apagado.
        syncAgain = false
        waiting { syncJob?.join() }
        // Desliga antes: se a rede cair no meio, este aparelho não manda tudo de novo.
        dao.syncState()?.let {
            dao.saveSyncState(it.copy(enabled = false, uploaded = false, lastSyncAt = 0, deletedElsewhere = false))
        }
        val deleted = try {
            waiting { withDrive(ask = true) { VaultSync(it).deleteAll() } } != null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            false
        }
        if (!deleted) return@run say(R.string.drive_delete_failed)
        dao.clearSyncBase()
        dao.forgetAllPcs()
        _sync.update { it.copy(problem = null) }
        go(Screen.DeleteFromDrive(done = true))
    }

    /** Na primeira abertura: procura um cofre deixado por outro aparelho. */
    fun findInDrive(activity: Activity) = run(R.string.open_failed) {
        when (fingerprintSupport(activity)) {
            FingerprintSupport.NONE_ENROLLED -> _message.value = Message.NoFingerprintEnrolled
            FingerprintSupport.UNAVAILABLE -> say(R.string.bio_unavailable)
            FingerprintSupport.READY -> {
                var asked = false
                val found = waiting {
                    withDrive(ask = true) {
                        asked = true
                        VaultSync(it).find()
                    }
                }
                if (found != null) go(Screen.Restore(found)) else if (asked) say(R.string.restore_none)
            }
        }
    }

    private suspend fun restore(activity: Activity, remote: RemoteVault, masterKey: ByteArray) {
        try {
            val crypto = SyncCrypto(masterKey)
            // Antes de criar qualquer coisa: se algum arquivo não abrir, nada fica pela metade.
            val snapshots = withContext(Dispatchers.Default) { remote.files.map(crypto::open) }
            val cipher = withContext(Dispatchers.IO) { BiometricKey.newEncryptCipher() }
            val released = fingerprint(activity, cipher, R.string.prompt_create) ?: return
            val opened = try {
                withContext(NonCancellable + Dispatchers.IO) {
                    val opened = vault.restore(remote.keys, masterKey, released)
                    try {
                        opened.entries().merge(snapshots, "")
                        opened.entries().saveSyncState(SyncState(deviceId = UUID.randomUUID().toString(), enabled = true))
                    } catch (e: Exception) {
                        Vault.close()
                        throw e
                    }
                    opened
                }
            } catch (e: Exception) {
                // As chaves podem já estar no disco: a tela inicial mostra em que pé ficou.
                showStart()
                throw e
            }
            showEntries(opened)
        } finally {
            masterKey.fill(0)
        }
    }

    /** Ao abrir o cofre e a cada mudança. Uma por vez; se algo mudar durante, faz outra no fim. */
    private fun startSync() {
        // No preenchimento a tela fecha em seguida: fica para quando o app for aberto.
        if (request != null || locking) return
        if (database == null) return
        syncAgain = true
        if (syncJob?.isActive != true) launchSync()
    }

    /** Sem [syncAgain], só os PCs: é o que se repete com o app aberto. */
    private fun launchSync() {
        val opened = database ?: return
        syncJob = viewModelScope.launch {
            do {
                if (syncAgain) {
                    syncAgain = false
                    syncOnce(opened)
                }
                try {
                    syncPcs(opened)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    // Tenta de novo em segundos. Um problema com o Drive já aparece na sincronização normal.
                    Log.w("GuardaSenhas", "Falha com os PCs: ${e.javaClass.name}")
                }
            } while (syncAgain)
        }
    }

    private suspend fun syncOnce(opened: VaultDatabase) {
        val dao = opened.entries()
        if (dao.syncState()?.enabled != true) return
        _sync.update { it.copy(running = true) }
        var problem: Message.Resource? = null
        try {
            val keys = withContext(Dispatchers.IO) { vault.keys() }
            val suffix = getApplication<Application>().getString(R.string.sync_conflict_suffix)
            val result = withDrive(ask = false) { drive ->
                // Trocar uma senha enquanto ela é editada faria a edição passar por cima do que chegou.
                VaultSync(drive).run(
                    dao, vault.syncCrypto(), keys, suffix,
                    onNewPassword = {
                        withContext(Dispatchers.IO) { vault.adoptPassword(it) }
                        readUnlockOptions()
                    },
                    beforeMerge = { _screen.first { it !is Screen.Edit } },
                )
            }
            problem = when (result) {
                null -> Message.Resource(R.string.sync_needs_access)
                SyncResult.OTHER_VAULT -> Message.Resource(R.string.sync_other_vault)
                SyncResult.DONE, SyncResult.DELETED_ELSEWHERE -> null
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("GuardaSenhas", "Falha ao sincronizar: ${e.javaClass.name}")
            problem = driveProblem(e) ?: Message.Resource(R.string.sync_failed)
        } finally {
            _sync.update { it.copy(running = false, problem = problem) }
        }
    }

    private fun driveProblem(e: Exception): Message.Resource? = when (e) {
        is GoogleException -> Message.Resource(R.string.sync_google_failed, e.summary)
        is DriveException -> Message.Resource(R.string.sync_drive_failed, e.summary)
        is IOException -> if (e.javaClass.name.startsWith("java.net") || e is javax.net.ssl.SSLException) {
            Message.Resource(R.string.sync_offline)
        } else null
        else -> null
    }

    /** Nulo se falta a autorização da pessoa. Só mostra a tela do Google com [ask]. */
    private suspend fun <T : Any> withDrive(ask: Boolean, block: suspend (Drive) -> T?): T? {
        val token = driveToken(ask) ?: return null
        return try {
            block(Drive(token))
        } catch (e: DriveException) {
            if (e.status != 401) throw e
            // O acesso venceu: busca outro, uma vez.
            google.forget(token)
            block(Drive(driveToken(ask) ?: return null))
        }
    }

    private suspend fun driveToken(ask: Boolean): String? = when (val answer = google.request()) {
        is GoogleAccess.Answer.Token -> answer.value
        is GoogleAccess.Answer.Ask -> if (!ask) null else {
            val reply = CompletableDeferred<Intent?>()
            consentAnswer = reply
            _consent.value = answer.screen
            try {
                google.read(reply.await())
            } finally {
                _consent.value = null
                consentAnswer = null
            }
        }
    }

    fun consentShown() {
        _consent.value = null
    }

    fun consentAnswered(answer: Intent?) {
        consentAnswer?.complete(answer)
    }

    // --- Navegação ---

    fun openSettings() = go(Screen.Settings)
    fun openChangePassword() = go(Screen.ChangePassword)
    fun openDeleteFromDrive() = go(Screen.DeleteFromDrive())

    fun openCheck() = go(Screen.Check(from = _screen.value))

    fun openDetails(id: String) {
        home = _screen.value
        go(Screen.Details(id))
    }
    fun openEditor(entry: Entry?) {
        if (entry == null) home = Screen.Entries
        go(Screen.Edit(entry))
    }

    /** A cada mudança na edição. Vale como toque: digitar no teclado não conta como mexer na nossa tela. */
    fun keepDraft(entry: Entry, isNew: Boolean) {
        touched()
        if (database != null && !locking) draft = Screen.Edit(entry, isNew)
    }
    fun openWordEntry(remote: RemoteVault? = null) = go(Screen.EnterWords(remote))
    fun openPasswordEntry(remote: RemoteVault? = null) = go(Screen.EnterPassword(remote))

    fun back() {
        if (work?.isActive == true) return
        when (val current = _screen.value) {
            is Screen.ConfirmWords -> go(Screen.ShowWords(current.words))
            is Screen.NewPassword, is Screen.ShowWords -> {
                forgetNewSecrets()
                go(Screen.Welcome)
            }
            is Screen.EnterWords -> leaveEntry(current.remote)
            is Screen.EnterPassword -> leaveEntry(current.remote)
            is Screen.Restore -> go(Screen.Welcome)
            is Screen.Details -> go(home)
            is Screen.Check -> go(current.from)
            is Screen.OpenPc -> {
                postponed += current.request.pcId to current.request.seq
                go(current.from)
            }
            is Screen.ChangeFromPc -> {
                postponed += current.request.pcId to current.request.seq
                go(Screen.Entries)
            }
            is Screen.Edit -> {
                draft = null
                go(if (current.isNew || current.entry == null) Screen.Entries else Screen.Details(current.entry.id))
            }
            Screen.Settings -> go(Screen.Entries)
            is Screen.ImportPreview, is Screen.FileLeft, is Screen.DeleteFromDrive, Screen.ChangePassword ->
                go(Screen.Settings)
            else -> Unit
        }
    }

    private fun leaveEntry(remote: RemoteVault?) {
        if (remote != null) go(Screen.Restore(remote)) else viewModelScope.launch { showStart() }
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
        getApplication<Application>().unregisterReceiver(screenOff)
        forgetNewSecrets()
        // Depois de preencher, a checagem continua e fecha o cofre quando acabar.
        if (request == null) LeakScan.stop()
        if (database != null) Vault.close()
    }

    private companion object {
        const val IDLE_MILLIS = 2 * 60 * 1000L
        const val FILL_WAIT_MILLIS = 2_000L
        const val PC_POLL_MILLIS = 5_000L
        const val MAX_WRONG_NUMBERS = 3
        const val MAX_IMPORT_BYTES = 10 * 1024 * 1024
    }
}
