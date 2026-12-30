package br.app.guardasenhas.pc

import com.google.crypto.tink.subtle.AesGcmJce
import com.google.crypto.tink.subtle.EllipticCurves
import com.google.crypto.tink.subtle.EllipticCurves.CurveType
import com.google.crypto.tink.subtle.EllipticCurves.PointFormatType
import com.google.crypto.tink.subtle.Hkdf
import java.nio.ByteBuffer
import java.security.KeyPair
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.util.Base64

/**
 * O que está no QR code da extensão do Chrome. Passa só pela câmera: quem lê o Drive não tem o [secret], e quem só
 * fotografou a tela não tem a chave privada do PC.
 */
class PcCode(val id: String, val secret: ByteArray, val publicKey: ByteArray, val number: String, val name: String) {
    companion object {
        private const val PREFIX = "GS1."
        private const val ID_SIZE = 16
        private const val SECRET_SIZE = 32
        private const val PUBLIC_KEY_SIZE = 65
        private const val NUMBER_SIZE = 3

        /** Nulo se o QR code for de outra coisa. */
        fun parse(text: String): PcCode? = try {
            require(text.startsWith(PREFIX))
            val bytes = ByteBuffer.wrap(Base64.getUrlDecoder().decode(text.removePrefix(PREFIX)))
            fun take(size: Int) = ByteArray(size).also(bytes::get)
            PcCode(
                id = take(ID_SIZE).joinToString("") { "%02x".format(it) },
                secret = take(SECRET_SIZE),
                publicKey = take(PUBLIC_KEY_SIZE),
                number = take(NUMBER_SIZE).decodeToString().also { require(it.all { digit -> digit in '0'..'9' }) },
                name = pcName(take(bytes.remaining()).decodeToString()),
            )
        } catch (_: RuntimeException) {
            null
        }
    }
}

/** O nome vem do PC e aparece na tela de aprovação. */
fun pcName(text: String) = text.filterNot(Char::isISOControl).trim().take(40).ifEmpty { "Chrome" }

/**
 * As chaves entre o celular e um PC. A chave mestra e a do Drive nunca vão para o PC: ele recebe uma cópia do cofre
 * cifrada só para ele, com chaves novas a cada aprovação. A extensão faz as mesmas contas com o Web Crypto.
 */
object PcCrypto {
    private const val LABEL = "guarda-senhas/pc/v1"
    private const val KEY_SIZE = 32

    const val OPEN = "open"
    const val REFUSED = "refused"
    const val VAULT = "vault"
    const val CHANGES = "changes"

    /** [vaultKey] cifra o que vai para o PC; [changesKey], o que vem dele. */
    class Session(val publicKey: ByteArray, val vaultKey: ByteArray, val changesKey: ByteArray)

    /** Lança GeneralSecurityException se [pcPublicKey] não for um ponto da curva. */
    fun newSession(
        secret: ByteArray, pcPublicKey: ByteArray, ours: KeyPair = EllipticCurves.generateKeyPair(CurveType.NIST_P256),
    ): Session {
        val theirs = EllipticCurves.getEcPublicKey(CurveType.NIST_P256, PointFormatType.UNCOMPRESSED, pcPublicKey)
        val publicKey = EllipticCurves.pointEncode(
            CurveType.NIST_P256, PointFormatType.UNCOMPRESSED, (ours.public as ECPublicKey).w,
        )
        val shared = EllipticCurves.computeSharedSecret(ours.private as ECPrivateKey, theirs)
        try {
            fun key(use: String) = derive(shared, secret, "$LABEL/$use|${encode(pcPublicKey)}|${encode(publicKey)}")
            return Session(publicKey, key(VAULT), key(CHANGES))
        } finally {
            shared.fill(0)
        }
    }

    /** Para o que é trocado fora de uma sessão: o pedido de abrir ([OPEN]) e a recusa ([REFUSED]). */
    fun pairingKey(secret: ByteArray, use: String): ByteArray = derive(secret, ByteArray(0), "$LABEL/$use")

    fun seal(key: ByteArray, use: String, pcId: String, text: String): String =
        encode(AesGcmJce(key).encrypt(text.toByteArray(), context(use, pcId)))

    /** Lança GeneralSecurityException se o texto foi alterado ou é de outro PC. */
    fun open(key: ByteArray, use: String, pcId: String, sealed: String): String =
        AesGcmJce(key).decrypt(decode(sealed), context(use, pcId)).decodeToString()

    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun decode(text: String): ByteArray = Base64.getDecoder().decode(text)

    private fun context(use: String, pcId: String) = "$LABEL/$use|$pcId".toByteArray()

    private fun derive(input: ByteArray, salt: ByteArray, info: String) =
        Hkdf.computeHkdf("HmacSha256", input, salt, info.toByteArray(), KEY_SIZE)
}
