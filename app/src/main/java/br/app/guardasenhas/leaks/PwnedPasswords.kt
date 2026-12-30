package br.app.guardasenhas.leaks

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** O código que o Have I Been Pwned usa no lugar da senha: SHA-1 em hexadecimal. */
fun leakHash(password: String): String =
    MessageDigest.getInstance("SHA-1").digest(password.toByteArray()).joinToString("") { "%02X".format(it) }

/**
 * Quantas vezes uma senha apareceu em vazamentos. Saem do aparelho só os 5 primeiros dos 40 caracteres do código dela:
 * o serviço devolve todos os que começam igual, e a comparação é feita aqui.
 */
class PwnedPasswords(private val server: String = "https://api.pwnedpasswords.com") {
    fun count(hash: String): Int {
        val connection = URL("$server/range/${hash.take(PREFIX)}").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("User-Agent", "GuardaSenhas")
            // Enche a resposta com códigos falsos, para o tamanho dela não dar pista de qual foi o pedido.
            connection.setRequestProperty("Add-Padding", "true")
            if (connection.responseCode != 200) throw IOException("Resposta ${connection.responseCode}")
            return connection.inputStream.bufferedReader().useLines { countIn(it, hash.drop(PREFIX)) }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val PREFIX = 5
        private const val TIMEOUT_MILLIS = 10_000
        private val LINE = Regex("([0-9A-F]{35}):(\\d+)")

        /** Zero se não está na lista. Os códigos falsos vêm com zero. */
        fun countIn(lines: Sequence<String>, suffix: String): Int {
            var count = 0L
            var known = 0
            for (line in lines) {
                val (code, times) = LINE.matchEntire(line.trim())?.destructured ?: continue
                known++
                if (code == suffix) count = times.toLong()
            }
            // Uma página de erro não pode passar por "não vazou".
            if (known == 0) throw IOException("Resposta desconhecida")
            return count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }
    }
}
