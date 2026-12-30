package br.app.guardasenhas.sync

import br.app.guardasenhas.crypto.PasswordCopy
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

/**
 * Cada aparelho escreve o próprio arquivo e lê os dos outros: dois celulares nunca gravam por cima um do outro. A
 * exceção é a troca da senha mestra, que tira a cópia antiga da chave de todos os arquivos. Se isso cruzar com uma
 * gravação do dono do arquivo, ele percebe a diferença na próxima vez e grava de novo.
 */
class VaultSync(private val drive: Folder) {
    /**
     * [beforeMerge]: última chance de esperar antes de mexer no cofre. [onNewPassword]: a senha mestra foi trocada em
     * outro aparelho e precisa valer neste.
     */
    suspend fun run(
        dao: EntryDao, crypto: SyncCrypto, keys: KeyFile, conflictSuffix: String,
        onNewPassword: suspend (PasswordCopy) -> Unit, beforeMerge: suspend () -> Unit = {},
    ): SyncResult {
        val state = checkNotNull(dao.syncState())
        val files = detached { drive.list() }
        val name = crypto.fileName(state.deviceId)
        val own = files.filter { it.name == name }
        if (state.uploaded && own.isEmpty()) {
            dao.saveSyncState(state.copy(enabled = false, uploaded = false, deletedElsewhere = true))
            return SyncResult.DELETED_ELSEWHERE
        }
        if (!state.uploaded && files.any { SyncCrypto.isVault(it.name) && !crypto.isOurs(it.name) }) {
            dao.saveSyncState(state.copy(enabled = false))
            return SyncResult.OTHER_VAULT
        }

        val others = files.filter { crypto.isOurs(it.name) && it.name != name }
        val sealed = detached { others.map { SyncFile.parse(drive.read(it)) } }
        val remotes = detached { sealed.map(crypto::open) }
        beforeMerge()
        val merged = dao.merge(remotes, conflictSuffix)
        val newest = sealed.mapNotNull { it.keys.password }.maxByOrNull { it.changedAt }
        val current = if (newest != null && newest.changedAt > changedAt(keys)) {
            onNewPassword(newest)
            keys.withPassword(newest)
        } else {
            keys
        }

        val file = detached { crypto.seal(merged, current) }
        // Um arquivo próprio ilegível é só regravado: o que vale está aqui.
        val isCurrent = own.size == 1 && detached {
            runCatching {
                val uploaded = SyncFile.parse(drive.read(own.single()))
                uploaded.keysJson == file.keysJson && crypto.open(uploaded) == merged
            }.getOrDefault(false)
        }
        if (!isCurrent) detached {
            val content = file.toJson()
            if (own.isEmpty()) drive.create(name, content) else drive.update(own.first(), content)
            own.drop(1).forEach(drive::delete)
        }
        // Inclui arquivos de celulares que não existem mais: neles, a senha antiga abriria o cofre para sempre.
        detached {
            others.forEachIndexed { i, other ->
                if (changedAt(sealed[i].keys) < changedAt(current)) drive.update(other, crypto.seal(remotes[i], current).toJson())
            }
        }
        dao.finishSync(merged.entries.values.toList(), System.currentTimeMillis())
        return SyncResult.DONE
    }

    private fun changedAt(keys: KeyFile) = keys.password?.changedAt ?: -1

    /** O cofre mexido por último, se houver algum. */
    suspend fun find(): RemoteVault? = detached {
        val files = drive.list().filter { SyncCrypto.isVault(it.name) }.sortedByDescending { it.modified }.map { SyncFile.parse(drive.read(it)) }
        files.firstOrNull()?.let { newest -> RemoteVault(newest.vaultId, newest.keys, files.filter { it.vaultId == newest.vaultId }) }
    }

    /** Também as cópias dos PCs. */
    suspend fun deleteAll() = detached { drive.list().forEach(drive::delete) }

    /** Cancelar quem espera não espera a rede: trancar o cofre precisa ser imediato. */
    private suspend fun <T> detached(block: () -> T): T = CoroutineScope(Dispatchers.IO).async { block() }.await()
}
