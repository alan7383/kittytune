package com.alananasss.kittytune.data

import android.content.Context
import android.content.ContentResolver
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document as DocumentColumns
import androidx.documentfile.provider.DocumentFile
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalTrack
import com.alananasss.kittytune.data.local.PlayerPreferences
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

object LocalMediaRepository {

    // observable states for the ui
    private val _isScanning = MutableStateFlow(false)
    val isScanning = _isScanning.asStateFlow()

    private data class ScanFile(val uri: Uri, val name: String?, val revision: String?)

    private val childProjection = arrayOf(
        DocumentColumns.COLUMN_DOCUMENT_ID,
        DocumentColumns.COLUMN_DISPLAY_NAME,
        DocumentColumns.COLUMN_MIME_TYPE,
        DocumentColumns.COLUMN_SIZE,
        DocumentColumns.COLUMN_LAST_MODIFIED,
    )

    private val _scanProgress = MutableStateFlow("")
    val scanProgress = _scanProgress.asStateFlow()

    suspend fun scanLocalMedia(context: Context) {
        if (!_isScanning.compareAndSet(false, true)) return
        _scanProgress.value = context.getString(R.string.pref_local_scan_status_prep)

        try {
            withContext(Dispatchers.IO) {
                val prefs = PlayerPreferences(context)
                val uriSet = prefs.getLocalMediaUris()

                // check if the user actually selected some folders
                if (uriSet.isEmpty()) {
                    _scanProgress.value = context.getString(R.string.pref_local_scan_status_no_folder)
                    return@withContext
                }

                val database = AppDatabase.getDatabase(context)
                val dao = database.downloadDao()
                val stored = dao.getAllStoredTracksList()
                val usedIds = HashSet<Long>()
                val localFiles = HashMap<String, LocalTrack>()
                val downloadedFiles = HashSet<String>()
                for (track in stored) {
                    usedIds.add(track.id)
                    val key = localMediaIdentity(track.localAudioPath) ?: continue
                    if (track.isUserLocalMedia) localFiles.putIfAbsent(key, track) else downloadedFiles.add(key)
                }
                val seen = hashSetOf<String>()
                val foundFiles = mutableListOf<ScanFile>()

                _scanProgress.value = context.getString(R.string.pref_local_scan_status_searching)

                val resolver = context.contentResolver
                for (uriString in uriSet) {
                    currentCoroutineContext().ensureActive()
                    val treeUri = Uri.parse(uriString)
                    val projected = try {
                        collectProjectedAudio(resolver, treeUri)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    if (projected != null) {
                        foundFiles.addAll(projected)
                    } else {
                        // Some providers do not implement projected children queries fully.
                        // Retry that whole tree through its existing per-document API.
                        try {
                            val rootDir = DocumentFile.fromTreeUri(context, treeUri)
                            if (rootDir != null && rootDir.exists()) {
                                collectLegacyAudio(rootDir, foundFiles)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // One unavailable grant must not prevent scanning the other selected folders.
                        }
                    }
                }

                if (foundFiles.isEmpty()) {
                    _scanProgress.value = context.getString(R.string.pref_local_scan_status_no_files)
                    return@withContext
                }

                _scanProgress.value = context.getString(R.string.pref_local_scan_status_found, foundFiles.size)

                val tracksToInsert = mutableListOf<LocalTrack>()
                var processed = 0

                // now process each file to get metadata
                foundFiles.forEach { file ->
                    processed++
                    if (processed % 10 == 0) {
                        _scanProgress.value = context.getString(R.string.pref_local_scan_status_analyzing, processed, foundFiles.size)
                    }

                    currentCoroutineContext().ensureActive()
                    val fileKey = localMediaIdentity(file.uri.toString()) ?: return@forEach
                    if (fileKey in downloadedFiles || fileKey in seen) return@forEach

                    val track = processFile(context, file) ?: return@forEach
                    seen.add(fileKey)
                    val existing = localFiles[fileKey]
                    if (existing != null) {
                        dao.refreshImportedMetadata(existing.id, existing.localAudioPath, track.title, track.artist, track.duration, track.artworkUrl, track.localArtworkPath, file.revision)
                        return@forEach
                    }
                    var id = track.id
                    while (!usedIds.add(id)) id--
                    tracksToInsert.add(track.copy(id = id))
                }

                _scanProgress.value = context.getString(R.string.pref_local_scan_status_saving)
                database.withTransaction {
                    tracksToInsert.forEach { track -> dao.insertTrack(track) }
                }
                if (foundFiles.isNotEmpty()) {
                    DownloadManager.notifyLibraryUpdated()
                    AudioScannerManager.scanDownloadedTracks(context)
                }

                _scanProgress.value = context.getString(R.string.pref_local_scan_status_done)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            _scanProgress.value = context.getString(R.string.pref_local_scan_status_error, e.message ?: "")
        } finally {
            _isScanning.value = false
        }
    }

    private suspend fun collectProjectedAudio(resolver: ContentResolver, treeUri: Uri): List<ScanFile>? {
        val root = DocumentsContract.getTreeDocumentId(treeUri)
        val scope = currentCoroutineContext()
        val entries = collectLocalMediaTree(root) { parent ->
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parent)
            resolver.query(childrenUri, childProjection, null, null, null)?.use { cursor ->
                if (cursor.extras.getBoolean(DocumentsContract.EXTRA_LOADING, false)) return@use null
                val idColumn = cursor.getColumnIndex(DocumentColumns.COLUMN_DOCUMENT_ID)
                val nameColumn = cursor.getColumnIndex(DocumentColumns.COLUMN_DISPLAY_NAME)
                val typeColumn = cursor.getColumnIndex(DocumentColumns.COLUMN_MIME_TYPE)
                if (idColumn < 0 || nameColumn < 0 || typeColumn < 0) return@use null
                val sizeColumn = cursor.getColumnIndex(DocumentColumns.COLUMN_SIZE)
                val modifiedColumn = cursor.getColumnIndex(DocumentColumns.COLUMN_LAST_MODIFIED)
                fun metadata(column: Int) = if (column < 0 || cursor.isNull(column)) 0L else cursor.getLong(column)
                val result = ArrayList<LocalMediaTreeEntry>()
                while (cursor.moveToNext()) {
                    scope.ensureActive()
                    val id = cursor.getString(idColumn)?.takeIf { it.isNotBlank() } ?: return@use null
                    val mime = cursor.getString(typeColumn)?.takeIf { it.isNotBlank() } ?: return@use null
                    val name = cursor.getString(nameColumn)?.takeIf { it.isNotBlank() } ?: return@use null
                    result.add(LocalMediaTreeEntry(id, name, mime, importRevision(metadata(sizeColumn), metadata(modifiedColumn))))
                }
                result
            }
        } ?: return null
        return entries.map { entry ->
            scope.ensureActive()
            ScanFile(DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.id), entry.name, entry.revision)
        }
    }

    private suspend fun collectLegacyAudio(dir: DocumentFile, list: MutableList<ScanFile>) {
        val scope = currentCoroutineContext()
        for (file in dir.listFiles()) {
            scope.ensureActive()
            if (file.isDirectory) {
                collectLegacyAudio(file, list)
            } else {
                val name = file.name
                if (isLocalAudioDocument(name, file.type)) list.add(ScanFile(file.uri, name, importRevision(file.length(), file.lastModified())))
            }
        }
    }

    private fun processFile(context: Context, file: ScanFile): LocalTrack? {
        val uri = file.uri
        val retriever = MediaMetadataRetriever()

        return try {
            retriever.setDataSource(context, uri)

            // extract title, artist, cover art...
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?: file.name?.substringBeforeLast(".")
                ?: context.getString(R.string.untitled_track)

            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: context.getString(R.string.unknown_artist)

            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val duration = durationStr?.toLongOrNull() ?: 0L

            val artworkBytes = retriever.embeddedPicture
            var artworkPath = ""

            // save embedded art to disk so glide can load it
            if (artworkBytes != null) {
                val digest = MessageDigest.getInstance("SHA-256").digest(artworkBytes)
                val fileName = "local_art_${digest.joinToString("") { "%02x".format(it) }}.jpg"
                val artFile = File(context.filesDir, fileName)
                if (!artFile.exists()) {
                    FileOutputStream(artFile).use { it.write(artworkBytes) }
                }
                artworkPath = artFile.absolutePath
            }

            // generate a unique negative id for local tracks
            var id = uri.toString().hashCode().toLong()
            if (id > 0) id *= -1
            if (id == 0L) id = -1L

            LocalTrack(
                id = id,
                title = title,
                artist = artist,
                artworkUrl = artworkPath,
                duration = duration,
                localAudioPath = uri.toString(),
                localArtworkPath = artworkPath,
                source = "local",
                importRevision = file.revision
            )

        } catch (e: Exception) {
            null
        } finally {
            try { retriever.release() } catch (e: Exception) {}
        }
    }

    fun isLocalTrack(id: Long): Boolean {
        // local tracks have negative ids
        return id < 0 && id > -9000000000000000000
    }
}
