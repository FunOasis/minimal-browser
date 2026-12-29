package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.core.BlocklistEntry
import com.example.core.BookmarkEntry
import com.example.core.CosmeticEntry
import com.example.core.DownloadEntry
import com.example.core.DownloadStatus
import com.example.core.HistoryEntry
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey val url: String,
    val title: String,
    val lastVisited: Long,
    val visitCount: Int,
    val faviconUrl: String? = null
) {
    fun toModel() = HistoryEntry(url, title, lastVisited, visitCount, faviconUrl)
}

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val url: String,
    val title: String,
    val createdAt: Long
) {
    fun toModel() = BookmarkEntry(url, title, createdAt)
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val url: String,
    val mime: String,
    val size: Long,
    val timestamp: Long,
    val status: String,
    val progress: Int? = null,
    val error: String? = null,
    val localPath: String? = null
) {
    fun toModel() = DownloadEntry(
        id = id,
        name = name,
        url = url,
        mime = mime,
        size = size,
        timestamp = timestamp,
        status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.FAILED),
        progress = progress,
        error = error,
        localPath = localPath
    )
}

@Entity(tableName = "blocklists")
data class BlocklistEntity(
    @PrimaryKey val url: String,
    val hostCount: Int,
    val byteSize: Long,
    val lastFetched: Long,
    val lastAttemptAt: Long,
    val ok: Boolean,
    val error: String?,
    val etag: String?,
    val lastModified: String?
) {
    fun toModel() = BlocklistEntry(url, hostCount, byteSize, lastFetched, lastAttemptAt, ok, error, etag, lastModified)
}

@Entity(tableName = "cosmetics")
data class CosmeticEntity(
    @PrimaryKey val url: String,
    val ruleCount: Int,
    val byteSize: Long,
    val lastFetched: Long,
    val lastAttemptAt: Long,
    val ok: Boolean,
    val error: String?,
    val etag: String?,
    val lastModified: String?
) {
    fun toModel() = CosmeticEntry(url, ruleCount, byteSize, lastFetched, lastAttemptAt, ok, error, etag, lastModified)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY lastVisited DESC LIMIT 1000")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): HistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM history WHERE lastVisited > 0 AND lastVisited < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long): Int

    @Query("DELETE FROM history")
    suspend fun clearAll()
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC LIMIT 500")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM bookmarks")
    suspend fun clearAll()
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY timestamp DESC LIMIT 200")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads WHERE status = 'COMPLETED'")
    suspend fun clearCompleted()

    @Query("DELETE FROM downloads")
    suspend fun clearAll()
}

@Dao
interface BlocklistDao {
    @Query("SELECT * FROM blocklists ORDER BY url ASC")
    fun observeAll(): Flow<List<BlocklistEntity>>

    @Query("SELECT * FROM blocklists ORDER BY url ASC")
    suspend fun getAll(): List<BlocklistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: BlocklistEntity)

    @Query("DELETE FROM blocklists WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM blocklists")
    suspend fun clearAll()
}

@Dao
interface CosmeticDao {
    @Query("SELECT * FROM cosmetics ORDER BY url ASC")
    fun observeAll(): Flow<List<CosmeticEntity>>

    @Query("SELECT * FROM cosmetics ORDER BY url ASC")
    suspend fun getAll(): List<CosmeticEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: CosmeticEntity)

    @Query("DELETE FROM cosmetics WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM cosmetics")
    suspend fun clearAll()
}

@Database(
    entities = [
        HistoryEntity::class,
        BookmarkEntity::class,
        DownloadEntity::class,
        BlocklistEntity::class,
        CosmeticEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun downloadDao(): DownloadDao
    abstract fun blocklistDao(): BlocklistDao
    abstract fun cosmeticDao(): CosmeticDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "minimal_browser.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { instance = it }
            }
        }
    }
}
