package com.alananasss.kittytune.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.compose.ui.res.stringResource
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.home.rememberFilteredTracks
import kotlinx.coroutines.CancellationException

private const val SHOWN = 5

/** The tracks SoundCloud suggests for one of the listener's own playlists, from what is already in it. */
class PlaylistSuggestions(private val playlistId: Long) {
    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    private var skipped by mutableIntStateOf(0)
    private var asked = false

    suspend fun load() {
        if (asked) return
        asked = true
        tracks = try {
            RetrofitClient.create(KittyTuneApp.instance).getPlaylistRecommendations(playlistId).collection.mapNotNull { it.toDomainTrack() }.distinctBy { it.id }
        } catch (e: CancellationException) {
            asked = false
            throw e
        } catch (_: Exception) {
            // The playlist is shown without them.
            emptyList()
        }
    }

    /** The ones to show now, among [from], the suggestions that can still be added. */
    internal fun page(from: List<Track>): List<Track> = suggestionPage(from, skipped)

    fun showOthers(from: List<Track>) {
        skipped = if (skipped + SHOWN < from.size) skipped + SHOWN else 0
    }
}

/** [SHOWN] tracks after [skipped] of them; the last ones when adding tracks left fewer than that. */
internal fun suggestionPage(from: List<Track>, skipped: Int): List<Track> =
    from.drop(skipped.coerceIn(0, (from.size - SHOWN).coerceAtLeast(0))).take(SHOWN)

@Composable
internal fun PlaylistSuggestionsSection(
    suggestions: PlaylistSuggestions,
    inPlaylist: List<Track>,
    onPlay: (List<Track>, Int) -> Unit,
    onAdd: (Track) -> Unit,
) {
    LaunchedEffect(suggestions) { suggestions.load() }
    val held = inPlaylist.mapTo(HashSet()) { it.id }
    val open = rememberFilteredTracks(suggestions.tracks).filter { it.id !in held }
    if (open.isEmpty()) return
    val shown = suggestions.page(open)
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.playlist_suggestions_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.playlist_suggestions_sub), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            if (open.size > SHOWN) TextButton(onClick = { suggestions.showOthers(open) }, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.playlist_suggestions_more))
            }
        }
        Spacer(Modifier.height(4.dp))
        shown.forEachIndexed { index, track ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainer)
                    .clickable { onPlay(shown, index) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = track.fullResArtwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(scheme.surfaceContainerHighest),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title ?: stringResource(R.string.untitled_track), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.user?.username.orEmpty(), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalIconButton(onClick = { onAdd(track) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.playlist_suggestions_add))
                }
            }
        }
    }
}
