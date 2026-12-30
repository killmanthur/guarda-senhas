package br.app.guardasenhas.sync

import br.app.guardasenhas.vault.Entry
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** O conteúdo do cofre em um aparelho. */
data class Snapshot(
    val entries: Map<String, Entry>,
    /** Senhas apagadas e quando, para outro aparelho não as trazer de volta. */
    val deleted: Map<String, Long>,
) {
    override fun toString() = "Snapshot(${entries.size})"

    fun toJson(): String = JSONObject()
        .put("entries", JSONArray(entries.values.map(::write)))
        .put("deleted", JSONObject(deleted))
        .toString()

    /**
     * Junta o que os outros aparelhos têm. Vence a versão mais nova de cada senha. [base] é a versão de cada uma na
     * última sincronização: se a mesma senha mudou aqui e lá desde então, a perdedora vira uma cópia, com
     * [conflictSuffix] no nome, em vez de sumir.
     */
    fun merge(remotes: List<Snapshot>, base: Map<String, Long>, conflictSuffix: String): Snapshot {
        val entries = entries.toMutableMap()
        val deleted = deleted.toMutableMap()

        fun receive(remote: Entry) {
            if ((deleted[remote.id] ?: -1) >= remote.updatedAt) return
            deleted.remove(remote.id)
            val current = entries[remote.id]
            entries[remote.id] = if (current == null) remote else maxOf(current, remote, NEWEST)
        }

        for (remote in remotes) {
            for (theirs in remote.entries.values) {
                val ours = this.entries[theirs.id]
                val synced = base[theirs.id]
                if (ours != null && synced != null && ours.password != theirs.password &&
                    ours.updatedAt > synced && theirs.updatedAt > synced
                ) {
                    val loser = minOf(ours, theirs, NEWEST)
                    // O mesmo id em qualquer aparelho que note o conflito, para não nascerem duas cópias.
                    val id = UUID.nameUUIDFromBytes("${loser.id}/${loser.updatedAt}".toByteArray()).toString()
                    receive(loser.copy(id = id, title = loser.title + conflictSuffix))
                }
                receive(theirs)
            }
            for ((id, time) in remote.deleted) {
                val current = entries[id]
                if (current != null && current.updatedAt > time) continue
                entries.remove(id)
                deleted[id] = maxOf(time, deleted[id] ?: 0)
            }
        }
        return Snapshot(entries, deleted)
    }

    companion object {
        /** Com o mesmo horário, desempata pelo conteúdo: todos os aparelhos precisam escolher a mesma versão. */
        private val NEWEST = compareBy<Entry> { it.updatedAt }
            .thenBy { it.password }.thenBy { it.username }.thenBy { it.title }.thenBy { it.site }.thenBy { it.notes }

        fun parse(json: String): Snapshot {
            val root = JSONObject(json)
            val entries = root.getJSONArray("entries")
            val deleted = root.getJSONObject("deleted")
            return Snapshot(
                (0 until entries.length()).map { read(entries.getJSONObject(it)) }.associateBy { it.id },
                deleted.keys().asSequence().associateWith { deleted.getLong(it) },
            )
        }

        private fun write(entry: Entry) = JSONObject()
            .put("id", entry.id).put("title", entry.title).put("site", entry.site)
            .put("username", entry.username).put("password", entry.password).put("notes", entry.notes)
            .put("createdAt", entry.createdAt).put("updatedAt", entry.updatedAt)

        private fun read(json: JSONObject) = Entry(
            id = json.getString("id"), title = json.getString("title"), site = json.getString("site"),
            username = json.getString("username"), password = json.getString("password"), notes = json.getString("notes"),
            createdAt = json.getLong("createdAt"), updatedAt = json.getLong("updatedAt"),
        )
    }
}
