package br.app.guardasenhas.sync

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class DriveFile(val id: String, val name: String, val modified: String)

class DriveException(val status: Int) : IOException("Drive respondeu $status")

/** Uma pasta com os arquivos do cofre. Bloqueia a thread que chama. */
interface Folder {
    fun list(): List<DriveFile>
    fun read(file: DriveFile): String
    fun create(name: String, content: String)
    fun update(file: DriveFile, content: String)
    fun delete(file: DriveFile)
}

/** A pasta escondida (appDataFolder) do Drive da pessoa: só este app a enxerga. */
class Drive(private val token: String, private val server: String = "https://www.googleapis.com") : Folder {
    override fun list(): List<DriveFile> = buildList {
        var page: String? = null
        do {
            val next = page?.let { "&pageToken=" + URLEncoder.encode(it, "UTF-8") }.orEmpty()
            val answer = JSONObject(
                call("GET", "/drive/v3/files?spaces=appDataFolder&pageSize=100&fields=nextPageToken,files(id,name,modifiedTime)$next"),
            )
            val files = answer.getJSONArray("files")
            for (i in 0 until files.length()) files.getJSONObject(i).run {
                add(DriveFile(getString("id"), getString("name"), getString("modifiedTime")))
            }
            page = answer.optString("nextPageToken").ifEmpty { null }
        } while (page != null)
    }

    override fun read(file: DriveFile): String = call("GET", "/drive/v3/files/${file.id}?alt=media")

    override fun create(name: String, content: String) {
        val boundary = "guarda-senhas"
        val metadata = JSONObject().put("name", name).put("parents", listOf("appDataFolder"))
        val body = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n" +
            "--$boundary\r\nContent-Type: application/json\r\n\r\n$content\r\n--$boundary--"
        call("POST", "/upload/drive/v3/files?uploadType=multipart", body, "multipart/related; boundary=$boundary")
    }

    override fun update(file: DriveFile, content: String) {
        // HttpURLConnection não conhece PATCH; o Google aceita o método verdadeiro neste cabeçalho.
        call("POST", "/upload/drive/v3/files/${file.id}?uploadType=media", content, "application/json", "PATCH")
    }

    override fun delete(file: DriveFile) {
        try {
            call("DELETE", "/drive/v3/files/${file.id}")
        } catch (e: DriveException) {
            if (e.status != 404) throw e // Outro aparelho apagou antes.
        }
    }

    private fun call(
        method: String, path: String, body: String? = null, type: String? = null, realMethod: String? = null,
    ): String {
        val connection = URL(server + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.useCaches = false
            connection.setRequestProperty("Authorization", "Bearer $token")
            if (realMethod != null) connection.setRequestProperty("X-HTTP-Method-Override", realMethod)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", type)
                val bytes = body.toByteArray()
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            if (connection.responseCode !in 200..299) throw DriveException(connection.responseCode)
            return connection.inputStream.use { input ->
                val answer = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    answer.write(buffer, 0, read)
                    if (answer.size() > MAX_BYTES) throw IOException("Resposta grande demais")
                }
                answer.toString("UTF-8")
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 20_000
        const val MAX_BYTES = 50 * 1024 * 1024
    }
}
