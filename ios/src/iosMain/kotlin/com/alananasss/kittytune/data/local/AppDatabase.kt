package com.alananasss.kittytune.data.local

import android.content.Context
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.concurrent.Volatile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

/** The Android database at its current version; the older ones never existed on iOS, so no migrations yet. */
@Database(
    entities = [
        LocalTrack::class, LocalPlaylist::class, PlaylistTrackCrossRef::class, HistoryItem::class, LocalArtist::class,
        ListeningStatsEvent::class, RecognitionHistoryItem::class, LibraryFolder::class, LibraryItemMeta::class,
        TrackTrimRow::class, BeatInfoEntity::class, BlockedContent::class, QueueHistoryEntity::class,
    ],
    version = 29,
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
        @Volatile private var instance: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder<AppDatabase>(context.getDatabasePath("soundtune_db").path)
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
