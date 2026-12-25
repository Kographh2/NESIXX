package com.example.data.local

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
import com.example.domain.Track
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "downloaded_tracks")
data class DownloadedTrackEntity(
    @PrimaryKey val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val localPath: String,
    val durationMs: Long,
    val sourceProvider: String,
    val format: String,
    val sampleRateHz: Int,
    val fileSizeBytes: Long,
    val downloadedAtMs: Long
) {
    fun toTrack(): Track = Track(
        id = trackId,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        audioUrl = localPath,
        durationMs = durationMs,
        sourceProvider = "offline",
        format = format,
        sampleRateHz = sampleRateHz,
        isLocal = true
    )
}

@Entity(tableName = "cached_lyrics")
data class CachedLyricsEntity(
    @PrimaryKey val trackId: String,
    val title: String,
    val artist: String,
    val language: String,
    val synced: Boolean,
    val lrcOrPlainContent: String,
    val source: String,
    val updatedAtMs: Long
)

@Entity(tableName = "local_audio_imports")
data class LocalImportEntity(
    @PrimaryKey val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val uriString: String,
    val durationMs: Long,
    val format: String,
    val sampleRateHz: Int,
    val bitrateKbps: Int,
    val importedAtMs: Long
) {
    fun toTrack(): Track = Track(
        id = trackId,
        title = title,
        artist = artist,
        album = album,
        audioUrl = uriString,
        durationMs = durationMs,
        sourceProvider = "local",
        format = format,
        sampleRateHz = sampleRateHz,
        bitrateKbps = bitrateKbps,
        isLocal = true
    )
}

@Dao
interface NesixDao {
    @Query("SELECT * FROM downloaded_tracks ORDER BY downloadedAtMs DESC")
    fun observeDownloads(): Flow<List<DownloadedTrackEntity>>

    @Query("SELECT * FROM downloaded_tracks WHERE trackId = :trackId LIMIT 1")
    suspend fun getDownload(trackId: String): DownloadedTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(entity: DownloadedTrackEntity)

    @Query("DELETE FROM downloaded_tracks WHERE trackId = :trackId")
    suspend fun deleteDownload(trackId: String)

    @Query("SELECT * FROM cached_lyrics WHERE trackId = :trackId LIMIT 1")
    suspend fun getCachedLyrics(trackId: String): CachedLyricsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLyrics(entity: CachedLyricsEntity)

    @Query("SELECT * FROM local_audio_imports ORDER BY importedAtMs DESC")
    fun observeLocalImports(): Flow<List<LocalImportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalImport(entity: LocalImportEntity)

    @Query("DELETE FROM local_audio_imports WHERE trackId = :trackId")
    suspend fun deleteLocalImport(trackId: String)
}

@Database(
    entities = [DownloadedTrackEntity::class, CachedLyricsEntity::class, LocalImportEntity::class],
    version = 1,
    exportSchema = false
)
abstract class NesixDatabase : RoomDatabase() {
    abstract fun nesixDao(): NesixDao

    companion object {
        @Volatile
        private var INSTANCE: NesixDatabase? = null

        fun getInstance(context: Context): NesixDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NesixDatabase::class.java,
                    "nesix_local_cache.db"
                ).fallbackToDestructiveMigration(true).build().also { INSTANCE = it }
            }
        }
    }
}
