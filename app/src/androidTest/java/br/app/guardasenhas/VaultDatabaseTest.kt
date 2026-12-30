package br.app.guardasenhas

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.app.guardasenhas.crypto.VaultCrypto
import br.app.guardasenhas.vault.AppLink
import br.app.guardasenhas.vault.Entry
import br.app.guardasenhas.vault.IgnoredAlert
import br.app.guardasenhas.vault.Leak
import br.app.guardasenhas.vault.VaultDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VaultDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val key = VaultCrypto.databaseKey(ByteArray(32) { 7 })
    private val entry = Entry(
        title = "Exemplo", site = "example.com", username = "maria", password = "s3nha-de-teste",
        notes = "", createdAt = 1, updatedAt = 1,
    )

    @Before
    @After
    fun clean() {
        context.deleteDatabase(NAME)
    }

    private fun open(key: ByteArray) = VaultDatabase.open(context, key.copyOf(), NAME)

    @Test
    fun keepsEntriesAndNeverWritesThemInTheClear() = runBlocking {
        open(key).run {
            entries().save(entry)
            // Ainda aberto: olha também o -wal, onde a escrita cai primeiro.
            val files = context.getDatabasePath(NAME).parentFile!!.listFiles()!!.filter { it.name.startsWith(NAME) }
            assertTrue(files.isNotEmpty())
            for (file in files) {
                val content = file.readBytes().toString(Charsets.ISO_8859_1)
                assertFalse(file.name, content.contains(entry.password))
                assertFalse(file.name, content.contains(entry.site))
                assertFalse(file.name, content.startsWith("SQLite format 3"))
            }
            close()
        }
        open(key).run {
            assertEquals(listOf(entry), entries().all().first())
            entries().delete(entry)
            assertEquals(emptyList<Entry>(), entries().all().first())
            close()
        }
    }

    /** O tratamento padrão de banco "corrompido" do Android é apagar o arquivo. Aqui isso seria perder tudo. */
    @Test
    fun wrongKeyFailsWithoutDeletingTheVault() = runBlocking {
        open(key).run {
            entries().save(entry)
            close()
        }
        assertThrows(Exception::class.java) { open(VaultCrypto.databaseKey(ByteArray(32) { 8 })) }
        open(key).run {
            assertEquals(listOf(entry), entries().all().first())
            close()
        }
    }

    @Test
    fun deletingAnEntryForgetsItsApps() = runBlocking {
        open(key).run {
            val link = AppLink(entry.id, "com.exemplo", "certificado")
            entries().save(entry)
            entries().saveLinks(listOf(link))
            // Editar a senha não pode esquecer o app.
            entries().save(entry.copy(password = "outra"))
            assertEquals(listOf(link), entries().links())
            entries().delete(entry)
            assertEquals(emptyList<AppLink>(), entries().links())
            close()
        }
    }

    @Test
    fun forgetsLeaksOfPasswordsThatNoLongerExist() = runBlocking {
        open(key).run {
            val fresh = Leak("A", 3, 10_000)
            entries().saveLeak(Leak("A", 0, 1))
            entries().saveLeak(fresh)
            entries().saveLeak(Leak("B", 5, 9_999))
            entries().forgetOldLeaks(before = 10_000)
            assertEquals(listOf(fresh), entries().leaks().first())
            close()
        }
    }

    @Test
    fun ignoredAlertsSurviveEditsAndLeaveWithTheEntry() = runBlocking {
        open(key).run {
            val alert = IgnoredAlert(entry.id, "A")
            entries().save(entry)
            entries().ignoreAlerts(listOf(alert))
            entries().save(entry.copy(notes = "outra"))
            assertEquals(listOf(alert), entries().ignoredAlerts().first())
            entries().restoreAlerts(setOf(entry.id))
            assertEquals(emptyList<IgnoredAlert>(), entries().ignoredAlerts().first())
            entries().ignoreAlerts(listOf(alert))
            entries().delete(entry)
            assertEquals(emptyList<IgnoredAlert>(), entries().ignoredAlerts().first())
            close()
        }
    }

    private companion object {
        const val NAME = "test.db"
    }
}
