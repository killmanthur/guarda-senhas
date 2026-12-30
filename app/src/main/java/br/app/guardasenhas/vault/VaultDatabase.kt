package br.app.guardasenhas.vault

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import br.app.guardasenhas.sync.Snapshot
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.util.UUID

@Entity(tableName = "entries")
data class Entry(
    // UUID, e não número em sequência, para dois aparelhos poderem criar senhas sem colidir no sync.
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val site: String,
    val username: String,
    val password: String,
    val notes: String,
    val createdAt: Long,
    val updatedAt: Long,
) {
    /** O toString padrão poria a senha em qualquer log. */
    override fun toString() = "Entry($id)"
}

/** App em que a pessoa escolheu usar uma senha, para oferecê-la direto da próxima vez. */
@Entity(
    tableName = "app_links",
    primaryKeys = ["entryId", "packageName", "certificate"],
    foreignKeys = [ForeignKey(Entry::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE)],
)
data class AppLink(val entryId: String, val packageName: String, val certificate: String)

/** Senha apagada: fica só o id, para a sincronização não a trazer de volta. */
@Entity(tableName = "deletions")
data class Deletion(@PrimaryKey val id: String, val deletedAt: Long)

/** A versão de cada senha na última sincronização. Quem mudou depois disso mudou neste aparelho. */
@Entity(tableName = "sync_base")
data class SyncBase(@PrimaryKey val id: String, val updatedAt: Long)

/** Sem linha, a sincronização nunca foi ativada. */
@Entity(tableName = "sync_state")
data class SyncState(
    @PrimaryKey val id: Int = 1,
    val deviceId: String,
    val enabled: Boolean,
    /** O arquivo deste aparelho já está no Drive. */
    val uploaded: Boolean = false,
    val lastSyncAt: Long = 0,
    /** Outro aparelho apagou o cofre do Drive e este ainda não foi avisado. */
    val deletedElsewhere: Boolean = false,
)

/**
 * Quantas vezes uma senha apareceu em vazamentos. Guardada pelo código da senha, e não pelo id: senhas iguais dividem a
 * resposta, e trocar a senha já a deixa sem valer.
 */
@Entity(tableName = "leaks")
data class Leak(@PrimaryKey val hash: String, val count: Int, val checkedAt: Long) {
    override fun toString() = "Leak"
}

/**
 * A pessoa não quer avisos sobre esta senha, como a de um app em teste. Vale só para a senha de agora: se ela mudar, os
 * avisos voltam.
 */
@Entity(
    tableName = "ignored_alerts",
    foreignKeys = [ForeignKey(Entry::class, ["id"], ["entryId"], onDelete = ForeignKey.CASCADE)],
)
data class IgnoredAlert(@PrimaryKey val entryId: String, val hash: String) {
    override fun toString() = "IgnoredAlert($entryId)"
}

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries ORDER BY title COLLATE NOCASE, username COLLATE NOCASE")
    fun all(): Flow<List<Entry>>

    @Upsert
    suspend fun save(entry: Entry)

    @Insert
    suspend fun addAll(entries: List<Entry>)

    @Query("SELECT * FROM app_links")
    suspend fun links(): List<AppLink>

    @Upsert
    suspend fun saveLinks(links: List<AppLink>)

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun remove(id: String)

    @Transaction
    suspend fun delete(entry: Entry, now: Long = System.currentTimeMillis()) {
        remove(entry.id)
        // Nunca antes da última edição, mesmo com o relógio atrasado: senão ela voltaria.
        saveDeletions(listOf(Deletion(entry.id, maxOf(now, entry.updatedAt))))
    }

    // --- Senhas vazadas ---

    @Query("SELECT * FROM leaks")
    fun leaks(): Flow<List<Leak>>

    @Upsert
    suspend fun saveLeak(leak: Leak)

    /** Quando nada mais espera checagem, as que têm mais de uma semana são de senhas que não existem mais. */
    @Query("DELETE FROM leaks WHERE checkedAt < :before")
    suspend fun forgetOldLeaks(before: Long = System.currentTimeMillis() - 8 * 24 * 60 * 60 * 1000L)

    @Query("SELECT * FROM ignored_alerts")
    fun ignoredAlerts(): Flow<List<IgnoredAlert>>

    @Upsert
    suspend fun ignoreAlerts(alerts: List<IgnoredAlert>)

    @Query("DELETE FROM ignored_alerts WHERE entryId IN (:entryIds)")
    suspend fun restoreAlerts(entryIds: Collection<String>)

    // --- Sincronização ---

    @Query("SELECT * FROM entries")
    suspend fun list(): List<Entry>

    @Upsert
    suspend fun saveAll(entries: List<Entry>)

    @Query("SELECT * FROM deletions")
    suspend fun deletions(): List<Deletion>

    @Upsert
    suspend fun saveDeletions(deletions: List<Deletion>)

    @Query("DELETE FROM deletions WHERE id = :id")
    suspend fun forgetDeletion(id: String)

    @Query("SELECT * FROM sync_base")
    suspend fun syncBase(): List<SyncBase>

    @Insert
    suspend fun addSyncBase(base: List<SyncBase>)

    @Query("DELETE FROM sync_base")
    suspend fun clearSyncBase()

    @Query("SELECT * FROM sync_state")
    suspend fun syncState(): SyncState?

    @Query("SELECT * FROM sync_state")
    fun syncStates(): Flow<SyncState?>

    @Upsert
    suspend fun saveSyncState(state: SyncState)

    /** Lê, junta e grava de uma vez: uma edição feita durante o download não se perde. */
    @Transaction
    suspend fun merge(remotes: List<Snapshot>, conflictSuffix: String): Snapshot {
        val local = Snapshot(list().associateBy { it.id }, deletions().associate { it.id to it.deletedAt })
        val merged = local.merge(remotes, syncBase().associate { it.id to it.updatedAt }, conflictSuffix)
        (local.entries.keys - merged.entries.keys).forEach { remove(it) }
        saveAll(merged.entries.values.filter { it != local.entries[it.id] })
        (local.deleted.keys - merged.deleted.keys).forEach { forgetDeletion(it) }
        saveDeletions(merged.deleted.filter { it.value != local.deleted[it.key] }.map { Deletion(it.key, it.value) })
        return merged
    }

    @Transaction
    suspend fun finishSync(uploaded: List<Entry>, now: Long) {
        clearSyncBase()
        addSyncBase(uploaded.map { SyncBase(it.id, it.updatedAt) })
        saveSyncState(checkNotNull(syncState()).copy(uploaded = true, lastSyncAt = now))
    }
}

@Database(
    entities = [Entry::class, AppLink::class, Deletion::class, SyncBase::class, SyncState::class, Leak::class, IgnoredAlert::class],
    version = 5,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
    ],
)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun entries(): EntryDao

    companion object {
        const val FILE = "vault.db"

        /** Abre de verdade antes de devolver: com a chave errada, lança exceção aqui e não na primeira consulta. */
        fun open(context: Context, databaseKey: ByteArray, name: String = FILE): VaultDatabase {
            System.loadLibrary("sqlcipher")
            val database = Room.databaseBuilder(context, VaultDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(databaseKey))
                .build()
            try {
                database.openHelper.writableDatabase
            } catch (e: Exception) {
                database.close()
                throw e
            }
            return database
        }
    }
}
