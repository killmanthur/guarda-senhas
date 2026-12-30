package br.app.guardasenhas

import br.app.guardasenhas.crypto.MasterPassword
import br.app.guardasenhas.crypto.PasswordCopy
import br.app.guardasenhas.crypto.VaultCrypto
import br.app.guardasenhas.vault.KeyFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class VaultCryptoTest {
    private val masterKey = ByteArray(32) { it.toByte() }
    private val entropy = ByteArray(16) { (it + 100).toByte() }

    @Test
    fun recoveryWordsOpenOnlyTheirVault() {
        val wrapped = VaultCrypto.wrapWithRecovery(masterKey, entropy)
        assertEquals(12 + 32 + 16, wrapped.size)
        assertArrayEquals(masterKey, VaultCrypto.unwrapWithRecovery(wrapped, entropy))
        assertThrows(GeneralSecurityException::class.java) { VaultCrypto.unwrapWithRecovery(wrapped, ByteArray(16)) }

        wrapped[20] = (wrapped[20] + 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { VaultCrypto.unwrapWithRecovery(wrapped, entropy) }
    }

    /** Cofres já criados dependem destes valores: se este teste quebrar, eles deixam de abrir. */
    @Test
    fun formatIsFrozen() {
        assertEquals(DATABASE_KEY, VaultCrypto.databaseKey(masterKey).decodeToString())

        // Decifra só com o AES-GCM padrão, como o Web Crypto fará na extensão.
        val wrapped = VaultCrypto.wrapWithRecovery(masterKey, entropy)
        val key = RECOVERY_KEY.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val plain = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, wrapped, 0, 12))
            updateAAD("guarda-senhas/v1/recovery".toByteArray())
            doFinal(wrapped, 12, wrapped.size - 12)
        }
        assertArrayEquals(masterKey, plain)
    }

    @Test
    fun masterPasswordOpensOnlyItsVault() {
        val copy = MasterPassword.wrap(masterKey, "Olá mundo, senha de teste")
        assertArrayEquals(masterKey, MasterPassword.unwrap(copy, "Olá mundo, senha de teste"))
        // O mesmo "á", montado com letra + acento.
        assertArrayEquals(masterKey, MasterPassword.unwrap(copy, "Ola\u0301 mundo, senha de teste"))
        assertThrows(GeneralSecurityException::class.java) { MasterPassword.unwrap(copy, "olá mundo, senha de teste") }
    }

    /** Valor calculado pela implementação de referência do Argon2, em C. Mudar isto tranca cofres existentes. */
    @Test
    fun argon2MatchesTheReference() {
        val key = MasterPassword.derive("Olá mundo, senha de teste", ByteArray(16) { it.toByte() }, 64 * 1024, 3, 4)
        assertEquals(ARGON2_KEY, key.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun keyFileNeedsPasswordOrWords() {
        val copy = PasswordCopy(byteArrayOf(1), 2, 3, 4, byteArrayOf(5))
        val read = KeyFile.parse(KeyFile(recovery = null, password = copy, biometric = null).toJson())
        assertNull(read.recovery)
        val password = read.password!!
        assertArrayEquals(copy.salt, password.salt)
        assertArrayEquals(copy.wrapped, password.wrapped)
        assertEquals(listOf(2, 3, 4), listOf(password.memoryKb, password.passes, password.lanes))
        assertThrows(IllegalArgumentException::class.java) { KeyFile(null, null, null) }
        assertThrows(Exception::class.java) { KeyFile.parse("{\"version\":1}") }
    }

    @Test
    fun keyFileRoundTrip() {
        val keys = KeyFile(byteArrayOf(1, 2, 3), null, KeyFile.Biometric(byteArrayOf(4), byteArrayOf(5, 6)))
        val read = KeyFile.parse(keys.toJson())
        assertArrayEquals(keys.recovery, read.recovery)
        assertArrayEquals(keys.biometric!!.iv, read.biometric!!.iv)
        assertArrayEquals(keys.biometric.wrapped, read.biometric.wrapped)

        val withoutBiometric = KeyFile.parse(keys.withBiometric(null).toJson())
        assertNull(withoutBiometric.biometric)
        assertFalse(withoutBiometric.toJson().contains("biometric"))
        assertThrows(Exception::class.java) { KeyFile.parse("{\"version\":2,\"recovery\":\"AQID\"}") }
        assertThrows(Exception::class.java) { KeyFile.parse("") }
    }

    private companion object {
        const val ARGON2_KEY = "e99f7b609993570d9ccbe3e93b4a7766442b584531132adf30c4dd6e67ae81ed"
        const val DATABASE_KEY = "x'c6aeca8ed31293aa1464e9f308bee8dccdf7e9b191d0a0db10b7214b19e7383a'"
        const val RECOVERY_KEY = "40a28b5918bb697534248640d0c583beee8e73d36e6638129861aef08b1f7896"
    }
}
