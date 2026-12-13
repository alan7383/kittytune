package com.alananasss.kittytune.data

import androidx.room.withTransaction
import android.content.Context
import android.net.Uri
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.*
import com.alananasss.kittytune.domain.Track
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Global backup model
data class FullBackupData(
    val version: Int = 2,
    val timestamp: Long = System.currentTimeMillis(),
    val localTracks: List<LocalTrack>,
    val localPlaylists: List<LocalPlaylist>,
    val playlistRefs: List<PlaylistTrackCrossRef>,
    val savedArtists: List<LocalArtist>,
    val history: List<HistoryItem>,
    val likedTracks: List<Track>,
    val achievements: Map<String, Any?>,
    val playerPrefs: Map<String, Any?>,
    val listeningStats: List<ListeningStatsEvent>? = emptyList(),
    val folders: List<LibraryFolder>? = null,
    val itemMetas: List<LibraryItemMeta>? = null,
    val trims: List<TrackTrimRow>? = null,
    val lyricsOffsets: Map<String, String>? = null,
    val likedPlaylistIds: Set<Long>? = null
)

object BackupManager {
    private val gson = com.alananasss.kittytune.utils.AppUtils.gson

    suspend fun createBackup(context: Context, uri: Uri) {
        withContext(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(context).downloadDao()
            // Every row, not only the downloaded ones: a playlist (and a saved radio in
            // particular) is made of catalogue tracks whose localAudioPath is empty. Backing
            // up only `getAllTracks()` therefore saved the playlist and its refs but not the
            // tracks they point at, and every liked-based radio came back empty after a
            // restore.
            val tracks = db.getAllStoredTracksList()
            val playlists = db.getAllPlaylists().first()
            val allRefs = mutableListOf<PlaylistTrackCrossRef>()
            playlists.forEach { playlist ->
                val tracksInPlaylist = db.getTracksForPlaylistSync(playlist.id)
                tracksInPlaylist.forEach { track ->
                    val ref = db.getRef(playlist.id, track.id)
                    if (ref != null) allRefs.add(ref)
                }
            }

            val artists = db.getAllSavedArtists().first()
            val history = db.getHistory().first()
            val stats = db.getEventsAfter(0L)
            val likes = LikeRepository.likedTracks.value
            val achievementPrefs = context.getSharedPreferences("achievements_prefs", Context.MODE_PRIVATE).all
            val playerPrefsMap = context.getSharedPreferences("player_state", Context.MODE_PRIVATE).all

            val backupData = FullBackupData(
                localTracks = tracks,
                localPlaylists = playlists,
                playlistRefs = allRefs,
                savedArtists = artists,
                history = history,
                likedTracks = likes,
                achievements = achievementPrefs,
                playerPrefs = playerPrefsMap,
                listeningStats = stats,
                folders = AppDatabase.getDatabase(context).folderDao().getAllFolders().first(),
                itemMetas = AppDatabase.getDatabase(context).folderDao().getAllItemMetas().first(),
                trims = db.getAllTrackTrims(),
                lyricsOffsets = context.getSharedPreferences("lyrics_offsets", Context.MODE_PRIVATE).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap(),
                likedPlaylistIds = LikeRepository.likedPlaylists.value
            )

            val jsonString = gson.toJson(backupData)
            context.contentResolver.openOutputStream(uri)?.use { output ->
                output.write(jsonString.toByteArray())
            }
        }
    }

    suspend fun restoreBackup(context: Context, uri: Uri) {
        withContext(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(context).downloadDao()
            val contentResolver = context.contentResolver

            val jsonString = contentResolver.openInputStream(uri)?.use { inputStream ->
                BufferedReader(InputStreamReader(inputStream)).readText()
            } ?: throw Exception(context.getString(R.string.error_backup_read))

            val data: FullBackupData = gson.fromJson(jsonString, FullBackupData::class.java)

            val database = AppDatabase.getDatabase(context)
            database.withTransaction {
            // Tracks
            data.localTracks.forEach { db.insertTrack(it) }

            // Playlists
            data.localPlaylists.forEach { db.insertPlaylist(it) }

            // Refs
            data.playlistRefs.forEach { db.insertPlaylistTrackRef(it) }

            // Artists
            data.savedArtists.forEach { db.insertArtist(it) }

            // History
            data.history.forEach { db.insertHistory(it) }

            val stats = data.listeningStats.orEmpty().map { it.copy(id = 0) }
            if (stats.isNotEmpty() && db.insertStatsEvents(stats).any { it >= 0 }) {
                ListeningStatsRepository.onStatsChanged()
            }

                val foldersDao = database.folderDao()
                val remapped = mutableMapOf<Long, Long>()
                val remaining = data.folders.orEmpty().toMutableList()
                while (remaining.isNotEmpty()) {
                    val ready = remaining.filter { it.parentFolderId == null || remapped.containsKey(it.parentFolderId) }
                    require(ready.isNotEmpty()) { "Invalid backup folder hierarchy" }
                    for (folder in ready) {
                        remapped[folder.id] = foldersDao.insertFolder(folder.copy(id = 0, parentFolderId = folder.parentFolderId?.let { remapped.getValue(it) }))
                        remaining.remove(folder)
                    }
                }
                data.itemMetas.orEmpty().forEach { meta ->
                    foldersDao.upsertItemMeta(meta.copy(folderId = meta.folderId?.let { remapped[it] }))
                }
                data.trims.orEmpty().forEach { db.putTrackTrim(it) }
            }

            LikeRepository.replaceAllLikes(data.likedTracks)

            data.lyricsOffsets?.let { offsets ->
                val editor = context.getSharedPreferences("lyrics_offsets", Context.MODE_PRIVATE).edit()
                offsets.forEach { (key, value) -> editor.putString(key, value) }
                check(editor.commit()) { "Cannot restore lyrics offsets" }
                LyricsOffsetRepository.invalidate()
            }
            TrackTrimRepository.invalidate()
            data.likedPlaylistIds?.let { LikeRepository.restorePlaylistLikes(it) }

            // 4. Restoration of Preferences
            restorePrefs(context, "achievements_prefs", data.achievements)
            restorePrefs(context, "player_state", data.playerPrefs)

            // 5. Re-initializing managers to take changes into account. The library
            // is notified too: without it the restored playlists kept showing the
            // empty state it had before the restore.
            withContext(Dispatchers.Main) {
                AchievementManager.init(context)
                DownloadManager.notifyLibraryUpdated()
            }
        }
    }

    private fun restorePrefs(context: Context, prefName: String, map: Map<String, Any?>) {
        val prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        editor.clear()

        map.forEach { (key, value) ->
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                is List<*> -> {
                    val set = value.mapNotNull { it?.toString() }.toSet()
                    editor.putStringSet(key, set)
                }
                is Number -> {
                    when {
                        key.startsWith("time_") || key == "last_position" -> {
                            editor.putLong(key, value.toLong())
                        }
                        key == "font_wdth" || key == "font_slnt" || key == "font_rond" || key == "font_grad" || key == "font_opsz" || key == "lyrics_font_size" -> {
                            editor.putFloat(key, value.toFloat())
                        }
                        else -> {
                            editor.putInt(key, value.toInt())
                        }
                    }
                }
            }
        }
        editor.commit()
    }

    fun getBackupFileName(): String {
        val date = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        return "SoundTune_Backup_$date.backup"
    }
}
