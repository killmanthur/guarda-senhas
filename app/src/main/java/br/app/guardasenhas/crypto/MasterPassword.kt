package br.app.guardasenhas.crypto

import com.google.crypto.tink.subtle.AesGcmJce
import com.google.crypto.tink.subtle.Random
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.text.Normalizer

/**
 * Cópia da chave mestra que só a senha mestra abre.
 *
 * Uma senha criada por gente é adivinhável, ao contrário das palavras sorteadas. Por isso a chave sai do
 * Argon2id, que gasta tempo e memória de propósito: cada palpite de quem roubar o arquivo custa caro.
 */
class PasswordCopy(
    val salt: ByteArray, val memoryKb: Int, val passes: Int, val lanes: Int, val wrapped: ByteArray,
    /** Quando a pessoa trocou a senha mestra, para os outros aparelhos saberem qual vale. Zero na primeira. */
    val changedAt: Long = 0,
)

object MasterPassword {
    const val MIN_LENGTH = 11

    private const val LABEL = "guarda-senhas/v1/password"

    /** Parâmetros da RFC 9106 para aparelhos com pouca memória. Ficam gravados na cópia, então podem subir depois. */
    fun wrap(masterKey: ByteArray, password: String, changedAt: Long = 0): PasswordCopy {
        val salt = Random.randBytes(16)
        val key = derive(password, salt, memoryKb = 64 * 1024, passes = 3, lanes = 4)
        val wrapped = AesGcmJce(key).encrypt(masterKey, LABEL.toByteArray())
        key.fill(0)
        return PasswordCopy(salt, 64 * 1024, 3, 4, wrapped, changedAt)
    }

    /** Lança GeneralSecurityException se a senha estiver errada. */
    fun unwrap(copy: PasswordCopy, password: String): ByteArray {
        val key = derive(password, copy.salt, copy.memoryKb, copy.passes, copy.lanes)
        try {
            return AesGcmJce(key).decrypt(copy.wrapped, LABEL.toByteArray())
        } finally {
            key.fill(0)
        }
    }

    fun derive(password: String, salt: ByteArray, memoryKb: Int, passes: Int, lanes: Int): ByteArray {
        // Teclados diferentes podem montar "á" de dois jeitos; a normalização faz os dois darem a mesma chave.
        val bytes = Normalizer.normalize(password, Normalizer.Form.NFKC).toByteArray()
        val parameters = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt)
            .withMemoryAsKB(memoryKb)
            .withIterations(passes)
            .withParallelism(lanes)
            .build()
        val key = ByteArray(32)
        Argon2BytesGenerator().apply { init(parameters) }.generateBytes(bytes, key)
        bytes.fill(0)
        return key
    }
}
