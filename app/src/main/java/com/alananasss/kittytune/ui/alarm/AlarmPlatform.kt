@file:OptIn(ExperimentalMaterial3Api::class)

package com.alananasss.kittytune.ui.alarm

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.data.BlockManager
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.alarm.AlarmMusic
import com.alananasss.kittytune.data.alarm.AlarmMusic.toTrack
import com.alananasss.kittytune.data.alarm.AlarmSource
import com.alananasss.kittytune.data.alarm.AlarmSourceKind
import com.alananasss.kittytune.data.local.AppDatabase
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.utils.LocaleUtils
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** What the alarm screens need from Android. The desktop has a file of the same name. */
internal const val ALARM_CAN_VIBRATE = true

internal fun alarmLocale(): Locale = LocaleUtils.getLocale(KittyTuneApp.instance)

/** Where the listener lives, which is what the first day of the week depends on; a language alone does not say. */
internal fun alarmRegion(): Locale = Resources.getSystem().configuration.locales[0]

internal fun alarmIs24Hour(): Boolean = DateFormat.is24HourFormat(KittyTuneApp.instance)

@Composable
internal fun AlarmArtwork(url: String, modifier: Modifier) {
    AsyncImage(url, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}

/** A decoration that never ends. */
@Composable
internal fun alarmLoop(periodMs: Int, from: Float, to: Float, reverse: Boolean): State<Float> =
    rememberInfiniteTransition(label = "alarm").animateFloat(
        from, to,
        infiniteRepeatable(
            tween(periodMs, easing = if (reverse) FastOutSlowInEasing else LinearEasing),
            if (reverse) RepeatMode.Reverse else RepeatMode.Restart,
        ),
        label = "alarmLoop",
    )

internal fun Modifier.trackTextInput(): Modifier = this

/** The surface the alarm editor opens on: a bottom sheet here, a dialog on a computer. */
@Composable
internal fun AlarmSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    KittyModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) { content() }
}

internal object AlarmLibrary {
    private val app get() = KittyTuneApp.instance

    suspend fun playlists(): List<AlarmSource> = withContext(Dispatchers.IO) {
        runCatching { AppDatabase.getDatabase(app).downloadDao().getAllPlaylists().first() }.getOrDefault(emptyList()).map { playlist ->
            AlarmSource(
                kind = AlarmSourceKind.PLAYLIST,
                id = playlist.id,
                title = playlist.title,
                subtitle = playlist.artist,
                artwork = playlist.localCoverPath?.takeIf { it.isNotBlank() } ?: playlist.artworkUrl,
            )
        }
    }

    /** Liked and downloaded songs that match, then what the search finds online. */
    suspend fun songs(query: String): List<AlarmSource> = withContext(Dispatchers.IO) {
        val mine = LikeRepository.likedTracks.value +
            runCatching { AppDatabase.getDatabase(app).downloadDao().getAllTracksList().map { it.toTrack() } }.getOrDefault(emptyList())
        if (query.isBlank()) return@withContext mine.distinctBy { it.id }.take(60).map(::source)
        val here = mine.filter { it.title.orEmpty().contains(query, true) || it.displayArtist.contains(query, true) }
        val online = try {
            RetrofitClient.create(app).searchTracks(query, limit = 20).collection
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
        BlockManager.filterBlocked(here.take(20) + online).distinctBy { it.id }.map(::source)
    }

    fun source(track: Track) = AlarmSource(
        kind = AlarmSourceKind.TRACK,
        id = track.id,
        title = track.title.orEmpty(),
        subtitle = track.displayArtist.ifBlank { track.user?.username.orEmpty() },
        artwork = track.artworkUrl.orEmpty(),
        track = AlarmMusic.encodeTrack(track),
    )
}
