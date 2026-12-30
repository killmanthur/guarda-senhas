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
import androidx.room.Upsert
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
    suspend fun delete(id: String)
}

@Database(entities = [Entry::class, AppLink::class], version = 2, autoMigrations = [AutoMigration(from = 1, to = 2)])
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
