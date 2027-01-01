package com.alananasss.kittytune.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.search.LibraryHit
import com.alananasss.kittytune.data.search.SearchSuggester
import com.alananasss.kittytune.data.search.searchDestination
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.player.PlayerViewModel

/**
 * The suggestions, over the results rather than in their place: a card for each thing the listener already has, and
 * the proposed searches on one line. Two short rows, so that the results stay in sight above a phone's keyboard.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SearchSuggestions(
    suggester: SearchSuggester,
    sidePadding: Dp,
    onHit: (LibraryHit) -> Unit,
    onProposal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = suggester.isVisible,
        enter = fadeIn(motion.fastEffectsSpec()) + expandVertically(motion.fastSpatialSpec(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = Alignment.Top),
        modifier = modifier,
    ) {
        Column(
            Modifier.fillMaxWidth().animateContentSize(motion.fastSpatialSpec()).padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (suggester.hits.isNotEmpty()) HitCards(suggester, sidePadding, onHit)
            if (suggester.proposals.isNotEmpty()) Proposals(suggester, sidePadding, onProposal)
        }
    }
}

/** Side by side where they fit, on a line to be swept where they do not. */
@Composable
private fun HitCards(suggester: SearchSuggester, sidePadding: Dp, onHit: (LibraryHit) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val hits = suggester.hits
        val narrow = maxWidth < 560.dp && hits.size > 1
        val scroll = rememberScrollState()
        Row(
            (if (narrow) Modifier.horizontalScroll(scroll) else Modifier.fillMaxWidth()).padding(horizontal = sidePadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            hits.forEachIndexed { index, hit ->
                HitCard(hit, suggester.query, selected = suggester.selected == index, first = index == 0,
                    modifier = if (narrow) Modifier.width(232.dp) else Modifier.weight(1f, fill = false).widthIn(max = 380.dp).fillMaxWidth()) { onHit(hit) }
            }
        }
    }
}

@Composable
private fun HitCard(hit: LibraryHit, query: String, selected: Boolean, first: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val title: String
    val subtitle: String
    val image: String?
    val fallback: androidx.compose.ui.graphics.vector.ImageVector
    when (hit) {
        is LibraryHit.Artist -> { title = hit.user.username.orEmpty(); subtitle = str("search_kind_artist"); image = hit.user.avatarUrl; fallback = Icons.Rounded.Person }
        is LibraryHit.Song -> { title = hit.track.title.orEmpty(); subtitle = str("search_kind_track", hit.track.user?.username.orEmpty()); image = hit.track.fullResArtwork; fallback = Icons.Rounded.MusicNote }
        is LibraryHit.Collection -> { title = hit.playlist.title.orEmpty(); subtitle = str("search_kind_playlist"); image = hit.playlist.fullResArtwork; fallback = Icons.AutoMirrored.Rounded.QueueMusic }
    }
    // The nearest one is in the accent's container: it is the one meant, most of the time.
    val container by animateColorAsState(if (selected) scheme.primary else if (first) scheme.primaryContainer else scheme.surfaceContainerHigh)
    val content = if (selected) scheme.onPrimary else if (first) scheme.onPrimaryContainer else scheme.onSurface
    val corner by animateDpAsState(if (selected) 30.dp else 20.dp)
    Surface(onClick = hapticAction(HapticKind.UI, onClick), shape = RoundedCornerShape(corner), color = container, contentColor = content, modifier = modifier.height(60.dp)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val shape = if (hit is LibraryHit.Artist) CircleShape else RoundedCornerShape(12.dp)
            Box(Modifier.size(44.dp).clip(shape).background(scheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                Icon(fallback, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp))
            }
            Column(Modifier.weight(1f).padding(end = 4.dp)) {
                Text(
                    marked(title, query, typed = SpanStyle(fontWeight = FontWeight.ExtraBold), rest = SpanStyle(fontWeight = FontWeight.Medium)),
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = content.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Proposals(suggester: SearchSuggester, sidePadding: Dp, onProposal: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // Back to the start for each new word, or the best proposal could be out of sight.
    val scroll = remember(suggester.query) { androidx.compose.foundation.ScrollState(0) }
    Row(
        Modifier.horizontalScroll(scroll).padding(horizontal = sidePadding),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        suggester.proposals.forEachIndexed { index, proposal ->
            val selected = suggester.selected == suggester.hits.size + index
            // The arrow keys may go further than the line shows.
            val inView = remember { BringIntoViewRequester() }
            LaunchedEffect(selected) { if (selected) inView.bringIntoView() }
            val container by animateColorAsState(if (selected) scheme.primary else scheme.surfaceContainerHigh)
            val content = if (selected) scheme.onPrimary else scheme.onSurface
            Surface(onClick = hapticAction(HapticKind.UI) { onProposal(proposal) }, shape = CircleShape, color = container, contentColor = content, modifier = Modifier.bringIntoViewRequester(inView).height(36.dp)) {
                Row(Modifier.padding(start = 10.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = if (selected) content else scheme.primary, modifier = Modifier.size(16.dp))
                    // What it would add is what tells it from the next one.
                    Text(
                        marked(proposal, suggester.query, typed = SpanStyle(color = content.copy(alpha = 0.65f)), rest = SpanStyle(fontWeight = FontWeight.SemiBold)),
                        style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    )
                }
            }
        }
    }
}

/** [text] with the part that was typed told apart from the rest. */
internal fun marked(text: String, query: String, typed: SpanStyle, rest: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(text)
    val at = if (query.isEmpty()) -1 else text.indexOf(query, ignoreCase = true)
    if (at < 0) return@buildAnnotatedString addStyle(rest, 0, text.length)
    addStyle(rest, 0, at)
    addStyle(typed, at, at + query.length)
    addStyle(rest, at + query.length, text.length)
}

/** Going down the results is being done with the suggestions. */
@Composable
internal fun Modifier.closesSuggestionsOnScroll(suggester: SearchSuggester): Modifier = nestedScroll(
    remember(suggester) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y < 0f && suggester.isVisible) suggester.close()
                return Offset.Zero
            }
        }
    }
)

/** Opens one of the listener's own things from the suggestions, and remembers it like any other result. */
internal fun openLibraryHit(hit: LibraryHit, vm: HomeViewModel, playerViewModel: PlayerViewModel, onNavigate: (String) -> Unit) {
    vm.suggester.close()
    when (hit) {
        is LibraryHit.Artist -> { vm.noteOpenedArtist(hit.user); onNavigate(hit.user.profileNavId) }
        is LibraryHit.Song -> { vm.noteOpenedTrack(hit.track); playerViewModel.playPlaylist(listOf(hit.track), 0) }
        is LibraryHit.Collection -> hit.playlist.searchDestination().let { vm.noteOpenedPlaylist(hit.playlist, it); onNavigate(it) }
    }
}
