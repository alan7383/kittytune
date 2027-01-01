    package com.alananasss.kittytune.data.local

    import android.content.Context
    import androidx.room.Database
    import androidx.room.Room
    import androidx.room.RoomDatabase
    import androidx.room.migration.Migration
    import androidx.sqlite.db.SupportSQLiteDatabase

    @Database(
        entities = [
            LocalTrack::class,
            LocalPlaylist::class,
            PlaylistTrackCrossRef::class,
            HistoryItem::class,
            LocalArtist::class,
            ListeningStatsEvent::class,
            RecognitionHistoryItem::class,
            LibraryFolder::class,
            LibraryItemMeta::class,
            TrackTrimRow::class,
            BeatInfoEntity::class,
            BlockedContent::class,
            QueueHistoryEntity::class
        ],
        version = 30,
        exportSchema = false
    )
    abstract class AppDatabase : RoomDatabase() {
        abstract fun downloadDao(): DownloadDao
        abstract fun recognitionHistoryDao(): RecognitionHistoryDao
        abstract fun folderDao(): FolderDao
        abstract fun beatInfoDao(): BeatInfoDao
        abstract fun blockedContentDao(): BlockedContentDao
        abstract fun queueHistoryDao(): QueueHistoryDao

        companion object {
            val MIGRATION_16_17 = object : Migration(16, 17) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE downloaded_playlists ADD COLUMN isDownloaded INTEGER NOT NULL DEFAULT 0")
                }
            }

            /**
             * Carries the streaming source with every saved track. Playlists created before this
             * migration keep working: existing rows default to SoundCloud, and VK tracks are
             * recognised again as soon as they are re-added or re-resolved.
             */
            val MIGRATION_17_18 = object : Migration(17, 18) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN source TEXT NOT NULL DEFAULT 'soundcloud'")
                    db.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN permalinkUrl TEXT")
                    db.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN ownerId INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN secretToken TEXT")
                }
            }

            /**
             * Carries how far playback reached, and the identity of the sync event a row came from.
             *
             * Both are additive, so nothing in the existing history is touched: old rows get
             * `furthestPositionMs = 0`, which the aggregates read as "judge this one on how it ended"
             * rather than as "this track was never finished". The unique index is what makes applying a
             * synced listen twice impossible; SQLite counts NULLs as distinct, so the rows that predate
             * sync do not collide with one another (issue #33).
             */
            val MIGRATION_18_19 = object : Migration(18, 19) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE listening_stats ADD COLUMN furthestPositionMs INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE listening_stats ADD COLUMN syncEventId TEXT")
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_listening_stats_timestamp ON listening_stats(timestamp)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_listening_stats_trackId ON listening_stats(trackId)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_listening_stats_artistName ON listening_stats(artistName)")
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_listening_stats_syncEventId ON listening_stats(syncEventId)")
                }
            }

            /**
             * The table behind "trim this track" (issue #33).
             *
             * Additive and empty on creation: an install that never trims a track carries one unused table and
             * nothing else changes.
             */
            val MIGRATION_19_20 = object : Migration(19, 20) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS track_trim (" +
                            "trackId INTEGER NOT NULL, mode TEXT NOT NULL, segments TEXT NOT NULL, " +
                            "updatedAt INTEGER NOT NULL, PRIMARY KEY(trackId))"
                    )
                }
            }

            /**
             * Beat and tempo analysis cache for AutoMix DJ-blend transitions.
             */
            val MIGRATION_20_21 = object : Migration(20, 21) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS beat_info (" +
                            "songId TEXT NOT NULL, bpm REAL NOT NULL, firstBeatOffsetMs INTEGER NOT NULL, " +
                            "confidence REAL NOT NULL, analyzedAt INTEGER NOT NULL, mixInPointMs INTEGER, " +
                            "mixOutPointMs INTEGER, keyPitchClass INTEGER, keyIsMinor INTEGER, PRIMARY KEY(songId))"
                    )
                }
            }

            /**
             * Downbeat and phrase anchors for the beat grid. Existing rows keep their BPM but
             * are marked unanalyzed (analyzedAt = 0) so the downbeat pass re-runs for them —
             * a cached grid without a downbeat cannot be quantized against.
             */
            val MIGRATION_21_22 = object : Migration(21, 22) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE beat_info ADD COLUMN downbeatOffsetMs INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE beat_info ADD COLUMN phraseOffsetMs INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE beat_info ADD COLUMN downbeatConfidence REAL NOT NULL DEFAULT 0")
                    db.execSQL("UPDATE beat_info SET analyzedAt = 0")
                }
            }

            /**
             * Explicit analyzer version on each cached row. Existing rows default to 0, which is
             * below the current version, so they are re-analyzed on next use — clearing analyzedAt
             * alone did nothing, because the cache check never looked at it.
             */
            val MIGRATION_22_23 = object : Migration(22, 23) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE beat_info ADD COLUMN analysisVersion INTEGER NOT NULL DEFAULT 0")
                }
            }

            /**
             * Separate confidence for the phrase phase. Existing rows keep 0, which
             * [gridTrust] reads as "analysed before this existed" rather than "unsure".
             */
            val MIGRATION_23_24 = object : Migration(23, 24) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE beat_info ADD COLUMN phraseConfidence REAL NOT NULL DEFAULT 0")
                }
            }

            /**
             * Blocked tracks and artists for content filtering (issue #41).
             * Also stores AI-generated auto-blocks from ArtifactNet.
             */
            val MIGRATION_24_25 = object : Migration(24, 25) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS blocked_content (" +
                            "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                            "trackId INTEGER, " +
                            "trackTitle TEXT, " +
                            "trackArtworkUrl TEXT, " +
                            "artistId INTEGER, " +
                            "artistName TEXT, " +
                            "artistAvatarUrl TEXT, " +
                            "source TEXT NOT NULL DEFAULT 'soundcloud', " +
                            "reason TEXT NOT NULL DEFAULT 'MANUAL', " +
                            "blockedAt INTEGER NOT NULL DEFAULT 0)"
                    )
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_blocked_content_trackId ON blocked_content(trackId)")
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_blocked_content_artistId ON blocked_content(artistId)")
                }
            }

            /**
             * Automix key/energy blends (PR #77): track body energy — loudness and pace in one 0..1
             * number — for sizing transitions against a big energy gap.
             */
            val MIGRATION_25_26 = object : Migration(25, 26) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE beat_info ADD COLUMN energy REAL")
                }
            }

            /**
             * Preserves historical listening queues when new ones are started (issue #68).
             */
            val MIGRATION_26_27 = object : Migration(26, 27) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS queue_history (
                            id TEXT NOT NULL PRIMARY KEY,
                            title TEXT NOT NULL,
                            trackCount INTEGER NOT NULL,
                            tracksJson TEXT NOT NULL,
                            currentIndex INTEGER NOT NULL,
                            currentPositionMs INTEGER NOT NULL,
                            contextJson TEXT,
                            firstTrackArtworkUrl TEXT,
                            firstTrackTitle TEXT,
                            firstTrackArtist TEXT,
                            savedAt INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_queue_history_savedAt ON queue_history(savedAt)")
                }
            }

            /** The genre of each listen, for the listening recaps. Nullable: older rows simply have none. */
            val MIGRATION_27_28 = object : Migration(27, 28) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE listening_stats ADD COLUMN genre TEXT")
                }
            }

            /** Optional custom cover image path for library folders. */
            val MIGRATION_28_29 = object : Migration(28, 29) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE library_folders ADD COLUMN localCoverPath TEXT")
                }
            }

            val MIGRATION_29_30 = object : Migration(29, 30) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN importRevision TEXT")
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_track_cross_ref_trackId ON playlist_track_cross_ref(trackId)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_play_history_timestamp ON play_history(timestamp)")
                }
            }

            @Volatile private var INSTANCE: AppDatabase? = null
            fun getDatabase(context: Context): AppDatabase {
                return INSTANCE ?: synchronized(this) {
                    val instance = Room.databaseBuilder(
                        context.applicationContext,
                        AppDatabase::class.java,
                        "soundtune_db"
                    )
                        .addMigrations(MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25, MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30)
                        .fallbackToDestructiveMigration()
                        .build()
                    INSTANCE = instance
                    instance
                }
            }
        }
    }

