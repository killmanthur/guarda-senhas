package br.app.guardasenhas

import br.app.guardasenhas.leaks.PwnedPasswords
import br.app.guardasenhas.leaks.Strength
import br.app.guardasenhas.leaks.dueForCheck
import br.app.guardasenhas.leaks.healthOf
import br.app.guardasenhas.leaks.leakHash
import br.app.guardasenhas.vault.Entry
import br.app.guardasenhas.vault.IgnoredAlert
import br.app.guardasenhas.vault.Leak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class HealthTest {
    private fun entry(id: String, password: String, site: String = "$id.example") = Entry(
        id = id, title = id, site = site, username = "maria", password = password, notes = "", createdAt = 1, updatedAt = 1,
    )

    private val now = TimeUnit.DAYS.toMillis(1000)
    private fun daysAgo(days: Long) = now - TimeUnit.DAYS.toMillis(days)

    @Test
    fun hashIsTheOneTheServiceUses() =
        assertEquals("5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8", leakHash("password"))

    @Test
    fun countsOnlyTheExactPassword() {
        val hash = leakHash("password").drop(5)
        val other = "0018A45C4D1DEF81644B54AB7F969B88D65"
        assertEquals(52_256_179, PwnedPasswords.countIn(sequenceOf("$other:10", "$hash:52256179"), hash))
        assertEquals(0, PwnedPasswords.countIn(sequenceOf("$other:10"), hash))
        // Código falso, só para encher a resposta.
        assertEquals(0, PwnedPasswords.countIn(sequenceOf("$hash:0"), hash))
        assertThrows(IOException::class.java) { PwnedPasswords.countIn(sequenceOf("<html>", "Entre na rede"), hash) }
    }

    /** O pedido inteiro, como sai do aparelho. */
    @Test
    fun sendsOnlyFiveCharacters() {
        val hash = leakHash("password")
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            var request = ""
            val answering = thread {
                server.accept().use { socket ->
                    request = socket.getInputStream().bufferedReader().lineSequence().takeWhile { it.isNotEmpty() }.joinToString("\n")
                    val body = "${hash.drop(5)}:7\r\n"
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\n\r\n$body".toByteArray())
                }
            }
            assertEquals(7, PwnedPasswords("http://127.0.0.1:${server.localPort}").count(hash))
            answering.join()
            assertTrue(request, request.startsWith("GET /range/5BAA6 HTTP"))
            assertTrue(request, request.contains("Add-Padding: true"))
            assertFalse(request, request.contains(hash.drop(5), ignoreCase = true))
        }
    }

    @Test
    fun checksNewPasswordsAndTheOnesNotCheckedForAWeek() {
        val entries = listOf(entry("nova", "a"), entry("recente", "b"), entry("antiga", "c"), entry("futura", "d"), entry("vazia", ""))
        val leaks = listOf(
            Leak(leakHash("b"), 0, daysAgo(6)), Leak(leakHash("c"), 0, daysAgo(7)), Leak(leakHash("d"), 0, daysAgo(-2)),
        )
        assertEquals(setOf(leakHash("a"), leakHash("c"), leakHash("d")), dueForCheck(entries, leaks, now))
    }

    @Test
    fun aLeakBelongsToThePasswordAndNotToTheEntry() {
        val leaks = listOf(Leak(leakHash("vazada"), 9, daysAgo(1)), Leak(leakHash("boa"), 0, daysAgo(3)))
        val health = healthOf(listOf(entry("a", "vazada"), entry("b", "boa")), leaks) { false }
        assertEquals(mapOf("a" to 9), health.leaked)
        assertEquals(daysAgo(3), health.checkedAt)
        val changed = healthOf(listOf(entry("a", "trocada"), entry("b", "boa")), leaks) { false }
        assertTrue(changed.isClean)
        assertNull(changed.checkedAt)
    }

    @Test
    fun sameSiteAndItsAppAreNotReuse() {
        val entries = listOf(
            entry("site", "x", "accounts.loja.example"), entry("app", "x", "android://cert@example.loja.app/"),
            entry("banco", "y"), entry("jogo", "y"), entry("vazia", ""), entry("vazia2", ""),
        )
        val reused = healthOf(entries, emptyList()) { false }.reused.mapValues { (_, others) -> others.map { it.id } }
        assertEquals(mapOf("banco" to listOf("jogo"), "jogo" to listOf("banco")), reused)
    }

    @Test
    fun ignoredUntilThePasswordChanges() {
        val entries = listOf(entry("teste", "admin123"), entry("real", "admin123"))
        val leaks = listOf(Leak(leakHash("admin123"), 9, now), Leak(leakHash("nova"), 4, now))
        val ignored = listOf(IgnoredAlert("teste", leakHash("admin123")))
        val health = healthOf(entries, leaks, ignored) { true }
        assertEquals(setOf("teste"), health.ignored)
        // Quem não foi ignorada continua com todos os avisos.
        listOf(health.leaked.keys, health.reused.keys, health.weak).forEach { assertEquals(setOf("real"), it) }

        val changed = healthOf(listOf(entry("teste", "nova")), leaks, ignored) { true }
        assertEquals(emptySet<String>(), changed.ignored)
        assertEquals(mapOf("teste" to 4), changed.leaked)
    }

    @Test
    fun tellsWeakFromStrong() {
        val strength = Strength()
        listOf("123456", "senha123", "P@ssw0rd!", "Brasil2024").forEach { assertTrue(it, strength.isWeak(it)) }
        listOf("vR7#qLm2!xZt9Kd", "girafa-tambor-nuvem-pedal").forEach { assertFalse(it, strength.isWeak(it)) }
        assertFalse(strength.isWeak("k9#Lq2".repeat(500)))
    }
}
