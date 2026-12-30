package br.app.guardasenhas.sync

import br.app.guardasenhas.vault.EntryDao
import br.app.guardasenhas.vault.KeyFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

enum class SyncResult {
    DONE,

    /** O arquivo deste aparelho sumiu: alguém apagou o cofre do Drive. Este aparelho não o manda de volta. */
    DELETED_ELSEWHERE,

    /** Já existe um cofre diferente neste Drive. */
    OTHER_VAULT,
}

/** Um cofre guardado no Drive, ainda trancado. */
class RemoteVault(val id: String, val keys: KeyFile, val files: List<SyncFile>)

/** Cada aparelho só escreve o próprio arquivo e lê os dos outros: dois celulares nunca gravam por cima um do outro. */
class VaultSync(private val drive: Folder) {
    /** [beforeMerge]: última chance de esperar antes de mexer no cofre. */
    suspend fun run(
        dao: EntryDao, crypto: SyncCrypto, keys: KeyFile, conflictSuffix: String, beforeMerge: suspend () -> Unit = {},
    ): SyncResult {
        val state = checkNotNull(dao.syncState())
        val files = detached { drive.list() }
        val name = crypto.fileName(state.deviceId)
        val own = files.filter { it.name == name }
        if (state.uploaded && own.isEmpty()) {
            dao.saveSyncState(state.copy(enabled = false, uploaded = false, deletedElsewhere = true))
            return SyncResult.DELETED_ELSEWHERE
        }
        if (!state.uploaded && files.any { !crypto.isOurs(it.name) }) {
            dao.saveSyncState(state.copy(enabled = false))
            return SyncResult.OTHER_VAULT
        }

        val others = files.filter { crypto.isOurs(it.name) && it.name != name }
        val remotes = detached { others.map { crypto.open(SyncFile.parse(drive.read(it))) } }
        beforeMerge()
        val merged = dao.merge(remotes, conflictSuffix)
        // Um arquivo próprio ilegível é só regravado: o que vale está aqui.
        val uploaded = detached { own.map { runCatching { crypto.open(SyncFile.parse(drive.read(it))) }.getOrNull() } }
        if (uploaded != listOf(merged)) detached {
            val content = crypto.seal(merged, keys).toJson()
            if (own.isEmpty()) drive.create(name, content) else drive.update(own.first(), content)
            own.drop(1).forEach(drive::delete)
        }
        dao.finishSync(merged.entries.values.toList(), System.currentTimeMillis())
        return SyncResult.DONE
    }

    /** O cofre mexido por último, se houver algum. */
    suspend fun find(): RemoteVault? = detached {
        val files = drive.list().sortedByDescending { it.modified }.map { SyncFile.parse(drive.read(it)) }
        files.firstOrNull()?.let { newest -> RemoteVault(newest.vaultId, newest.keys, files.filter { it.vaultId == newest.vaultId }) }
    }

    suspend fun deleteAll() = detached { drive.list().forEach(drive::delete) }

    /** Cancelar quem espera não espera a rede: trancar o cofre precisa ser imediato. */
    private suspend fun <T> detached(block: () -> T): T = CoroutineScope(Dispatchers.IO).async { block() }.await()
}
