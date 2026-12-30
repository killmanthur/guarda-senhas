package br.app.guardasenhas.crypto

import com.google.crypto.tink.subtle.AesGcmJce
import com.google.crypto.tink.subtle.Hkdf
import com.google.crypto.tink.subtle.Random

/**
 * As contas com chaves, todas feitas pelo Tink.
 *
 * O cofre tem uma chave mestra sorteada. Ela nunca é guardada aberta: ficam no aparelho cópias cifradas,
 * uma pela digital ([BiometricKey]) e outra pela senha mestra ([MasterPassword]), pelas palavras de
 * recuperação (aqui) ou por ambas.
 */
object VaultCrypto {
    private const val KEY_SIZE = 32

    // Os rótulos fazem parte do formato do cofre: mudar um deles deixa os cofres existentes ilegíveis.
    private const val DATABASE = "guarda-senhas/v1/database"
    private const val RECOVERY = "guarda-senhas/v1/recovery"

    const val SYNC = "guarda-senhas/v1/sync"
    private const val VAULT_ID = "guarda-senhas/v1/vault-id"

    fun newMasterKey(): ByteArray = Random.randBytes(KEY_SIZE)

    /**
     * Chave do SQLCipher no formato "raw" (x'hex'), que dispensa a derivação lenta por senha:
     * a chave já é aleatória.
     */
    fun databaseKey(masterKey: ByteArray): ByteArray {
        val key = derive(masterKey, DATABASE)
        val hex = "0123456789abcdef"
        val raw = ByteArray(3 + key.size * 2)
        raw[0] = 'x'.code.toByte()
        raw[1] = '\''.code.toByte()
        key.forEachIndexed { i, byte ->
            raw[2 + i * 2] = hex[(byte.toInt() shr 4) and 0xF].code.toByte()
            raw[3 + i * 2] = hex[byte.toInt() and 0xF].code.toByte()
        }
        raw[raw.lastIndex] = '\''.code.toByte()
        key.fill(0)
        return raw
    }

    /** Chave dos arquivos que vão para o Drive. */
    fun syncKey(masterKey: ByteArray): ByteArray = derive(masterKey, SYNC)

    /** Nome público do cofre, igual em todos os aparelhos que têm a mesma chave mestra. */
    fun vaultId(masterKey: ByteArray): String = derive(masterKey, VAULT_ID).take(16).joinToString("") { "%02x".format(it) }

    /** AES-GCM. Saída: iv (12 bytes) + texto cifrado + tag (16 bytes), o mesmo arranjo que o Web Crypto lê. */
    fun wrapWithRecovery(masterKey: ByteArray, entropy: ByteArray): ByteArray =
        recoveryAead(entropy).encrypt(masterKey, RECOVERY.toByteArray())

    /** Lança GeneralSecurityException se as palavras forem de outro cofre. */
    fun unwrapWithRecovery(wrapped: ByteArray, entropy: ByteArray): ByteArray =
        recoveryAead(entropy).decrypt(wrapped, RECOVERY.toByteArray())

    private fun recoveryAead(entropy: ByteArray): AesGcmJce {
        val key = derive(entropy, RECOVERY)
        return AesGcmJce(key).also { key.fill(0) }
    }

    private fun derive(secret: ByteArray, label: String): ByteArray =
        Hkdf.computeHkdf("HmacSha256", secret, ByteArray(0), label.toByteArray(), KEY_SIZE)
}
