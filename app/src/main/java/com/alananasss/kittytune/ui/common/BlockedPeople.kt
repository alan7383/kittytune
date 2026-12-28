@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.AccountBlocks
import com.alananasss.kittytune.data.messages.MessageUser
import com.alananasss.kittytune.data.messages.MessagesRepository
import com.alananasss.kittytune.ui.player.ConfirmCommentAction
import com.alananasss.kittytune.ui.messages.MessageAvatar
import com.alananasss.kittytune.ui.profile.GROUP_GAP
import com.alananasss.kittytune.ui.profile.artistGroupShape

/** Asks before blocking somebody on SoundCloud, or before unblocking them when they already are. */
@Composable
internal fun BlockPersonDialog(userId: Long, name: String?, onClose: () -> Unit) {
    val unblock = remember { AccountBlocks.isBlocked(userId) }
    val who = name?.takeIf { it.isNotBlank() } ?: str("comment_anonymous")
    ConfirmCommentAction(
        icon = if (unblock) Icons.Rounded.PersonAdd else Icons.Rounded.Block,
        title = str(if (unblock) "unblock_title" else "comment_block_title", who),
        text = str(if (unblock) "unblock_msg" else "block_msg"),
        action = str(if (unblock) "comment_unblock_user" else "comment_block_user"),
        danger = !unblock,
        onConfirm = { AccountBlocks.set(userId, !unblock) },
        onClose = onClose,
    )
}

/** In place of a blocked person's music on their page. */
@Composable
internal fun BlockedProfileNotice(name: String, onUnblock: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(colors.surfaceContainer).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(88.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(colors.errorContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Block, null, tint = colors.onErrorContainer, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(str("blocked_profile_title", name), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(str("blocked_profile_msg"), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 460.dp))
        Spacer(Modifier.height(20.dp))
        FilledTonalButton(onClick = hapticAction(HapticKind.UI, onUnblock), shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 52.dp)) {
            Text(str("comment_unblock_user"), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** In place of the message field when the other person is blocked. */
@Composable
internal fun BlockedConversationNotice(onUnblock: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.errorContainer).padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Block, null, tint = colors.onErrorContainer)
        Spacer(Modifier.width(12.dp))
        Text(str("messages_blocked"), style = MaterialTheme.typography.bodyMedium, color = colors.onErrorContainer, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Button(
            onClick = hapticAction(HapticKind.UI, onUnblock),
            shapes = ButtonDefaults.shapes(),
            colors = ButtonDefaults.buttonColors(containerColor = colors.onErrorContainer, contentColor = colors.errorContainer),
        ) { Text(str("comment_unblock_user")) }
    }
}

/** Over the first message of somebody this account does not follow and has never answered. */
@Composable
internal fun FirstMessageNotice(name: String, onBlock: () -> Unit, onReport: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.secondaryContainer).padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                str("messages_first_from", name),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = hapticAction(HapticKind.UI, onClose), shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Close, contentDescription = str("btn_close"), tint = colors.onSecondaryContainer, modifier = Modifier.size(20.dp))
            }
        }
        Text(str("messages_first_hint"), style = MaterialTheme.typography.bodyMedium, color = colors.onSecondaryContainer, modifier = Modifier.padding(end = 8.dp))
        Spacer(Modifier.height(12.dp))
        Row(Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val plain = ButtonDefaults.buttonColors(containerColor = colors.surfaceContainerHighest, contentColor = colors.onSurface)
            Button(onClick = hapticAction(HapticKind.UI, onBlock), shapes = ButtonDefaults.shapes(), colors = plain) {
                Icon(Icons.Rounded.Block, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(str("btn_block"), maxLines = 1)
            }
            Button(onClick = hapticAction(HapticKind.UI, onReport), shapes = ButtonDefaults.shapes(), colors = plain) {
                Icon(Icons.Rounded.Flag, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(str("menu_report"), maxLines = 1)
            }
        }
    }
}

private val people = java.util.concurrent.ConcurrentHashMap<Long, MessageUser>()

/** Everybody blocked on this SoundCloud account, each with a way back. */
@Composable
internal fun BlockedAccountsDialog(onOpenProfile: (Long) -> Unit, onClose: () -> Unit) {
    // Somebody unblocked here stays in the list until it is closed, so a slip can be undone.
    val shown = remember { AccountBlocks.ids.toList() }
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(str("blocked_accounts_title"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) },
        text = {
            if (shown.isEmpty()) {
                Text(str("blocked_accounts_empty"), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            } else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
                itemsIndexed(shown, key = { _, id -> id }) { index, id ->
                    val person by produceState(people[id], id) { if (value == null) value = MessagesRepository.user(id)?.also { people[id] = it } }
                    BlockedAccountRow(
                        person?.username ?: "…", person?.avatarUrl, AccountBlocks.isBlocked(id), artistGroupShape(index, shown.size),
                        onOpen = { onClose(); onOpenProfile(id) },
                        onToggle = { AccountBlocks.set(id, !AccountBlocks.isBlocked(id)) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = hapticAction(HapticKind.UI, onClose), shapes = ButtonDefaults.shapes()) { Text(str("btn_close")) } },
    )
}

@Composable
internal fun BlockedAccountRow(name: String, avatarUrl: String?, blocked: Boolean, shape: androidx.compose.ui.graphics.Shape, onOpen: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = onOpen).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MessageAvatar(avatarUrl, 44.dp)
        Spacer(Modifier.width(12.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(onClick = hapticAction(HapticKind.UI, onToggle), shapes = ButtonDefaults.shapes()) { Text(str(if (blocked) "comment_unblock_user" else "btn_block"), maxLines = 1) }
    }
}
