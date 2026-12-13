package com.example.minimaltv.data.local

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.minimaltv.data.model.Channel
import com.example.minimaltv.data.model.Playlist
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY displayOrder ASC")
    fun getAllPlaylists(): Flow<List<Playlist>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylist(id: String): Playlist?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: Playlist)

    @Update
    suspend fun updatePlaylists(playlists: List<Playlist>)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistById(id: String)
    
    @Query("SELECT MAX(displayOrder) FROM playlists")
    suspend fun getMaxOrder(): Int?
}

data class PlaylistFormat(val playlistId: String, val sourceFormat: String)

@Dao
interface ChannelDao {
    @Query("SELECT DISTINCT playlistId, sourceFormat FROM channels WHERE sourceFormat != ''")
    fun getPlaylistFormats(): Flow<List<PlaylistFormat>>

    @Query("SELECT * FROM channels WHERE playlistId = :playlistId")
    fun getChannelsByPlaylist(playlistId: String): Flow<List<Channel>>

    @Query("SELECT * FROM channels WHERE id = :channelId")
    suspend fun getChannel(channelId: String): Channel?

    @Query("SELECT * FROM channels WHERE playlistId = :playlistId")
    suspend fun getPlaylistSnapshot(playlistId: String): List<Channel>

    @Query("SELECT * FROM channels WHERE sourceFormat IN ('', 'm3u') AND streamUrl != ''")
    suspend fun getM3uChannels(): List<Channel>

    @Query("SELECT * FROM channels WHERE sourceFormat = 'metadata'")
    suspend fun getMetadataChannels(): List<Channel>

    @Query("SELECT * FROM channels WHERE isFavorite = 1")
    fun getFavoriteChannels(): Flow<List<Channel>>

    @Query("SELECT * FROM channels WHERE lastWatched > 0 ORDER BY lastWatched DESC LIMIT 5")
    fun getRecentChannels(): Flow<List<Channel>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<Channel>)

    @Update
    suspend fun updateChannel(channel: Channel)
    
    @Query("UPDATE channels SET isFavorite = NOT isFavorite WHERE id = :id")
    suspend fun toggleFavorite(id: String)

    @Query("UPDATE channels SET lastWatched = :time WHERE id = :id")
    suspend fun setLastWatched(id: String, time: Long)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId")
    suspend fun deleteChannelsByPlaylist(playlistId: String)
}

@Database(entities = [Playlist::class, Channel::class], version = 6, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun channelDao(): ChannelDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val migration4To5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (column in listOf("streamType", "tvgId", "tvgName", "number", "country",
                    "description", "sourceFormat", "aliasesJson", "alternativesJson")) {
                    db.execSQL("ALTER TABLE channels ADD COLUMN $column TEXT NOT NULL DEFAULT ''")
                }
                db.execSQL("ALTER TABLE channels ADD COLUMN live INTEGER")
                db.execSQL("ALTER TABLE channels ADD COLUMN featured INTEGER")
            }
        }

        private val migration5To6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE channels ADD COLUMN httpReferer TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE channels ADD COLUMN httpUserAgent TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "minimal_tv_database"
                )
                .addMigrations(migration4To5, migration5To6)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
