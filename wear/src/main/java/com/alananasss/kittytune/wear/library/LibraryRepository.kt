package com.alananasss.kittytune.wear.library

import com.alananasss.kittytune.wear.common.WearLibrary
import com.alananasss.kittytune.wear.common.WearPhoneOutdatedException
import com.alananasss.kittytune.wear.common.WearPlaylist
import com.alananasss.kittytune.wear.common.WearTracksPage
import com.alananasss.kittytune.wear.common.WearTracksRequest
import com.alananasss.kittytune.wear.data.PhoneRequests
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

/** Why a list could not be read; the screen words it in the watch's language. */
enum class LibraryError { UNREACHABLE, PHONE_OUTDATED }

/** Runs [block], telling a phone that is away from one that needs an update. */
internal suspend fun <T> readFromPhone(block: suspend () -> T): Pair<T?, LibraryError?> = try {
    block() to null
} catch (e: CancellationException) {
    throw e
} catch (_: WearPhoneOutdatedException) {
    null to LibraryError.PHONE_OUTDATED
} catch (_: Exception) {
    null to LibraryError.UNREACHABLE
}

/** The phone's library. The last one read is kept here, so that it opens at once and without the phone. */
class LibraryRepository(private val phone: PhoneRequests, directory: File) {
    private val file = File(directory, "library.json")
    private val _playlists = MutableStateFlow<List<WearPlaylist>?>(null)

    /** Null until something has been read, from the phone or from here. */
    val playlists: StateFlow<List<WearPlaylist>?> = _playlists.asStateFlow()

    suspend fun refresh(): LibraryError? {
        if (_playlists.value == null) _playlists.value = withContext(Dispatchers.IO) { readSaved() }
        val (library, error) = readFromPhone { phone.library() }
        if (library != null) {
            _playlists.value = library.playlists
            withContext(Dispatchers.IO) {
                runCatching { file.writeText(PhoneRequests.json.encodeToString(library)) }
            }
        }
        return error
    }

    private fun readSaved(): List<WearPlaylist>? = runCatching {
        PhoneRequests.json.decodeFromString<WearLibrary>(file.readText()).playlists
    }.getOrNull()

    fun playlist(id: Long): WearPlaylist? = _playlists.value?.firstOrNull { it.id == id }

    suspend fun tracks(request: WearTracksRequest): WearTracksPage = phone.tracks(request)
}
