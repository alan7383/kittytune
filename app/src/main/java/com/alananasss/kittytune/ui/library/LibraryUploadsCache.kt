package com.alananasss.kittytune.ui.library

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.utils.AppUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.util.UUID

/** Process-owned cache writer: leaving the library must not cancel the last edit/delete. */
internal object LibraryUploadsCache {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val SESSION_KEY = "uploads_cache_session"
    private var instance: OrderedLibraryCache<LibraryUploadsSnapshot>? = null

    @Synchronized fun get(context: Context): Session {
        val prefs = context.applicationContext.getSharedPreferences("library_prefs", Context.MODE_PRIVATE)
        val session = prefs.getString(SESSION_KEY, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(SESSION_KEY, it).apply()
        }
        return Session(session, prefs, cache(context, prefs))
    }

    /** Called after preferences are cleared; serialize erasure behind any older write. */
    @Synchronized fun clearOnLogout(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences("library_prefs", Context.MODE_PRIVATE)
        cache(context, prefs).write(LibraryUploadsSnapshot("", emptyList()))
    }

    private fun cache(context: Context, prefs: SharedPreferences): OrderedLibraryCache<LibraryUploadsSnapshot> =
        instance ?: run {
            val store = StoredLibraryUploads(File(context.applicationContext.filesDir, "cached_user_uploads_v1.json"),
                AppUtils.gson,
                readLegacy = { prefs.getString("cached_user_uploads", null) },
                removeLegacy = { prefs.edit().remove("cached_user_uploads").apply() },
                onMigrationFailure = { Log.w("LibraryVM", "Uploads cache migration deferred", it) },
                currentSession = { prefs.getString(SESSION_KEY, "").orEmpty() },
            )
            OrderedLibraryCache(scope,
                read = store::read,
                write = store::write,
                onWriteFailure = { Log.e("LibraryVM", "Failed to persist uploads cache", it) },
            ).also { instance = it }
        }

    /** library_prefs.clear() invalidates the session synchronously on logout. Old files and
     * queued results then fail the identity check, including after process death. */
    class Session internal constructor(
        private val session: String,
        private val prefs: SharedPreferences,
        private val cache: OrderedLibraryCache<LibraryUploadsSnapshot>,
    ) {
        suspend fun read(): List<Track> {
            val snapshot = cache.read()
            return if (isCurrent() && snapshot.session == session) snapshot.tracks else emptyList()
        }

        fun write(tracks: List<Track>?) {
            synchronized(LibraryUploadsCache) {
                if (isCurrent()) cache.write(LibraryUploadsSnapshot(session, tracks.orEmpty()))
            }
        }

        private fun isCurrent() = prefs.getString(SESSION_KEY, null) == session
    }
}
