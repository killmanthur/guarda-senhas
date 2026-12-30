package br.app.guardasenhas.vault

import android.content.Context
import android.util.AtomicFile
import br.app.guardasenhas.crypto.MasterPassword
import br.app.guardasenhas.crypto.PasswordCopy
import br.app.guardasenhas.crypto.VaultCrypto
import br.app.guardasenhas.sync.SyncCrypto
import java.io.File
import java.io.FileNotFoundException
import javax.crypto.Cipher

/** Cria e abre o cofre. Faz leitura de disco e contas: chamar fora da thread principal. */
class Vault(private val context: Context) {
    enum class Status { NONE, READY, DAMAGED }

    // noBackupFilesDir: nem o backup do Android nem a transferência entre aparelhos copiam o arquivo.
    private val file = AtomicFile(File(context.noBackupFilesDir, "vault-keys.json"))

    fun status(): Status = try {
        when {
            readKeys() != null -> Status.READY
            // Banco sem as chaves: criar um cofre por cima apagaria o que restou.
            context.getDatabasePath(VaultDatabase.FILE).exists() -> Status.DAMAGED
            else -> Status.NONE
        }
    } catch (_: Exception) {
        Status.DAMAGED
    }

    /** Pelo menos um entre [password] e [entropy]. [cipher] já liberado pela digital. As chaves vão para o disco antes de existir qualquer senha. */
    fun create(password: String?, entropy: ByteArray?, cipher: Cipher): VaultDatabase {
        check(status() == Status.NONE)
        val masterKey = VaultCrypto.newMasterKey()
        try {
            writeKeys(
                KeyFile(
                    recovery = entropy?.let { VaultCrypto.wrapWithRecovery(masterKey, it) },
                    password = password?.let { MasterPassword.wrap(masterKey, it) },
                    biometric = wrap(masterKey, cipher),
                ),
            )
            return openDatabase(masterKey)
        } finally {
            masterKey.fill(0)
        }
    }

    /** Recria aqui um cofre que está no Drive, com a mesma chave mestra. */
    fun restore(keys: KeyFile, masterKey: ByteArray, cipher: Cipher): VaultDatabase {
        check(status() == Status.NONE)
        writeKeys(keys.withBiometric(wrap(masterKey, cipher)))
        return openDatabase(masterKey)
    }

    fun keys(): KeyFile = checkNotNull(readKeys())

    /** Para os arquivos do Drive. Só existe enquanto o cofre está aberto. */
    fun syncCrypto(): SyncCrypto = synchronized(Companion) { checkNotNull(crypto) }

    /** O iv da cópia presa à digital, ou nulo se a digital não abre mais o cofre. */
    fun biometricIv(): ByteArray? = readKeys()?.biometric?.iv

    fun unlockWithBiometric(cipher: Cipher): VaultDatabase {
        val masterKey = cipher.doFinal(checkNotNull(readKeys()?.biometric).wrapped)
        try {
            return openDatabase(masterKey)
        } finally {
            masterKey.fill(0)
        }
    }

    fun hasPassword(): Boolean = readKeys()?.password != null
    fun hasRecovery(): Boolean = readKeys()?.recovery != null

    /** Lança GeneralSecurityException se a senha estiver errada. */
    fun masterKeyFromPassword(password: String): ByteArray =
        MasterPassword.unwrap(checkNotNull(readKeys()?.password), password)

    /** Lança GeneralSecurityException se as palavras não forem as deste cofre. */
    fun masterKeyFromRecovery(entropy: ByteArray): ByteArray =
        VaultCrypto.unwrapWithRecovery(checkNotNull(readKeys()?.recovery), entropy)

    /** Quem abre fecha com [close]: o app e o preenchimento automático dividem o mesmo banco aberto. */
    fun openDatabase(masterKey: ByteArray): VaultDatabase = synchronized(Companion) {
        val database = shared ?: VaultDatabase.open(context, VaultCrypto.databaseKey(masterKey)).also {
            shared = it
            crypto = SyncCrypto(masterKey)
        }
        users++
        database
    }

    /** Confere que a digital acabou de liberar a chave deste cofre. */
    fun verifyBiometric(cipher: Cipher) = cipher.doFinal(checkNotNull(readKeys()?.biometric).wrapped).fill(0)

    /** Esquece a cópia antiga antes de a chave do Keystore ser trocada, para nunca sobrar um par que não combina. */
    fun clearBiometric() = writeKeys(checkNotNull(readKeys()).withBiometric(null))

    fun setBiometric(masterKey: ByteArray, cipher: Cipher) =
        writeKeys(checkNotNull(readKeys()).withBiometric(wrap(masterKey, cipher)))

    /**
     * Troca a senha mestra, ou cria uma se o cofre só tinha palavras. A chave mestra continua a mesma: só a cópia
     * dela muda, e a senha antiga deixa de abrir. [cipher] já liberado pela digital.
     */
    fun changePassword(cipher: Cipher, password: String) {
        val keys = checkNotNull(readKeys())
        val masterKey = cipher.doFinal(checkNotNull(keys.biometric).wrapped)
        try {
            // Sempre depois da anterior, mesmo com o relógio atrasado.
            val now = maxOf(System.currentTimeMillis(), (keys.password?.changedAt ?: 0) + 1)
            writeKeys(keys.withPassword(MasterPassword.wrap(masterKey, password, now)))
        } finally {
            masterKey.fill(0)
        }
    }

    /** A senha mestra foi trocada em outro aparelho. */
    fun adoptPassword(copy: PasswordCopy) {
        val keys = checkNotNull(readKeys())
        if (copy.changedAt > (keys.password?.changedAt ?: -1)) writeKeys(keys.withPassword(copy))
    }

    private fun wrap(masterKey: ByteArray, cipher: Cipher) =
        KeyFile.Biometric(iv = cipher.iv, wrapped = cipher.doFinal(masterKey))

    private fun readKeys(): KeyFile? = try {
        KeyFile.parse(file.readFully().decodeToString())
    } catch (_: FileNotFoundException) {
        null
    }

    private fun writeKeys(keys: KeyFile) {
        val out = file.startWrite()
        try {
            out.write(keys.toJson().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    companion object {
        private var shared: VaultDatabase? = null
        private var crypto: SyncCrypto? = null
        private var users = 0

        /** O banco que já está aberto, para um trabalho em segundo plano. Também fecha com [close]. */
        fun share(): VaultDatabase? = synchronized(this) { shared?.also { users++ } }

        fun close() = synchronized(this) {
            if (--users == 0) {
                shared?.close()
                shared = null
                crypto = null
            }
        }
    }
}
