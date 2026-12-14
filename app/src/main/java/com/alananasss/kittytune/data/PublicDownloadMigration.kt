package com.alananasss.kittytune.data

import android.content.Context
import android.util.Log
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.local.LocalTrack
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

internal object PublicDownloadMigration {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)
    private const val JOURNAL = "public_music_migration"
    private val gson = Gson()

    fun schedule(context: Context) {
        val app = context.applicationContext
        if (!PublicMusicDownloads.available(app) || !running.compareAndSet(false, true)) return
        scope.launch {
            try { migrate(app) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Log.w("PublicDownloadMigration", "Migration deferred; original downloads retained", e) }
            finally { running.set(false) }
        }
    }

    private suspend fun migrate(context: Context) {
        val dao = AppDatabase.getDatabase(context).downloadDao()
        val journal = context.getSharedPreferences(JOURNAL, Context.MODE_PRIVATE)
        val roots = listOf(context.filesDir, context.cacheDir) +
            context.getExternalFilesDirs(null).filterNotNull() + context.externalCacheDirs.filterNotNull()
        fun save(move: DownloadMove) { check(journal.edit().putString(move.trackId.toString(), gson.toJson(move)).commit()) { "Cannot save migration journal" } }
        fun clear(move: DownloadMove) { check(journal.edit().remove(move.trackId.toString()).commit()) { "Cannot clear migration journal" } }

        suspend fun finish(move: DownloadMove) {
            val original = legacyDownloadFile(move.original, roots) ?: error("Migration source is outside app storage")
            val validCopy = runCatching { fingerprint(PublicMusicDownloads.input(context, move.destination)) == move.expected }.getOrDefault(false)
            if (!validCopy && original.isFile && fingerprint(original.inputStream()) == move.expected) {
                val path = dao.getTrack(move.trackId)?.localAudioPath
                if (path == move.destination) {
                    check(dao.moveDownloadedAudioPath(move.trackId, move.destination, move.original) == 1) { "Track changed during recovery" }
                }
                // Original remains readable; discard only our failed staged copy and retry normally.
                PublicMusicDownloads.discard(context, move.destination)
                clear(move)
                return
            }
            finishDownloadMove(move,
                current = { dao.getTrack(move.trackId)?.localAudioPath },
                commit = { dao.moveDownloadedAudioPath(move.trackId, move.original, move.destination) == 1 },
                verify = { fingerprint(PublicMusicDownloads.input(context, move.destination)) == move.expected },
                publish = { PublicMusicDownloads.publish(context, move.destination) },
                deleteOriginal = {
                    val retained = kotlinx.coroutines.withContext(Dispatchers.Main) {
                        MusicManager.retainsDownloadedTrack(move.trackId)
                    }
                    check(!retained) { "Original cleanup deferred while a player retains this track" }
                    // A concurrently replaced file must be preserved too.
                    if (original.exists() && fingerprint(original.inputStream()) == move.expected) {
                        check(original.delete()) { "Cannot remove migrated original" }
                    }
                },
                discardCopy = { PublicMusicDownloads.discard(context, move.destination) },
                clearJournal = { clear(move) },
            )
            DownloadManager.notifyStorageChanged()
        }

        // Resume before scanning new rows, including a DB pointer committed just before process death.
        for ((_, raw) in journal.all) {
            currentCoroutineContext().ensureActive()
            try {
                val move = gson.fromJson(raw as String, DownloadMove::class.java)
                if (move.expected != null) finish(move)
                else {
                    PublicMusicDownloads.discard(context, move.destination)
                    clear(move)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { Log.w("PublicDownloadMigration", "Unfinished move retained for retry", e) }
        }

        for (track in dao.getAllTracksList()) {
            currentCoroutineContext().ensureActive()
            if (track.isUserLocalMedia || DownloadManager.isTrackDownloading(track.id) || journal.contains(track.id.toString())) continue
            val original = legacyDownloadFile(track.localAudioPath, roots) ?: continue
            if (!original.isFile || original.length() == 0L) continue
            val extension = original.extension.ifBlank { "mp3" }
            var move: DownloadMove? = null
            try {
                val name = DownloadFiles.name(track.id, track.artist, track.title, extension)
                val destination = PublicMusicDownloads.stage(context, name, audioMimeForExtension(extension))
                move = DownloadMove(track.id, track.localAudioPath, destination)
                try { save(move) } catch (e: Exception) {
                    PublicMusicDownloads.discard(context, destination)
                    throw e
                }
                val expected = copyMediaVerified(original,
                    { PublicMusicDownloads.output(context, destination) },
                    { PublicMusicDownloads.input(context, destination) },
                )
                move = move.copy(expected = expected)
                save(move)
                finish(move)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                // A verified entry may already be the DB source of truth: retain it for recovery.
                if (move != null && move.expected == null) {
                    try { PublicMusicDownloads.discard(context, move.destination); clear(move) }
                    catch (cleanup: Exception) { e.addSuppressed(cleanup) }
                }
                Log.w("PublicDownloadMigration", "Keeping original of ${track.id}; migration will retry", e)
            }
        }
    }
}
