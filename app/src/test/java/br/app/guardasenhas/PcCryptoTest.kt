package br.app.guardasenhas

import br.app.guardasenhas.pc.PcCode
import br.app.guardasenhas.pc.PcCrypto
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.spec.PKCS8EncodedKeySpec
import com.google.crypto.tink.subtle.EllipticCurves
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** Lê o que a extensão do Chrome gerou com o Web Crypto: as duas pontas precisam fazer as mesmas contas. */
class PcCryptoTest {
    private val made = JSONObject(checkNotNull(javaClass.getResource("/extensao.json")).readText())
    private val code = checkNotNull(PcCode.parse(made.getString("qr")))
    private val id = made.getString("id")

    @Test
    fun readsTheQrCode() {
        assertEquals(id, code.id)
        assertEquals("042", code.number)
        assertEquals("Chrome · Linux", code.name)
        for (other in listOf("", "https://exemplo.com", "GS1.", "GS1.abc", made.getString("qr").take(60))) {
            assertNull(PcCode.parse(other))
        }
    }

    @Test
    fun opensWhatTheExtensionSealed() {
        val open = PcCrypto.pairingKey(code.secret, PcCrypto.OPEN)
        assertEquals("pedido", PcCrypto.open(open, PcCrypto.OPEN, id, made.getString("open")))

        val session = PcCrypto.newSession(code.secret, code.publicKey, phoneKeys())
        assertArrayEquals(PcCrypto.decode(made.getString("phonePublicKey")), session.publicKey)
        assertEquals("cofre ção", PcCrypto.open(session.vaultKey, PcCrypto.VAULT, id, made.getString("vault")))
        assertEquals("mudanças", PcCrypto.open(session.changesKey, PcCrypto.CHANGES, id, made.getString("changes")))
        // De outro PC, ou usado no lugar errado, não abre.
        assertThrows(GeneralSecurityException::class.java) {
            PcCrypto.open(session.vaultKey, PcCrypto.VAULT, "outro", made.getString("vault"))
        }
        assertThrows(GeneralSecurityException::class.java) {
            PcCrypto.open(session.changesKey, PcCrypto.CHANGES, id, made.getString("vault"))
        }
    }

    @Test
    fun refusesAPointOutsideTheCurve() {
        val forged = code.publicKey.clone().also { it[64] = (it[64] + 1).toByte() }
        assertThrows(GeneralSecurityException::class.java) { PcCrypto.newSession(code.secret, forged) }
    }

    private fun phoneKeys(): KeyPair {
        val factory = KeyFactory.getInstance("EC")
        val private = factory.generatePrivate(PKCS8EncodedKeySpec(PcCrypto.decode(made.getString("phonePrivateKey"))))
        val public = EllipticCurves.getEcPublicKey(
            EllipticCurves.CurveType.NIST_P256, EllipticCurves.PointFormatType.UNCOMPRESSED,
            PcCrypto.decode(made.getString("phonePublicKey")),
        )
        return KeyPair(public, private)
    }
}
