package com.alananasss.kittytune.data.local

import android.content.Context
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.sqlite.execSQL
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.concurrent.Volatile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

/** The Android database at its current version. The first iOS app had version 29. */
@Database(
    entities = [
        LocalTrack::class, LocalPlaylist::class, PlaylistTrackCrossRef::class, HistoryItem::class, LocalArtist::class,
        ListeningStatsEvent::class, RecognitionHistoryItem::class, LibraryFolder::class, LibraryItemMeta::class,
        TrackTrimRow::class, BeatInfoEntity::class, BlockedContent::class, QueueHistoryEntity::class,
    ],
    version = 30,
    exportSchema = false,
)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
    abstract fun recognitionHistoryDao(): RecognitionHistoryDao
    abstract fun folderDao(): FolderDao
    abstract fun beatInfoDao(): BeatInfoDao
    abstract fun blockedContentDao(): BlockedContentDao
    abstract fun queueHistoryDao(): QueueHistoryDao

    companion object {
        private val from29To30 = object : androidx.room.migration.Migration(29, 30) {
            override fun migrate(connection: androidx.sqlite.SQLiteConnection) {
                connection.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN importRevision TEXT")
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_track_cross_ref_trackId ON playlist_track_cross_ref(trackId)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS index_play_history_timestamp ON play_history(timestamp)")
            }
        }

        @Volatile private var instance: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder<AppDatabase>(context.getDatabasePath("soundtune_db").path)
                .addMigrations(from29To30)
                .setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .build()
                .also { instance = it }
        }
    }
}

@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}
