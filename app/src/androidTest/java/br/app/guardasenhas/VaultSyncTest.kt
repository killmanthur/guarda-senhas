package br.app.guardasenhas

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.app.guardasenhas.crypto.PasswordCopy
import br.app.guardasenhas.crypto.VaultCrypto
import br.app.guardasenhas.sync.DriveFile
import br.app.guardasenhas.sync.Folder
import br.app.guardasenhas.sync.SyncCrypto
import br.app.guardasenhas.sync.SyncFile
import br.app.guardasenhas.sync.SyncResult
import br.app.guardasenhas.sync.VaultSync
import br.app.guardasenhas.vault.Entry
import br.app.guardasenhas.vault.EntryDao
import br.app.guardasenhas.vault.KeyFile
import br.app.guardasenhas.vault.SyncState
import br.app.guardasenhas.vault.VaultDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Dois aparelhos, cada um com seu banco, e uma pasta de mentira no lugar do Drive. */
@RunWith(AndroidJUnit4::class)
class VaultSyncTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val masterKey = ByteArray(32) { 7 }
    private val crypto = SyncCrypto(masterKey)
    private val keys = KeyFile(byteArrayOf(1), null, null)
    private val names = listOf("sync-a.db", "sync-b.db")
    private lateinit var databases: List<VaultDatabase>
    private val phone get() = databases[0].entries()
    private val tablet get() = databases[1].entries()

    private val files = linkedMapOf<String, String>()
    private var writes = 0
    private val folder = object : Folder {
        override fun list() = files.keys.map { DriveFile(it, it, "") }
        override fun read(file: DriveFile) = files.getValue(file.id)
        override fun create(name: String, content: String) = write(name, content)
        override fun update(file: DriveFile, content: String) = write(file.id, content)
        override fun delete(file: DriveFile) { files.remove(file.id) }
        private fun write(id: String, content: String) {
            files[id] = content
            writes++
        }
    }

    @Before
    fun open() = runBlocking {
        names.forEach(context::deleteDatabase)
        databases = names.map { VaultDatabase.open(context, VaultCrypto.databaseKey(masterKey), it) }
        databases.forEachIndexed { i, it -> it.entries().saveSyncState(SyncState(deviceId = "aparelho$i", enabled = true)) }
    }

    @After
    fun close() {
        databases.forEach { it.close() }
        names.forEach(context::deleteDatabase)
    }

    /** A senha mestra recebida de outro aparelho na última [sync]. */
    private var received: PasswordCopy? = null

    private suspend fun EntryDao.sync(crypto: SyncCrypto = this@VaultSyncTest.crypto, keys: KeyFile = this@VaultSyncTest.keys) =
        VaultSync(folder).run(this, crypto, keys, " (outra)", { received = it })

    private fun entry(password: String, time: Long) = Entry(
        id = "x", title = "Exemplo", site = "example.com", username = "maria", password = password, notes = "",
        createdAt = 1, updatedAt = time,
    )

    @Test
    fun twoDevicesShareEditsAndDeletions() = runBlocking {
        phone.save(entry("um", 1))
        assertEquals(SyncResult.DONE, phone.sync())
        assertFalse(files.values.any { it.contains("example.com") })
        tablet.sync()
        assertEquals(listOf(entry("um", 1)), tablet.list())

        tablet.save(entry("dois", 2))
        tablet.sync()
        phone.sync()
        assertEquals("dois", phone.list().single().password)

        // Nada mudou: não regrava.
        val before = writes
        phone.sync()
        tablet.sync()
        assertEquals(before, writes)

        phone.delete(phone.list().single())
        phone.sync()
        tablet.sync()
        phone.sync()
        assertTrue(phone.list().isEmpty() && tablet.list().isEmpty())
    }

    @Test
    fun editsOnBothSidesKeepBoth() = runBlocking {
        phone.save(entry("um", 1))
        phone.sync()
        tablet.sync()
        phone.save(entry("do-celular", 5))
        tablet.save(entry("do-tablet", 6))
        repeat(2) {
            phone.sync()
            tablet.sync()
        }
        assertEquals(listOf("do-celular", "do-tablet"), phone.list().map { it.password }.sorted())
        assertEquals(phone.list().toSet(), tablet.list().toSet())
    }

    @Test
    fun deletingFromDriveStopsTheOthersWithoutLosingPasswords() = runBlocking {
        phone.save(entry("um", 1))
        phone.sync()
        tablet.sync()
        VaultSync(folder).deleteAll()
        assertEquals(SyncResult.DELETED_ELSEWHERE, tablet.sync())
        assertTrue(files.isEmpty())
        assertEquals(1, tablet.list().size)
        val state = tablet.syncState()!!
        assertTrue(state.deletedElsewhere && !state.enabled)
    }

    @Test
    fun neverMixesDifferentVaults() = runBlocking {
        phone.sync()
        val before = files.toMap()
        assertEquals(SyncResult.OTHER_VAULT, tablet.sync(SyncCrypto(ByteArray(32) { 9 })))
        assertEquals(before, files)
        assertFalse(tablet.syncState()!!.enabled)
    }

    @Test
    fun oldMasterPasswordLeavesEveryFile() = runBlocking {
        fun password(id: Byte, changedAt: Long) = keys.withPassword(PasswordCopy(byteArrayOf(id), 2, 3, 4, byteArrayOf(id), changedAt))
        val old = password(1, 0)
        val new = password(2, 50)
        phone.save(entry("um", 1))
        phone.sync(keys = old)
        tablet.sync(keys = old)
        assertNull(received)

        phone.sync(keys = new)
        assertNull(received)
        assertEquals(2, files.size)
        for (json in files.values) {
            val file = SyncFile.parse(json)
            assertEquals(50L, file.keys.password!!.changedAt)
            assertEquals("um", crypto.open(file).entries.getValue("x").password)
        }
        tablet.sync(keys = old)
        assertEquals(50L, received!!.changedAt)
        assertTrue(files.values.all { SyncFile.parse(it).keys.password!!.changedAt == 50L })
    }

    @Test
    fun findsTheVaultToRestore() = runBlocking {
        assertNull(VaultSync(folder).find())
        phone.save(entry("um", 1))
        phone.sync()
        val found = VaultSync(folder).find()!!
        assertEquals("um", crypto.open(found.files.single()).entries.getValue("x").password)
    }
}
