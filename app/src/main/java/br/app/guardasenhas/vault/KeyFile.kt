package br.app.guardasenhas.vault

import org.json.JSONObject
import java.util.Base64

/** As cópias cifradas da chave mestra. Sozinho, este arquivo não abre nada. */
class KeyFile(val recovery: ByteArray, val biometric: Biometric?) {
    class Biometric(val iv: ByteArray, val wrapped: ByteArray)

    fun withBiometric(biometric: Biometric?) = KeyFile(recovery, biometric)

    fun toJson(): String = JSONObject().apply {
        put("version", VERSION)
        put("recovery", encode(recovery))
        biometric?.let {
            put("biometric", JSONObject().put("iv", encode(it.iv)).put("wrapped", encode(it.wrapped)))
        }
    }.toString()

    companion object {
        private const val VERSION = 1

        /** Lança exceção se o arquivo estiver estragado ou for de uma versão mais nova do app. */
        fun parse(json: String): KeyFile {
            val root = JSONObject(json)
            require(root.getInt("version") == VERSION) { "Versão desconhecida" }
            return KeyFile(
                recovery = decode(root.getString("recovery")),
                biometric = root.optJSONObject("biometric")?.let {
                    Biometric(decode(it.getString("iv")), decode(it.getString("wrapped")))
                },
            )
        }

        private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
        private fun decode(text: String): ByteArray = Base64.getDecoder().decode(text)
    }
}
