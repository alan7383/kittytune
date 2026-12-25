@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.alarm

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.alarm.AlarmSource
import com.alananasss.kittytune.data.alarm.AlarmSourceKind
import com.alananasss.kittytune.ui.common.AppSearchField
import com.alananasss.kittytune.ui.common.getSettingsShape
import com.alananasss.kittytune.ui.common.pressScale
import kotlinx.coroutines.delay

/** What to wake up to: the four that are always there, then the listener's playlists and songs. */
@Composable
internal fun AlarmMusicPicker(selected: AlarmSource, onSelect: (AlarmSource) -> Unit, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var playlists by remember { mutableStateOf<List<AlarmSource>>(emptyList()) }
    var songs by remember { mutableStateOf<List<AlarmSource>?>(null) }
    LaunchedEffect(Unit) { playlists = AlarmLibrary.playlists() }
    LaunchedEffect(query) {
        if (query.isNotBlank()) delay(300)
        songs = null
        songs = AlarmLibrary.songs(query.trim())
    }
    AlarmMusicPickerContent(selected, query, { query = it }, playlists.filter { it.title.contains(query.trim(), true) }, songs, onSelect, onBack)
}

@Composable
internal fun AlarmMusicPickerContent(
    selected: AlarmSource,
    query: String,
    onQuery: (String) -> Unit,
    playlists: List<AlarmSource>,
    songs: List<AlarmSource>?,
    onSelect: (AlarmSource) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 16.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalIconButton(onBack, shapes = IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, str("btn_back")) }
            Text(str("alarm_wake_up_to"), style = MaterialTheme.typography.headlineSmallEmphasized, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        AppSearchField(query, onQuery, str("alarm_search_music"), Modifier.fillMaxWidth().padding(16.dp))
        LazyColumn(
            Modifier.weight(1f, fill = false),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (query.isBlank()) {
                item("always") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(AlarmSourceKind.WAVE, AlarmSourceKind.LIKES, AlarmSourceKind.DOWNLOADS, AlarmSourceKind.CHIME).chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { kind ->
                                    SourceTile(AlarmSource(kind), selected.kind == kind, { onSelect(AlarmSource(kind)) }, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            if (playlists.isNotEmpty()) {
                item("playlists") { PickerTitle(str("alarm_playlists")) }
                itemsIndexed(playlists, key = { _, it -> "p${it.id}" }) { index, source ->
                    SourceRow(source, index, playlists.size, selected.kind == source.kind && selected.id == source.id) { onSelect(source) }
                }
            }
            item("songs") { PickerTitle(str("alarm_songs")) }
            when {
                songs == null -> item("loading") { Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) { LoadingIndicator() } }
                songs.isEmpty() -> item("none") {
                    Text(str("alarm_no_songs"), Modifier.padding(horizontal = 8.dp, vertical = 12.dp), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                }
                else -> itemsIndexed(songs, key = { _, it -> "s${it.id}" }) { index, source ->
                    SourceRow(source, index, songs.size, selected.kind == source.kind && selected.id == source.id) { onSelect(source) }
                }
            }
        }
    }
}

@Composable
private fun PickerTitle(text: String) {
    com.alananasss.kittytune.ui.common.SettingsGroupTitle(text)
}

@Composable
private fun SourceTile(source: AlarmSource, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val content by animateColorAsState(if (selected) scheme.onPrimaryContainer else scheme.onSurface, MaterialTheme.motionScheme.defaultEffectsSpec())
    val container by animateColorAsState(if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh, MaterialTheme.motionScheme.defaultEffectsSpec())
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val corner by animateDpAsState(if (pressed) 16.dp else if (selected) 36.dp else 24.dp, MaterialTheme.motionScheme.fastSpatialSpec())
    Column(
        modifier
            .height(140.dp)
            .pressScale(interaction)
            .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp)))
            .background(container)
            .clickable(interaction, androidx.compose.material3.ripple(), onClick = onClick)
            .padding(14.dp),
    ) {
        Row(Modifier.fillMaxWidth().weight(1f)) {
            AlarmSourceBadge(source, 48.dp, if (selected) scheme.onPrimaryContainer else scheme.secondaryContainer, if (selected) scheme.primaryContainer else scheme.onSecondaryContainer, active = selected || hovered)
            Box(Modifier.weight(1f), Alignment.TopEnd) { if (selected) Icon(Icons.Rounded.Check, str("alarm_selected"), Modifier.size(22.dp), tint = content) }
        }
        Text(AlarmFormat.sourceTitle(source), style = MaterialTheme.typography.titleMediumEmphasized, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(AlarmFormat.sourceSubtitle(source), style = MaterialTheme.typography.bodySmall, color = content.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SourceRow(source: AlarmSource, index: Int, count: Int, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(getSettingsShape(count, index))
            .background(if (selected) scheme.primaryContainer else scheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(scheme.secondaryContainer), Alignment.Center) {
            SourceGlyph(source.kind, scheme.onSecondaryContainer, Modifier.size(22.dp))
            if (source.artwork.isNotBlank()) AlarmArtwork(source.artwork, Modifier.size(48.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(source.title, style = MaterialTheme.typography.titleSmallEmphasized, color = if (selected) scheme.onPrimaryContainer else scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (source.subtitle.isNotBlank()) Text(source.subtitle, style = MaterialTheme.typography.bodyMedium, color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(Icons.Rounded.Check, str("alarm_selected"), tint = scheme.onPrimaryContainer)
    }
}
