package br.app.guardasenhas

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.app.guardasenhas.crypto.VaultCrypto
import br.app.guardasenhas.pc.PcCrypto
import br.app.guardasenhas.pc.PcRequest
import br.app.guardasenhas.pc.PcSync
import br.app.guardasenhas.pc.trustPc
import br.app.guardasenhas.sync.DriveFile
import br.app.guardasenhas.sync.Folder
import br.app.guardasenhas.sync.Snapshot
import br.app.guardasenhas.sync.SyncCrypto
import br.app.guardasenhas.sync.SyncResult
import br.app.guardasenhas.sync.VaultSync
import br.app.guardasenhas.vault.Entry
import br.app.guardasenhas.vault.KeyFile
import br.app.guardasenhas.vault.SyncState
import br.app.guardasenhas.vault.VaultDatabase
import com.google.crypto.tink.subtle.EllipticCurves
import java.security.interfaces.ECPublicKey
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** O celular e uma pasta de mentira. O PC é imitado com as chaves que ficaram no banco. */
@RunWith(AndroidJUnit4::class)
class PcSyncTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val masterKey = ByteArray(32) { 7 }
    private lateinit var database: VaultDatabase
    private val dao get() = database.entries()

    private val files = linkedMapOf<String, String>()
    private var version = 0
    private val versions = mutableMapOf<String, Int>()
    private val folder = object : Folder {
        override fun list() = files.keys.map { DriveFile(it, it, "${versions[it]}") }
        override fun read(file: DriveFile) = files.getValue(file.id)
        override fun create(name: String, content: String) = put(name, content)
        override fun update(file: DriveFile, content: String) = put(file.id, content)
        override fun delete(file: DriveFile) { files.remove(file.id) }
    }
    private val sync = PcSync(folder, PcSync.Cache())

    private fun put(name: String, content: String) {
        files[name] = content
        versions[name] = ++version
    }

    private val id = "0123456789abcdef0123456789abcdef"
    private val secret = ByteArray(32) { 3 }
    private val publicKey = EllipticCurves.pointEncode(
        EllipticCurves.CurveType.NIST_P256, EllipticCurves.PointFormatType.UNCOMPRESSED,
        (EllipticCurves.generateKeyPair(EllipticCurves.CurveType.NIST_P256).public as ECPublicKey).w,
    )
    private val entry = Entry(
        id = "x", title = "Exemplo", site = "example.com", username = "maria", password = "segredo", notes = "",
        createdAt = 1, updatedAt = 1,
    )

    @Before
    fun open() = runBlocking {
        context.deleteDatabase(NAME)
        database = VaultDatabase.open(context, VaultCrypto.databaseKey(masterKey), NAME)
        dao.save(entry)
        dao.trustPc(PcRequest.Open(id, 1, "Chrome", publicKey, "042", secret), NOW)
    }

    @After
    fun close() {
        database.close()
        context.deleteDatabase(NAME)
    }

    private suspend fun received(): JSONObject {
        val pc = checkNotNull(dao.pc(id))
        val sealed = JSONObject(files.getValue(PcSync.phoneFile(id))).getString("vault")
        return JSONObject(PcCrypto.open(PcCrypto.decode(checkNotNull(pc.vaultKey)), PcCrypto.VAULT, id, sealed))
    }

    private suspend fun askChanges(vararg changes: JSONObject) {
        val key = PcCrypto.decode(checkNotNull(dao.pc(id)?.changesKey))
        val sealed = PcCrypto.seal(key, PcCrypto.CHANGES, id, JSONArray(changes.toList()).toString())
        put(PcSync.pcFile(id), JSONObject().put("version", 1).put("changes", sealed).toString())
    }

    private fun askOpen(seq: Long) {
        val content = JSONObject().put("seq", seq).put("name", "Chrome").put("number", "777")
            .put("publicKey", PcCrypto.encode(publicKey))
        val sealed = PcCrypto.seal(PcCrypto.pairingKey(secret, PcCrypto.OPEN), PcCrypto.OPEN, id, content.toString())
        put(PcSync.pcFile(id), JSONObject().put("version", 1).put("open", sealed).toString())
    }

    @Test
    fun sendsTheVaultAndOnlyWhatChanged() = runBlocking {
        sync.run(dao, NOW)
        assertFalse(files.getValue(PcSync.phoneFile(id)).contains("segredo"))
        assertEquals("segredo", received().getJSONArray("entries").getJSONObject(0).getString("password"))
        assertEquals(NOW + 15 * DAY, received().getLong("expiresAt"))

        val before = version
        sync.run(dao, NOW + 1)
        assertEquals(before, version)
        dao.save(entry.copy(password = "outra", updatedAt = 2))
        sync.run(dao, NOW) // O relógio do celular voltou: ainda assim, o arquivo novo parece mais novo.
        assertEquals("outra", received().getJSONArray("entries").getJSONObject(0).getString("password"))
        assertEquals(NOW + 1, received().getLong("writtenAt"))
    }

    @Test
    fun locksAfterFifteenDaysAndOpensAgainWithNewKeys() = runBlocking {
        sync.run(dao, NOW)
        val oldKey = dao.pc(id)?.vaultKey
        sync.run(dao, NOW + 15 * DAY)
        assertTrue(files.isEmpty())
        assertNull(dao.pc(id)?.vaultKey)

        askOpen(seq = 5)
        val request = sync.run(dao, NOW + 16 * DAY).single() as PcRequest.Open
        assertEquals("777", request.number)
        dao.trustPc(request, NOW + 16 * DAY)
        // O mesmo pedido, ainda no Drive, não aparece de novo.
        assertTrue(sync.run(dao, NOW + 16 * DAY).isEmpty())
        assertEquals(1, received().getJSONArray("entries").length())
        assertTrue(dao.pc(id)?.vaultKey != oldKey)
    }

    @Test
    fun tellsThePcAboutARefusal() = runBlocking {
        sync.run(dao, NOW + 15 * DAY)
        askOpen(seq = 2)
        val request = sync.run(dao, NOW + 16 * DAY).single()
        dao.refusePc(request.pcId, request.seq)
        assertTrue(sync.run(dao, NOW + 16 * DAY).isEmpty())
        val file = JSONObject(files.getValue(PcSync.phoneFile(id)))
        assertFalse(file.has("vault"))
        val key = PcCrypto.pairingKey(secret, PcCrypto.REFUSED)
        assertEquals(2, JSONObject(PcCrypto.open(key, PcCrypto.REFUSED, id, file.getString("refused"))).getLong("seq"))
    }

    @Test
    fun changesWaitForTheAnswer() = runBlocking {
        val changed = JSONObject().put("seq", 2).put("entry", Snapshot.write(entry.copy(password = "nova")))
        askChanges(changed, JSONObject().put("seq", 3).put("delete", "x"))
        val requests = sync.run(dao, NOW)
        assertEquals("segredo", dao.list().single().password)

        val save = requests[0] as PcRequest.Save
        dao.answerPc(id, save.seq, accepted = true, save = save.entry)
        assertEquals("nova", dao.list().single().password)
        val delete = sync.run(dao, NOW).single() as PcRequest.Delete
        dao.answerPc(id, delete.seq, accepted = false, delete = dao.list().single())
        assertEquals(1, dao.list().size)

        assertTrue(sync.run(dao, NOW).isEmpty())
        val answers = received().getJSONArray("answers")
        assertEquals(listOf(true, false), (0..1).map { answers.getJSONObject(it).getBoolean("ok") })
        // Repor um pedido antigo no Drive não o repete.
        askChanges(changed)
        assertTrue(sync.run(dao, NOW).isEmpty())
    }

    @Test
    fun ignoresAForgedRequest() = runBlocking {
        put(PcSync.pcFile(id), """{"version":1,"open":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"}""")
        assertTrue(sync.run(dao, NOW).isEmpty())
        assertEquals(1, received().getJSONArray("entries").length())
    }

    @Test
    fun disconnects() = runBlocking {
        sync.run(dao, NOW)
        askOpen(seq = 2)
        dao.removePc(id)
        sync.run(dao, NOW)
        assertTrue(files.isEmpty())
        assertTrue(dao.pcList().isEmpty())
    }

    @Test
    fun forgetsAPcThatDisconnectedItself() = runBlocking {
        sync.run(dao, NOW)
        files.clear()
        sync.run(dao, NOW)
        assertTrue(files.isEmpty())
        assertTrue(dao.pcList().isEmpty())
    }

    @Test
    fun vaultSyncIgnoresPcFiles() = runBlocking {
        sync.run(dao, NOW)
        dao.saveSyncState(SyncState(deviceId = "a", enabled = true))
        val keys = KeyFile(byteArrayOf(1), null, null)
        val vaults = VaultSync(folder)
        assertNull(vaults.find())
        assertEquals(SyncResult.DONE, vaults.run(dao, SyncCrypto(masterKey), keys, "", {}))
        assertEquals(SyncCrypto(masterKey).vaultId, vaults.find()?.id)
        vaults.deleteAll()
        assertTrue(files.isEmpty())
    }

    private companion object {
        const val NAME = "pc-test.db"
        const val NOW = 1_800_000_000_000L
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
