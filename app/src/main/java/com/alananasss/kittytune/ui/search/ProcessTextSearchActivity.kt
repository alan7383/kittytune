@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.alananasss.kittytune.ui.search

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.BlockManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.searchAlbumsPageMobile
import com.alananasss.kittytune.data.network.searchPlaylistsPageMobile
import com.alananasss.kittytune.data.theme.ThemeColors
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.getSettingsShape
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.theme.SoundTuneTheme
import com.alananasss.kittytune.ui.theme.getDynamicTypography
import com.alananasss.kittytune.utils.LocaleUtils
import com.alananasss.kittytune.utils.makeTimeString
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Result item types surfaced in the quick [Intent.ACTION_PROCESS_TEXT] overlay.
 * Matches SoundCloud's SystemSearchFormDialog inline cap (max 5 items).
 */
sealed class ProcessTextResult {
    data class TrackItem(val track: Track) : ProcessTextResult()
    data class ArtistItem(val user: User) : ProcessTextResult()
    data class PlaylistItem(val playlist: Playlist) : ProcessTextResult()
}

enum class ProcessTextFilter {
    ALL,
    TRACKS,
    ARTISTS,
    PLAYLISTS,
}

object ProcessTextSearchSupport {
    const val MAX_INLINE_RESULTS = 5
    private const val MAX_QUERY_LENGTH = 160

    fun sanitizeQuery(raw: CharSequence?): String {
        return raw?.toString()
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.take(MAX_QUERY_LENGTH)
            .orEmpty()
    }

    /**
     * Merges tracks, artists, and playlists into a balanced preview list capped at [maxResults],
     * mirroring the official app's 5-item inline system-search sheet.
     */
    fun mergeTopResults(
        tracks: List<Track>,
        users: List<User>,
        playlists: List<Playlist>,
        maxResults: Int = MAX_INLINE_RESULTS,
    ): List<ProcessTextResult> {
        if (maxResults <= 0) return emptyList()
        val combined = mutableListOf<ProcessTextResult>()
        val primaryTrackCount = when {
            users.isNotEmpty() && playlists.isNotEmpty() -> 3
            users.isNotEmpty() || playlists.isNotEmpty() -> 4
            else -> maxResults
        }
        tracks.take(primaryTrackCount).forEach { combined.add(ProcessTextResult.TrackItem(it)) }
        if (combined.size < maxResults) {
            users.firstOrNull()?.let { combined.add(ProcessTextResult.ArtistItem(it)) }
        }
        if (combined.size < maxResults) {
            playlists.firstOrNull()?.let { combined.add(ProcessTextResult.PlaylistItem(it)) }
        }

        // Fill remaining slots up to maxResults starting with additional tracks, then artists/playlists
        var trackIndex = primaryTrackCount
        while (combined.size < maxResults && trackIndex < tracks.size) {
            combined.add(ProcessTextResult.TrackItem(tracks[trackIndex++]))
        }
        var userIndex = 1
        while (combined.size < maxResults && userIndex < users.size) {
            combined.add(ProcessTextResult.ArtistItem(users[userIndex++]))
        }
        var playlistIndex = 1
        while (combined.size < maxResults && playlistIndex < playlists.size) {
            combined.add(ProcessTextResult.PlaylistItem(playlists[playlistIndex++]))
        }
        return combined.take(maxResults)
    }
}

/**
 * Floating translucent Material 3 Expressive quick-search dialog for Android's text-selection
 * menu (`android.intent.action.PROCESS_TEXT`), mirroring SoundCloud's SystemSearchMenuServiceActivity.
 */
class ProcessTextSearchActivity : ComponentActivity() {

    companion object {
        const val ACTION_PLAY_TRACK = "com.alananasss.kittytune.action.PROCESS_TEXT_PLAY_TRACK"
        const val ACTION_PLAY_NEXT = "com.alananasss.kittytune.action.PROCESS_TEXT_PLAY_NEXT"
        const val ACTION_OPEN_DESTINATION = "com.alananasss.kittytune.action.PROCESS_TEXT_OPEN_DESTINATION"
        const val EXTRA_TRACK_JSON = "process_text_track_json"
        const val EXTRA_TRACK_ID = "process_text_track_id"
        const val EXTRA_DESTINATION = "process_text_destination"
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleUtils.updateBaseContextLocale(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val initialRaw = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)
            ?: intent?.getCharSequenceExtra(Intent.EXTRA_TEXT)
        val initialQuery = ProcessTextSearchSupport.sanitizeQuery(initialRaw)

        val prefs = PlayerPreferences(applicationContext)
        val themeMode = prefs.getThemeMode()
        val dynamicColor = prefs.getDynamicTheme()
        val trackDynamicColor = prefs.getTrackDynamicTheme()
        val pureBlack = prefs.getPureBlack()
        val keyColor = prefs.getKeyColor()
        val colorStyle = prefs.getColorStyle()
        val colorSpec = prefs.getColorSpec()
        val palette = prefs.getThemePalette()
        val darkSlots = ThemeColors.decode(prefs.getThemeColors(isDark = true))
        val lightSlots = ThemeColors.decode(prefs.getThemeColors(isDark = false))
        val typography = getDynamicTypography(
            prefs.getCustomFontEnabled(),
            prefs.getFontWght(),
            prefs.getFontWdth(),
            prefs.getFontSlnt(),
            prefs.getFontRond(),
            prefs.getFontGrad(),
            prefs.getFontOpsz(),
        )

        setContent {
            SoundTuneTheme(
                themeMode = themeMode,
                dynamicColor = dynamicColor,
                trackDynamicColor = trackDynamicColor,
                pureBlack = pureBlack,
                keyColor = keyColor,
                colorStyle = colorStyle,
                colorSpec = colorSpec,
                palette = palette,
                darkSlots = darkSlots,
                lightSlots = lightSlots,
                typography = typography,
            ) {
                ProcessTextSearchDialogContent(
                    initialQuery = initialQuery,
                    onPlayTrack = { track ->
                        launchMainActivity {
                            action = ACTION_PLAY_TRACK
                            putExtra(EXTRA_TRACK_ID, track.id)
                            putExtra(EXTRA_TRACK_JSON, Gson().toJson(track))
                        }
                    },
                    onPlayNext = { track ->
                        launchMainActivity {
                            action = ACTION_PLAY_NEXT
                            putExtra(EXTRA_TRACK_ID, track.id)
                            putExtra(EXTRA_TRACK_JSON, Gson().toJson(track))
                        }
                    },
                    onOpenArtist = { artist ->
                        launchMainActivity {
                            action = ACTION_OPEN_DESTINATION
                            putExtra(EXTRA_DESTINATION, "profile/${artist.id}")
                        }
                    },
                    onOpenPlaylist = { playlist ->
                        launchMainActivity {
                            action = ACTION_OPEN_DESTINATION
                            putExtra(EXTRA_DESTINATION, "playlist_detail/${playlist.id}")
                        }
                    },
                    onOpenFullSearch = { query ->
                        launchMainActivity {
                            action = Intent.ACTION_SEARCH
                            putExtra("open_search", true)
                            if (query.isNotBlank()) {
                                putExtra("query", query)
                            }
                        }
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    private fun launchMainActivity(configure: Intent.() -> Unit) {
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            configure()
        }
        startActivity(mainIntent)
        finish()
    }
}

private sealed interface ProcessTextUiState {
    data object Idle : ProcessTextUiState
    data object Loading : ProcessTextUiState
    data class Error(val message: String?) : ProcessTextUiState
    data class Loaded(
        val all: List<ProcessTextResult>,
        val tracks: List<Track>,
        val artists: List<User>,
        val playlists: List<Playlist>,
    ) : ProcessTextUiState
}

@Composable
private fun ProcessTextSearchDialogContent(
    initialQuery: String,
    onPlayTrack: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onOpenArtist: (User) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenFullSearch: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var query by remember { mutableStateOf(initialQuery) }
    var activeFilter by remember { mutableStateOf(ProcessTextFilter.ALL) }
    var uiState by remember {
        mutableStateOf<ProcessTextUiState>(
            if (initialQuery.isNotBlank()) ProcessTextUiState.Loading else ProcessTextUiState.Idle
        )
    }
    var searchTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(query, searchTrigger) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            uiState = ProcessTextUiState.Idle
            return@LaunchedEffect
        }
        uiState = ProcessTextUiState.Loading
        if (searchTrigger == 0 && trimmed != initialQuery) {
            delay(280)
        } else if (trimmed != initialQuery) {
            delay(280)
        }
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val api = RetrofitClient.create(context.applicationContext)
                coroutineScope {
                    val tracksDef = async {
                        runCatching { api.searchTracks(trimmed, limit = 10).collection }.getOrDefault(emptyList())
                    }
                    val usersDef = async {
                        runCatching { api.searchUsers(trimmed, limit = 6).collection }.getOrDefault(emptyList())
                    }
                    val albumsDef = async {
                        runCatching { api.searchAlbumsPageMobile(trimmed, limit = 5).collection }.getOrDefault(emptyList())
                    }
                    val playlistsDef = async {
                        runCatching { api.searchPlaylistsPageMobile(trimmed, limit = 5).collection }.getOrDefault(emptyList())
                    }

                    val tracks = BlockManager.filterBlocked(tracksDef.await())
                    val blockedIds = BlockManager.blockedArtistIdsFlow.value
                    val users = usersDef.await().filter { it.id !in blockedIds }
                    val playlists = (albumsDef.await().map { if (it.isRealAlbum) it else it.copy(isAlbum = true) } +
                        playlistsDef.await()).distinctBy { it.id }

                    ProcessTextUiState.Loaded(
                        all = ProcessTextSearchSupport.mergeTopResults(tracks, users, playlists),
                        tracks = tracks.take(ProcessTextSearchSupport.MAX_INLINE_RESULTS),
                        artists = users.take(ProcessTextSearchSupport.MAX_INLINE_RESULTS),
                        playlists = playlists.take(ProcessTextSearchSupport.MAX_INLINE_RESULTS),
                    )
                }
            }
        }
        uiState = result.fold(
            onSuccess = { it },
            onFailure = { ProcessTextUiState.Error(it.localizedMessage) },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.50f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 18.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            shadowElevation = 18.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
            ) {
                // Header: M3 Expressive Cookie9Sided badge + title + dismiss button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.process_text_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.process_text_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalIconButton(
                        onClick = hapticAction(HapticKind.LIGHT, onDismiss),
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.btn_close),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Editable search field pre-populated with selected text
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    placeholder = {
                        Text(stringResource(R.string.search_hint))
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            FilledTonalIconButton(
                                onClick = hapticAction(HapticKind.LIGHT) { query = "" },
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.btn_clear),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboardController?.hide()
                            searchTrigger++
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                )

                Spacer(Modifier.height(10.dp))

                // Filter chips row
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                ) {
                    val chips = listOf(
                        ProcessTextFilter.ALL to R.string.process_text_tab_all,
                        ProcessTextFilter.TRACKS to R.string.process_text_tab_tracks,
                        ProcessTextFilter.ARTISTS to R.string.lib_artists,
                        ProcessTextFilter.PLAYLISTS to R.string.lib_playlists,
                    )
                    items(chips, key = { it.first.name }) { (filter, labelRes) ->
                        val selected = activeFilter == filter
                        FilterChip(
                            selected = selected,
                            onClick = hapticAction(HapticKind.LIGHT) { activeFilter = filter },
                            label = {
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Results area capped in height cleanly so bottom CTAs always stay reachable
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 360.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = Pair(uiState, activeFilter),
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "processTextBody",
                    ) { (state, filter) ->
                        when (state) {
                            ProcessTextUiState.Idle -> {
                                ProcessTextMessageCard(
                                    icon = Icons.Rounded.Search,
                                    title = stringResource(R.string.process_text_empty_query),
                                    subtitle = stringResource(R.string.search_hint),
                                )
                            }
                            ProcessTextUiState.Loading -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 36.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    LoadingIndicator(modifier = Modifier.size(40.dp))
                                    Text(
                                        text = stringResource(R.string.process_text_searching),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            is ProcessTextUiState.Error -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    ProcessTextMessageCard(
                                        icon = Icons.Rounded.SearchOff,
                                        title = stringResource(R.string.process_text_error),
                                        subtitle = state.message ?: stringResource(R.string.error_generic),
                                    )
                                    OutlinedButton(
                                        onClick = hapticAction(HapticKind.UI) { searchTrigger++ },
                                        shapes = ButtonDefaults.shapes(),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.btn_retry))
                                    }
                                }
                            }
                            is ProcessTextUiState.Loaded -> {
                                val displayed: List<ProcessTextResult> = when (filter) {
                                    ProcessTextFilter.ALL -> state.all
                                    ProcessTextFilter.TRACKS -> state.tracks.map { ProcessTextResult.TrackItem(it) }
                                    ProcessTextFilter.ARTISTS -> state.artists.map { ProcessTextResult.ArtistItem(it) }
                                    ProcessTextFilter.PLAYLISTS -> state.playlists.map { ProcessTextResult.PlaylistItem(it) }
                                }
                                if (displayed.isEmpty()) {
                                    ProcessTextMessageCard(
                                        icon = Icons.Rounded.SearchOff,
                                        title = stringResource(R.string.process_text_no_results),
                                        subtitle = stringResource(R.string.process_text_try_full_app),
                                    )
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                        contentPadding = PaddingValues(vertical = 2.dp),
                                    ) {
                                        itemsIndexed(
                                            items = displayed,
                                            key = { index, item ->
                                                when (item) {
                                                    is ProcessTextResult.TrackItem -> "t_${item.track.id}_$index"
                                                    is ProcessTextResult.ArtistItem -> "u_${item.user.id}_$index"
                                                    is ProcessTextResult.PlaylistItem -> "p_${item.playlist.id}_$index"
                                                }
                                            },
                                        ) { index, item ->
                                            val rowShape = getSettingsShape(displayed.size, index)
                                            when (item) {
                                                is ProcessTextResult.TrackItem -> ProcessTextTrackRow(
                                                    track = item.track,
                                                    shape = rowShape,
                                                    onPlayClick = { onPlayTrack(item.track) },
                                                    onPlayNextClick = { onPlayNext(item.track) },
                                                )
                                                is ProcessTextResult.ArtistItem -> ProcessTextArtistRow(
                                                    artist = item.user,
                                                    shape = rowShape,
                                                    onClick = { onOpenArtist(item.user) },
                                                )
                                                is ProcessTextResult.PlaylistItem -> ProcessTextPlaylistRow(
                                                    playlist = item.playlist,
                                                    shape = rowShape,
                                                    onClick = { onOpenPlaylist(item.playlist) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Footer CTA bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = hapticAction(HapticKind.LIGHT, onDismiss),
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .weight(0.85f)
                            .height(48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.btn_close),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = hapticAction(HapticKind.UI) { onOpenFullSearch(query.trim()) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.process_text_open_full_app),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProcessTextMessageCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProcessTextTrackRow(
    track: Track,
    shape: Shape,
    onPlayClick: () -> Unit,
    onPlayNextClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = hapticAction(HapticKind.UI, onPlayClick)),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = track.fullResArtwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title.orEmpty().ifBlank { stringResource(R.string.untitled_track) },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val durationLabel = if (track.actualDurationMs > 0L) " • ${makeTimeString(track.actualDurationMs)}" else ""
                Text(
                    text = "${track.displayArtist}$durationLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalIconButton(
                onClick = hapticAction(HapticKind.UI, onPlayNextClick),
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    contentDescription = stringResource(R.string.menu_play_next),
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
            FilledTonalIconButton(
                onClick = hapticAction(HapticKind.UI, onPlayClick),
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.desc_play),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ProcessTextArtistRow(
    artist: User,
    shape: Shape,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = hapticAction(HapticKind.UI, onClick)),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
                AsyncImage(
                    model = artist.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = artist.username.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (artist.verified) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.search_kind_artist),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ProcessTextPlaylistRow(
    playlist: Playlist,
    shape: Shape,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = hapticAction(HapticKind.UI, onClick)),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(22.dp),
                )
                AsyncImage(
                    model = playlist.usableArtwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.title.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val ownerName = playlist.user?.username.orEmpty()
                val countLabel = playlist.trackCount?.let {
                    pluralStringResource(R.plurals.playlist_num_tracks, it, it)
                }.orEmpty()
                val sub = listOf(ownerName, countLabel).filter { it.isNotBlank() }.joinToString(" • ")
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
