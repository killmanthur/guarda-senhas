package br.app.guardasenhas.pc

import android.util.Log
import br.app.guardasenhas.sync.DriveFile
import br.app.guardasenhas.sync.Folder
import br.app.guardasenhas.sync.Snapshot
import br.app.guardasenhas.vault.Entry
import br.app.guardasenhas.vault.EntryDao
import br.app.guardasenhas.vault.Pc
import java.security.GeneralSecurityException
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Algo que um PC pediu e só a pessoa pode aprovar, no celular. */
sealed interface PcRequest {
    val pcId: String

    /** Cresce a cada pedido do PC. Um que já foi respondido não vale de novo, mesmo que o arquivo volte ao Drive. */
    val seq: Long

    /** Abrir o cofre. [secret] vem só no primeiro pedido, pelo QR code. */
    class Open(
        override val pcId: String, override val seq: Long,
        val name: String, val publicKey: ByteArray, val number: String, val secret: ByteArray? = null,
    ) : PcRequest

    class Save(override val pcId: String, override val seq: Long, val pcName: String, val entry: Entry) : PcRequest
    class Delete(override val pcId: String, override val seq: Long, val pcName: String, val entryId: String) : PcRequest
}

const val PC_TRUST_DAYS = 15
private const val PC_TRUST_MILLIS = PC_TRUST_DAYS * 24 * 60 * 60 * 1000L

/** Aprova o PC, com chaves novas. Ele recebe o cofre na próxima passada do [PcSync]. */
suspend fun EntryDao.trustPc(request: PcRequest.Open, now: Long) {
    val known = pc(request.pcId)
    val secret = request.secret ?: PcCrypto.decode(checkNotNull(known).secret)
    val session = PcCrypto.newSession(secret, request.publicKey)
    savePc(
        Pc(
            id = request.pcId, name = request.name, secret = PcCrypto.encode(secret),
            publicKey = PcCrypto.encode(session.publicKey), vaultKey = PcCrypto.encode(session.vaultKey),
            changesKey = PcCrypto.encode(session.changesKey), expiresAt = now + PC_TRUST_MILLIS, lastSeq = request.seq,
            uploaded = known?.uploaded == true, writtenAt = known?.writtenAt ?: 0,
        ),
    )
}

/**
 * Troca arquivos com a extensão do Chrome pela pasta escondida do Drive. O celular escreve um arquivo por PC, com o
 * cofre, e o PC escreve outro, com os pedidos.
 */
class PcSync(private val drive: Folder, private val cache: Cache) {
    /** O último arquivo lido de cada PC, para não baixar de novo o que não mudou. */
    class Cache {
        internal val files = mutableMapOf<String, Pair<String, String>>()
        fun clear() = files.clear()
    }

    /** Devolve o que espera resposta, do mais antigo para o mais novo. */
    suspend fun run(dao: EntryDao, now: Long = System.currentTimeMillis()): List<PcRequest> {
        val pcs = dao.pcList()
        if (pcs.isEmpty()) return emptyList()
        val files = detached { drive.list() }
        val requests = mutableListOf<PcRequest>()
        for (pc in pcs) {
            val ours = files.filter { it.name == phoneFile(pc.id) }
            val theirs = files.find { it.name == pcFile(pc.id) }
            // O arquivo sumiu: a pessoa desconectou pelo PC ou apagou tudo do Drive.
            if (pc.removed || pc.uploaded && ours.isEmpty()) {
                detached { (ours + listOfNotNull(theirs)).forEach(drive::delete) }
                dao.forgetPc(pc.id)
                continue
            }
            if (pc.vaultKey != null && now >= pc.expiresAt) {
                dao.expirePc(pc.id, pc.expiresAt)
                detached { ours.forEach(drive::delete) }
                continue
            }
            if (theirs != null) requests += read(pc, theirs)
            write(dao, pc, ours, now)
        }
        return requests
    }

    private suspend fun read(pc: Pc, file: DriveFile): List<PcRequest> = try {
        val cached = cache.files[file.id]?.takeIf { it.first == file.modified }?.second
        val text = cached ?: detached { drive.read(file) }.also { cache.files[file.id] = file.modified to it }
        requestsIn(text, pc)
    } catch (e: Exception) {
        // Um arquivo estragado não pode parar os outros. Só o tipo do erro vai para o log.
        if (e !is GeneralSecurityException && e !is JSONException && e !is IllegalArgumentException) throw e
        Log.w("GuardaSenhas", "Pedido de PC ilegível: ${e.javaClass.name}")
        emptyList()
    }

    private suspend fun write(dao: EntryDao, pc: Pc, ours: List<DriveFile>, now: Long) {
        val content = if (pc.vaultKey != null) vaultFor(pc, dao.list()) else refusalFor(pc) ?: return
        val hash = MessageDigest.getInstance("SHA-256").digest((pc.publicKey + content).toByteArray())
            .joinToString("") { "%02x".format(it) }
        if (hash == pc.uploadedHash) return
        // Sempre depois do anterior: a extensão recusa um arquivo mais velho do que o que já viu.
        val writtenAt = maxOf(now, pc.writtenAt + 1)
        val text = seal(pc, content.put("writtenAt", writtenAt).toString())
        detached {
            if (ours.isEmpty()) drive.create(phoneFile(pc.id), text) else drive.update(ours.first(), text)
            ours.drop(1).forEach(drive::delete)
        }
        dao.pcUploaded(pc.id, hash, writtenAt)
    }

    /** Cancelar quem espera não espera a rede: trancar o cofre precisa ser imediato. */
    private suspend fun <T> detached(block: () -> T): T = CoroutineScope(Dispatchers.IO).async { block() }.await()

    companion object {
        private const val VERSION = 1

        fun phoneFile(pcId: String) = "pc-$pcId-phone.json"
        fun pcFile(pcId: String) = "pc-$pcId-pc.json"

        private fun vaultFor(pc: Pc, entries: List<Entry>) = JSONObject()
            .put("entries", JSONArray(entries.sortedBy { it.id }.map(Snapshot::write)))
            .put("expiresAt", pc.expiresAt).put("answers", JSONArray(pc.answers))

        private fun refusalFor(pc: Pc) = if (pc.refusedSeq == 0L) null else JSONObject().put("seq", pc.refusedSeq)

        private fun seal(pc: Pc, content: String): String {
            val file = JSONObject().put("version", VERSION)
            if (pc.vaultKey != null) {
                file.put("publicKey", pc.publicKey)
                    .put("vault", PcCrypto.seal(PcCrypto.decode(pc.vaultKey), PcCrypto.VAULT, pc.id, content))
            } else {
                val key = PcCrypto.pairingKey(PcCrypto.decode(pc.secret), PcCrypto.REFUSED)
                file.put("refused", PcCrypto.seal(key, PcCrypto.REFUSED, pc.id, content))
            }
            return file.toString()
        }

        /** Só os pedidos que ainda não foram respondidos. Lança exceção se o arquivo foi alterado. */
        fun requestsIn(text: String, pc: Pc): List<PcRequest> {
            val file = JSONObject(text)
            require(file.getInt("version") == VERSION) { "Versão desconhecida" }
            return buildList {
                if (file.has("open")) {
                    val key = PcCrypto.pairingKey(PcCrypto.decode(pc.secret), PcCrypto.OPEN)
                    val open = JSONObject(PcCrypto.open(key, PcCrypto.OPEN, pc.id, file.getString("open")))
                    add(
                        PcRequest.Open(
                            pc.id, open.getLong("seq"), pcName(open.getString("name")),
                            PcCrypto.decode(open.getString("publicKey")), open.getString("number"),
                        ),
                    )
                }
                if (file.has("changes") && pc.changesKey != null) {
                    val opened = PcCrypto.open(PcCrypto.decode(pc.changesKey), PcCrypto.CHANGES, pc.id, file.getString("changes"))
                    val changes = JSONArray(opened)
                    for (i in 0 until changes.length()) changes.getJSONObject(i).run {
                        val seq = getLong("seq")
                        add(
                            if (has("entry")) PcRequest.Save(pc.id, seq, pc.name, Snapshot.read(getJSONObject("entry")))
                            else PcRequest.Delete(pc.id, seq, pc.name, getString("delete")),
                        )
                    }
                }
            }.filter { it.seq > pc.lastSeq }.sortedBy { it.seq }
        }
    }
}
