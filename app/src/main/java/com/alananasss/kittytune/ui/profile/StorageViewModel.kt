package com.alananasss.kittytune.ui.profile

import com.alananasss.kittytune.data.local.ArtworkRefs
import android.app.Application
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.isUserLocalMedia
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.ExoCacheManager
import com.alananasss.kittytune.data.local.LocalPlaylist
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.local.PlayerPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import com.alananasss.kittytune.utils.PlayerArtworkCache
import java.io.File

class StorageViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val prefs = PlayerPreferences(context)
    private val dao = AppDatabase.getDatabase(context).downloadDao()

    // global stats
    var usedSpace by mutableLongStateOf(0L)
    var freeSpace by mutableLongStateOf(0L)
    var totalSpace by mutableLongStateOf(0L)

    // detailed breakdown
    var audioSize by mutableLongStateOf(0L)
    var imageSize by mutableLongStateOf(0L)
    var cacheSize by mutableLongStateOf(0L)
    var databaseSize by mutableLongStateOf(0L)
    var appCodeSize by mutableLongStateOf(0L)
    var totalAppSize by mutableLongStateOf(0L)

    // Port desktop StorageDownloadsPage: DB-driven counts + lists.
    // The old code scanned filesDir top-level for *.mp3 only, so a big playlist
    // stored in a sub-folder, in .m4a/.flac, or in exo_cache (HLS/DRM) counted as 0.
    var downloadedCount by mutableIntStateOf(0)
    var downloadedTracks by mutableStateOf<List<LocalTrack>>(emptyList())
    var downloadedPlaylists by mutableStateOf<List<LocalPlaylist>>(emptyList())
    var playlistDownloadedCounts by mutableStateOf<Map<Long, Int>>(emptyMap())
    var playlistSizes by mutableStateOf<Map<Long, Long>>(emptyMap())
    var trackSizes by mutableStateOf<Map<Long, Long>>(emptyMap())

    var currentPath by mutableStateOf(context.getString(R.string.storage_loading))
    var isExternal by mutableStateOf(false)

    private val refresh = MutableStateFlow(0L)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            // Derive playlist sizes from the same file measurements as the totals.
            var previousRefresh = -1L
            var previousRows = emptyMap<Long, LocalTrack>()
            val measured = combine(dao.getAllTracks().distinctUntilChanged(), refresh) { rows, version ->
                refreshDiskStats()
                updatePathText(prefs.getDownloadLocation())
                downloadedTracks = rows.filterNot { it.isUserLocalMedia }
                downloadedCount = downloadedTracks.size
                recalculateSizes(rows, if (previousRefresh == version) previousRows else emptyMap())
                previousRefresh = version
                previousRows = rows.associateBy { it.id }
                downloadedTracks.mapTo(hashSetOf()) { it.id } to trackSizes
            }
            combine(measured, dao.getDownloadedPlaylists(), dao.downloadedMemberships()) { sizes, playlists, refs ->
                val (eligible, bytes) = sizes
                val counts = playlists.associate { it.id to 0 }.toMutableMap()
                val totals = playlists.associate { it.id to 0L }.toMutableMap()
                for (ref in refs) {
                    if (ref.trackId !in eligible || ref.playlistId !in counts) continue
                    counts[ref.playlistId] = counts.getValue(ref.playlistId) + 1
                    totals[ref.playlistId] = totals.getValue(ref.playlistId) + (bytes[ref.trackId] ?: 0L)
                }
                downloadedPlaylists = playlists
                playlistDownloadedCounts = counts
                playlistSizes = totals
            }.collect {}
        }
        viewModelScope.launch(Dispatchers.IO) {
            DownloadManager.storageTrigger.collect { refreshDiskStats() }
        }
    }

    fun refreshStorageInfo() {
        refresh.value++
    }

    fun deleteTrack(trackId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            DownloadManager.deleteTrack(trackId)
            refreshStorageInfo()
        }
    }

    fun deleteTracks(trackIds: Set<Long>) {
        viewModelScope.launch(Dispatchers.IO) {
            trackIds.forEach { id ->
                DownloadManager.deleteTrack(id)
            }
            refreshStorageInfo()
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            DownloadManager.removePlaylistDownloads(playlistId)
            refreshStorageInfo()
        }
    }

    fun deletePlaylists(playlistIds: Set<Long>) {
        viewModelScope.launch(Dispatchers.IO) {
            playlistIds.forEach { id ->
                DownloadManager.removePlaylistDownloads(id)
            }
            refreshStorageInfo()
        }
    }

    fun getTracksTotalSize(trackIds: Set<Long>): Long {
        return trackIds.sumOf { trackSizes[it] ?: 0L }
    }

    fun getPlaylistsTotalSize(playlistIds: Set<Long>): Long {
        return playlistIds.sumOf { playlistSizes[it] ?: 0L }
    }

    private fun refreshDiskStats() {
        try {
            val uriStr = prefs.getDownloadLocation()
            val targetFile: File? = if (uriStr == null) context.filesDir else null
            val path = targetFile ?: Environment.getDataDirectory()
            val stat = StatFs(path.absolutePath)
            totalSpace = stat.blockCountLong * stat.blockSizeLong
            freeSpace = stat.availableBlocksLong * stat.blockSizeLong
            usedSpace = totalSpace - freeSpace
        } catch (_: Exception) { }
    }

    /**
     * Desktop counts from the DB (localAudioPath != '') and sizes the download
     * dir recursively. We do the same: per-track file lengths from the DB rows,
     * so sub-folders, .m4a/.flac and content:// (SAF) URIs all count.
     * exo_cache:// rows have no file — their bytes live in exo_offline_cache,
     * attributed to audio when at least one such track exists.
     */
    private suspend fun recalculateSizes(all: List<LocalTrack>, previous: Map<Long, LocalTrack>) {
        var aSize = 0L
        var iSize = 0L
        val sizes = mutableMapOf<Long, Long>()
        var hasExo = false
        all.forEach { track ->
            val old = previous[track.id]
            val cached = if (old?.localAudioPath == track.localAudioPath && old.downloadedAt == track.downloadedAt) {
                trackSizes[track.id]?.takeIf { it > 0 }
            } else null
            val s = cached ?: audioFileSize(track.localAudioPath)
            sizes[track.id] = s
            if (!track.isUserLocalMedia) aSize += s
            if (track.localAudioPath.startsWith("exo_cache://")) hasExo = true
        }
        val stored = dao.artworkRefs()
        iSize += stored.map { it.localArtworkPath }.distinct().sumOf(::imageFileSize)
        try {
            context.filesDir.listFiles()?.forEach { f ->
                if (f.isFile && f.name.startsWith("playlist_cover_")) iSize += f.length()
            }
        } catch (_: Exception) { }

        val exoDir = File(context.cacheDir, "exo_offline_cache")
        if (hasExo) {
            aSize += getFolderSize(exoDir) + getFolderSize(File(context.filesDir, "exo_offline_cache"))
        }
        var cSize = getFolderSize(context.cacheDir, if (hasExo) exoDir else null) +
            context.externalCacheDirs.filterNotNull().sumOf { getFolderSize(it) }
        val orphanPlayerArt = orphanLegacyPlayerArtwork(stored)
        cSize += orphanPlayerArt.sumOf { it.length() }

        val dbName = "soundtune_db"
        val dbFile = context.getDatabasePath(dbName)
        val dbWal = context.getDatabasePath("$dbName-wal")
        val dbShm = context.getDatabasePath("$dbName-shm")
        val dbSize = (if (dbFile.exists()) dbFile.length() else 0L) +
                (if (dbWal.exists()) dbWal.length() else 0L) +
                (if (dbShm.exists()) dbShm.length() else 0L)

        audioSize = aSize
        imageSize = iSize
        cacheSize = cSize
        databaseSize = dbSize
        trackSizes = sizes
        querySystemStorageStats()

        val calculated = appCodeSize + audioSize + imageSize + cacheSize + databaseSize
        if (totalAppSize < calculated) {
            totalAppSize = calculated
        }
    }

    private fun querySystemStorageStats() {
        try {
            val storageStatsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            val uuid = try {
                storageManager?.getUuidForPath(context.filesDir) ?: StorageManager.UUID_DEFAULT
            } catch (_: Exception) {
                StorageManager.UUID_DEFAULT
            }
            if (storageStatsManager != null) {
                val stats = storageStatsManager.queryStatsForPackage(uuid, context.packageName, Process.myUserHandle())
                appCodeSize = stats.appBytes
                totalAppSize = stats.appBytes + stats.dataBytes
            } else {
                val apkFile = File(context.packageCodePath)
                if (apkFile.exists()) {
                    appCodeSize = apkFile.length()
                }
                totalAppSize = appCodeSize + audioSize + imageSize + cacheSize + databaseSize
            }
        } catch (_: Exception) {
            val apkFile = File(context.packageCodePath)
            if (apkFile.exists()) {
                appCodeSize = apkFile.length()
            }
            totalAppSize = appCodeSize + audioSize + imageSize + cacheSize + databaseSize
        }
    }

    fun audioFileSize(path: String): Long {
        if (path.isEmpty()) return 0L
        if (path.startsWith("exo_cache://")) return 0L // counted via exo dir
        return try {
            if (path.startsWith("content://")) {
                DocumentFile.fromSingleUri(context, Uri.parse(path))?.length() ?: 0L
            } else {
                val f = File(path)
                if (f.exists() && f.isFile) f.length() else 0L
            }
        } catch (_: Exception) { 0L }
    }

    fun imageFileSize(path: String): Long {
        if (path.isEmpty()) return 0L
        return try {
            if (path.startsWith("content://")) {
                DocumentFile.fromSingleUri(context, Uri.parse(path))?.length() ?: 0L
            } else {
                val f = File(path)
                if (f.exists() && f.isFile) f.length() else 0L
            }
        } catch (_: Exception) { 0L }
    }

    fun trackSizeLabel(track: LocalTrack): String {
        val s = trackSizes[track.id] ?: 0L
        return if (s > 0L) formatSize(s)
        else if (track.localAudioPath.startsWith("exo_cache://")) context.getString(R.string.storage_size_cached)
        else "—"
    }

    private fun getFolderSize(dir: File, skip: File? = null): Long {
        var size = 0L
        try {
            dir.listFiles()?.forEach {
                if (it == skip) return@forEach
                size += if (it.isDirectory) getFolderSize(it) else it.length()
            }
        } catch (_: Exception) { }
        return size
    }

    fun cleanAudio() {
        viewModelScope.launch(Dispatchers.IO) {
            DownloadManager.removeAllContent(includeAudio = true, includeImages = false)
            refreshStorageInfo()
        }
    }

    fun cleanImages() {
        viewModelScope.launch(Dispatchers.IO) {
            DownloadManager.removeAllContent(includeAudio = false, includeImages = true)
            context.filesDir.listFiles()?.filter { it.isFile && it.name.startsWith("playlist_cover_") }
                ?.forEach { it.delete() }
            refreshStorageInfo()
        }
    }

    private fun orphanLegacyPlayerArtwork(tracks: List<ArtworkRefs>): List<File> {
        val referenced = tracks.flatMapTo(hashSetOf()) { listOf(it.localArtworkPath, it.artworkUrl) }
        return context.filesDir.listFiles().orEmpty().filter {
            if (!it.isFile || !PlayerArtworkCache.isLegacyArtwork(it.name) || it.absolutePath in referenced) {
                false
            } else {
                val id = it.name.removePrefix("art_").removeSuffix(".jpg").toLongOrNull()
                id != null && !DownloadManager.isTrackDownloading(id)
            }
        }
    }

    fun cleanCache() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ExoCacheManager.clearTransientCaches(context)
                val tracks = dao.artworkRefs()
                orphanLegacyPlayerArtwork(tracks).forEach { it.delete() }
                try {
                    coil.Coil.imageLoader(context).diskCache?.clear()
                    coil.Coil.imageLoader(context).memoryCache?.clear()
                } catch (_: Exception) {}
                try {
                    android.webkit.WebStorage.getInstance().deleteAllData()
                } catch (_: Exception) {}
                context.cacheDir.listFiles()?.filterNot { ExoCacheManager.isMediaCacheDirectory(it.name) }
                    ?.forEach { it.deleteRecursively() }
                context.externalCacheDirs.filterNotNull().forEach { dir ->
                    dir.listFiles()?.forEach { it.deleteRecursively() }
                }
                try {
                    File(context.applicationInfo.dataDir, "app_webview/Default/HTTP Cache").deleteRecursively()
                    File(context.applicationInfo.dataDir, "app_webview/Cache").deleteRecursively()
                } catch (_: Exception) {}
            } catch (e: Exception) {
                e.printStackTrace()
            }
            // refresh immediately after deletion logic is done
            refreshStorageInfo()
        }
    }

    private fun updatePathText(uriStr: String?) {
        currentPath = if (uriStr == null) {
            isExternal = false
            if (com.alananasss.kittytune.data.PublicMusicDownloads.available(context)) {
                com.alananasss.kittytune.data.PublicMusicDownloads.RELATIVE_DIRECTORY.trimEnd('/')
            } else context.getString(R.string.storage_internal_mem)
        } else {
            isExternal = true
            try {
                val uri = Uri.parse(uriStr)
                val path = uri.path ?: uri.toString()
                if (path.contains("primary:")) {
                    context.getString(R.string.storage_internal_mem_sub, path.substringAfter("primary:"))
                } else {
                    context.getString(R.string.storage_sd_card)
                }
            } catch (e: Exception) {
                context.getString(R.string.storage_custom_folder)
            }
        }
    }

    fun onFolderSelected(uri: Uri) {
        val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            // make sure we keep access after reboot
            context.contentResolver.takePersistableUriPermission(uri, takeFlags)
        } catch (e: Exception) { e.printStackTrace() }
        prefs.saveDownloadLocation(uri.toString())
        refreshStorageInfo()
    }

    fun resetToDefault() {
        // Existing downloads may still refer to documents in the previous tree.
        // Resetting the destination affects future downloads only.
        prefs.saveDownloadLocation(null)
        refreshStorageInfo()
    }

    fun formatSize(size: Long): String = Formatter.formatFileSize(context, size)
}
