package com.alananasss.kittytune.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.EmojiImage
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import com.alananasss.kittytune.ui.common.hapticAction

/** The emoji of a repost: a tap leaves one, or takes it back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RepostReactionsRow(viewModel: PlayerViewModel, repost: Repost, loaded: RepostEmoji, modifier: Modifier = Modifier) {
    val now = viewModel.repostReactions.of(repost, loaded)
    var showPeople by remember { mutableStateOf(false) }
    RepostEmojiRow(now, onEmoji = { viewModel.toggleRepostReaction(repost, loaded, it) }, onPeople = { showPeople = true }, modifier)
    if (showPeople) KittyModalBottomSheet(onDismissRequest = { showPeople = false }) {
        // Null is every emoji at once.
        var emoji by remember { mutableStateOf<String?>(null) }
        val people by produceState<List<TrackReaction>?>(null, emoji, now) {
            value = null
            value = viewModel.repostReactions.people(repost, emoji).orEmpty()
        }
        RepostPeople(
            now, emoji, { emoji = it }, people, viewModel.currentUserId,
            onRemove = { if (it in now.mine) viewModel.toggleRepostReaction(repost, loaded, it) },
            onProfile = {
                showPeople = false
                viewModel.navigateToPlaylistId = "profile:$it"
            },
        )
    }
}

@Composable
internal fun RepostEmojiRow(now: RepostEmoji, onEmoji: (String) -> Unit, onPeople: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        REACTION_EMOJIS.forEach { emoji ->
            val mine = emoji in now.mine
            val label = stringResource(if (mine) R.string.player_delete_my_reaction else R.string.repost_react_with, emoji)
            FilledTonalButton(
                onClick = hapticAction(HapticKind.UI) { onEmoji(emoji) },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (mine) scheme.primaryContainer else scheme.surfaceContainerHigh,
                    contentColor = if (mine) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.height(36.dp).widthIn(min = 42.dp).semantics { contentDescription = label },
            ) {
                EmojiImage(emoji, 18.dp, contentDescription = null)
                now.counts[emoji]?.let {
                    Text(it.toString(), style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
        if (now.counts.isNotEmpty()) IconButton(onClick = hapticAction(HapticKind.UI, onPeople), modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Groups, contentDescription = stringResource(R.string.player_reactions_title), modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RepostPeople(
    now: RepostEmoji,
    emoji: String?,
    onEmoji: (String?) -> Unit,
    people: List<TrackReaction>?,
    myId: Long,
    onRemove: (String) -> Unit,
    onProfile: (Long) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Text(
            stringResource(R.string.player_reactions_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(emoji == null, onClick = hapticAction(HapticKind.UI) { onEmoji(null) }, label = { Text(stringResource(R.string.messages_filter_all)) })
            shownReactions(now.counts).forEach { option ->
                FilterChip(
                    emoji == option,
                    onClick = hapticAction(HapticKind.UI) { onEmoji(option) },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            EmojiImage(option, 18.dp)
                            now.counts[option]?.let { Text(it.toString()) }
                        }
                    },
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) {
            when {
                people == null -> ContainedLoadingIndicator()
                people.isEmpty() -> if (emoji != null) Text(
                    stringResource(R.string.repost_no_reactions_for_emoji, emoji),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp),
                )
                else -> LazyColumn(Modifier.matchParentSize()) {
                    items(people) { person ->
                        val left = person.emoji ?: emoji
                        Row(
                            Modifier.fillMaxWidth().clickable(onClick = hapticAction(HapticKind.UI) { onProfile(person.userId) }).padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            val nobody = painterResource(R.drawable.ic_default_user_artwork_placeholder_round)
                            AsyncImage(person.avatarUrl, contentDescription = null, error = nobody, fallback = nobody, modifier = Modifier.size(42.dp).clip(CircleShape))
                            Text(
                                person.username,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (left != null) {
                                if (emoji == null) EmojiImage(left, 20.dp)
                                if (myId != 0L && person.userId == myId) IconButton(onClick = hapticAction(HapticKind.UI) { onRemove(left) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.player_delete_my_reaction), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
