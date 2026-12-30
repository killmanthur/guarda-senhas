package br.app.guardasenhas

import br.app.guardasenhas.crypto.PasswordCopy
import br.app.guardasenhas.crypto.VaultCrypto
import br.app.guardasenhas.sync.Drive
import br.app.guardasenhas.sync.DriveException
import br.app.guardasenhas.sync.Snapshot
import br.app.guardasenhas.sync.SyncCrypto
import br.app.guardasenhas.sync.SyncFile
import br.app.guardasenhas.vault.Entry
import br.app.guardasenhas.vault.KeyFile
import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.GeneralSecurityException

class SyncTest {
    private val masterKey = ByteArray(32) { it.toByte() }
    private val keys = KeyFile(byteArrayOf(1), PasswordCopy(byteArrayOf(1), 2, 3, 4, byteArrayOf(5)), KeyFile.Biometric(byteArrayOf(6), byteArrayOf(7)))

    private fun entry(id: String, password: String, time: Long) =
        Entry(id = id, title = id, site = "", username = "u", password = password, notes = "", createdAt = 1, updatedAt = time)

    private fun snapshot(vararg entries: Entry, deleted: Map<String, Long> = emptyMap()) =
        Snapshot(entries.associateBy { it.id }, deleted)

    private fun Snapshot.passwords() = entries.values.map { it.password }.sorted()

    @Test
    fun newestWinsInBothDirections() {
        val old = snapshot(entry("a", "velha", 1), entry("b", "so-aqui", 1))
        val new = snapshot(entry("a", "nova", 2), entry("c", "so-la", 1))
        val base = mapOf("a" to 1L)
        val here = old.merge(listOf(new), base, " (2)")
        assertEquals(listOf("nova", "so-aqui", "so-la"), here.passwords())
        assertEquals(here, new.merge(listOf(old), base, " (2)"))
    }

    @Test
    fun sameTimeStillConverges() {
        val one = snapshot(entry("a", "x", 5))
        val two = snapshot(entry("a", "y", 5))
        assertEquals(one.merge(listOf(two), emptyMap(), ""), two.merge(listOf(one), emptyMap(), ""))
    }

    @Test
    fun deletionsTravelButDoNotEraseLaterEdits() {
        val deleted = snapshot(deleted = mapOf("a" to 5L))
        assertEquals(0, snapshot(entry("a", "p", 4)).merge(listOf(deleted), emptyMap(), "").entries.size)
        // Um aparelho antigo, que ainda tem a senha, não a ressuscita.
        val after = deleted.merge(listOf(snapshot(entry("a", "p", 4))), emptyMap(), "")
        assertEquals(deleted, after)
        val edited = deleted.merge(listOf(snapshot(entry("a", "depois", 6))), emptyMap(), "")
        assertEquals(listOf("depois"), edited.passwords())
        assertTrue(edited.deleted.isEmpty())
    }

    @Test
    fun changesOnBothSidesKeepBothPasswords() {
        val base = mapOf("a" to 1L)
        val phone = snapshot(entry("a", "do-celular", 10))
        val tablet = snapshot(entry("a", "do-tablet", 11))
        val here = phone.merge(listOf(tablet), base, " (2)")
        assertEquals(listOf("do-celular", "do-tablet"), here.passwords())
        assertEquals("do-tablet", here.entries.getValue("a").password)
        // O outro lado, notando sozinho o mesmo conflito, chega ao mesmo resultado; e juntar de novo não duplica.
        assertEquals(here, tablet.merge(listOf(phone), base, " (2)"))
        assertEquals(here, here.merge(listOf(tablet, phone), base, " (2)"))
        // Só um lado mudou: não é conflito.
        assertEquals(1, snapshot(entry("a", "velha", 1)).merge(listOf(tablet), base, " (2)").entries.size)
    }

    @Test
    fun driveNeverSeesTheContent() {
        val crypto = SyncCrypto(masterKey)
        val original = snapshot(entry("a", "s3nha", 1), deleted = mapOf("b" to 2L))
        val json = crypto.seal(original, keys).toJson()
        assertFalse(json.contains("s3nha"))
        val read = SyncFile.parse(json)
        assertNull("a digital é só deste aparelho", read.keys.biometric)
        assertEquals(original, crypto.open(read))

        val tampered = SyncFile(read.vaultId, read.keysJson, read.data.copyOf().also { it[20] = (it[20] + 1).toByte() })
        assertThrows(GeneralSecurityException::class.java) { crypto.open(tampered) }
        assertThrows(GeneralSecurityException::class.java) { SyncCrypto(ByteArray(32)).open(read) }
        // Trocar as cópias da chave por outras também é notado.
        val swapped = SyncFile(read.vaultId, keys.withPassword(PasswordCopy(byteArrayOf(9), 2, 3, 4, byteArrayOf(5), 99)).toJson(), read.data)
        assertThrows(GeneralSecurityException::class.java) { crypto.open(swapped) }
    }

    /** Calculados à parte, em Python. Mudar isto impede ler os arquivos que já estão no Drive. */
    @Test
    fun formatIsFrozen() {
        val hex = VaultCrypto.syncKey(masterKey).joinToString("") { "%02x".format(it) }
        assertEquals("3d0488064f49e4f2bc6dd7b2485b03f494ddd312b2a83ef710aa096d9a0001de", hex)
        assertEquals("7819c343dbecfca8ab9c6a6937852435", VaultCrypto.vaultId(masterKey))
    }

    /** Um Drive de mentira, só com o que o app usa. */
    @Test
    fun speaksToDrive() {
        val files = linkedMapOf<String, Pair<String, String>>()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val query = exchange.requestURI.query.orEmpty()
            val method = exchange.requestHeaders.getFirst("X-HTTP-Method-Override") ?: exchange.requestMethod
            val body = exchange.requestBody.readBytes().decodeToString()
            val id = path.substringAfterLast('/')
            var status = 200
            var answer = "{}"
            when {
                exchange.requestHeaders.getFirst("Authorization") != "Bearer certo" -> status = 401
                method == "GET" && id == "files" -> {
                    // Uma por página, para exercitar a paginação.
                    val index = Regex("pageToken=(\\d+)").find(query)?.groupValues?.get(1)?.toInt() ?: 0
                    val item = files.entries.elementAtOrNull(index)
                    val list = listOfNotNull(item).map { mapOf("id" to it.key, "name" to it.value.first, "modifiedTime" to "t") }
                    answer = JSONObject().put("files", list)
                        .apply { if (index + 1 < files.size) put("nextPageToken", "${index + 1}") }.toString()
                }
                method == "POST" && id == "files" -> {
                    val parts = body.split("--guarda-senhas").map { it.substringAfter("\r\n\r\n").removeSuffix("\r\n") }
                    val metadata = JSONObject(parts[1])
                    assertEquals("appDataFolder", metadata.getJSONArray("parents").getString(0))
                    files["id${files.size}"] = metadata.getString("name") to parts[2]
                }
                id !in files -> status = 404
                method == "GET" -> answer = files.getValue(id).second
                method == "PATCH" -> files[id] = files.getValue(id).first to body
                method == "DELETE" -> files.remove(id)
            }
            val bytes = answer.toByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val address = "http://127.0.0.1:${server.address.port}"
            val drive = Drive("certo", address)
            assertEquals(0, drive.list().size)
            drive.create("um", "{\"a\":\"ção\"}")
            drive.create("dois", "2")
            val (one, two) = drive.list()
            assertEquals("{\"a\":\"ção\"}", drive.read(one))
            drive.update(two, "22")
            assertEquals("22", drive.read(two))
            drive.delete(one)
            drive.delete(one) // Já apagado: tudo bem.
            assertEquals(listOf("dois"), drive.list().map { it.name })
            assertEquals(401, assertThrows(DriveException::class.java) { Drive("errado", address).list() }.status)
        } finally {
            server.stop(0)
        }
    }
}
