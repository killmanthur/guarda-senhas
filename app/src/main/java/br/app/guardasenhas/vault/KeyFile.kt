package br.app.guardasenhas.vault

import br.app.guardasenhas.crypto.PasswordCopy
import org.json.JSONObject
import java.util.Base64

/** As cópias cifradas da chave mestra. Sozinho, este arquivo não abre nada. */
class KeyFile(val recovery: ByteArray?, val password: PasswordCopy?, val biometric: Biometric?) {
    init {
        require(recovery != null || password != null) { "Só a digital não basta: o Android pode destruir a chave dela" }
    }

    class Biometric(val iv: ByteArray, val wrapped: ByteArray)

    fun withPassword(password: PasswordCopy) = KeyFile(recovery, password, biometric)

    fun withBiometric(biometric: Biometric?) = KeyFile(recovery, password, biometric)

    fun toJson(): String = JSONObject().apply {
        put("version", VERSION)
        recovery?.let { put("recovery", encode(it)) }
        password?.let {
            put(
                "password",
                JSONObject().put("kdf", ARGON2ID).put("salt", encode(it.salt)).put("memoryKb", it.memoryKb)
                    .put("passes", it.passes).put("lanes", it.lanes).put("wrapped", encode(it.wrapped))
                    .put("changedAt", it.changedAt),
            )
        }
        biometric?.let {
            put("biometric", JSONObject().put("iv", encode(it.iv)).put("wrapped", encode(it.wrapped)))
        }
    }.toString()

    companion object {
        private const val VERSION = 1
        private const val ARGON2ID = "argon2id"

        /** Lança exceção se o arquivo estiver estragado ou for de uma versão mais nova do app. */
        fun parse(json: String): KeyFile {
            val root = JSONObject(json)
            require(root.getInt("version") == VERSION) { "Versão desconhecida" }
            return KeyFile(
                recovery = if (root.has("recovery")) decode(root.getString("recovery")) else null,
                password = root.optJSONObject("password")?.let {
                    require(it.getString("kdf") == ARGON2ID) { "Derivação desconhecida" }
                    // O arquivo também pode vir do Drive: contas absurdas travariam o celular.
                    require(it.getInt("memoryKb") <= 1024 * 1024 && it.getInt("passes") <= 100)
                    PasswordCopy(
                        decode(it.getString("salt")), it.getInt("memoryKb"), it.getInt("passes"), it.getInt("lanes"),
                        decode(it.getString("wrapped")), it.optLong("changedAt"),
                    )
                },
                biometric = root.optJSONObject("biometric")?.let {
                    Biometric(decode(it.getString("iv")), decode(it.getString("wrapped")))
                },
            )
        }

        private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
        private fun decode(text: String): ByteArray = Base64.getDecoder().decode(text)
    }
}
