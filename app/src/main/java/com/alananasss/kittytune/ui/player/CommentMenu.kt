package com.alananasss.kittytune.ui.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.domain.Comment
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import com.alananasss.kittytune.utils.makeTimeString

/** Everything that can be done with a comment besides liking and answering it, behind the three dots. */
@Composable
internal fun CommentMenu(comment: Comment, viewModel: PlayerViewModel, onDelete: () -> Unit) {
    val rights = viewModel.rightsOver(comment)
    var open by remember { mutableStateOf(false) }
    var asksReport by remember { mutableStateOf(false) }
    var asksBlock by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val copied = stringResource(R.string.comment_copied)
    val reportLabel = stringResource(if (rights.reportDeletes) R.string.comment_report_delete else R.string.comment_report_spam)

    Box {
        Box(Modifier.clip(CircleShape).hapticClickable { open = true }.padding(6.dp)) {
            Icon(Icons.Rounded.MoreHoriz, contentDescription = stringResource(R.string.comment_menu), tint = quiet, modifier = Modifier.size(17.dp))
        }
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            val read = listOfNotNull(
                comment.trackTimestamp?.takeIf { it > 0 }?.let { at ->
                    CommentAction(stringResource(R.string.comment_play_from, makeTimeString(at)), Icons.AutoMirrored.Rounded.PlaylistPlay) {
                        viewModel.playFromComment(at)
                    }
                },
                comment.user?.id?.takeIf { it > 0 }?.let { author ->
                    CommentAction(stringResource(R.string.messages_view_profile), Icons.Rounded.Person) { viewModel.navigateToArtist(author) }
                },
                CommentAction(stringResource(R.string.comment_copy), Icons.Rounded.ContentCopy) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("comment", comment.body))
                    viewModel.emitUiEvent(copied)
                },
            )
            val moderate = buildList {
                if (rights.report) {
                    add(CommentAction(stringResource(R.string.comment_report), Icons.Rounded.Flag) {
                        links.openUri(commentReportUrl(viewModel.currentUserId, comment.id, viewModel.commentPageTrack?.secretToken))
                    })
                    add(CommentAction(reportLabel, Icons.Rounded.Report) { asksReport = true })
                }
                if (rights.block) add(CommentAction(stringResource(R.string.comment_block_user), Icons.Rounded.Block) { asksBlock = true })
            }
            val delete = if (!rights.delete) emptyList()
            else listOf(CommentAction(stringResource(R.string.btn_delete), Icons.Rounded.DeleteOutline, danger = true, onClick = onDelete))
            CommentActionGroups(listOf(read, moderate, delete).filter { it.isNotEmpty() }) { open = false }
        }
    }

    if (asksReport) {
        ConfirmCommentAction(
            icon = Icons.Rounded.Report,
            title = reportLabel,
            text = stringResource(if (rights.reportDeletes) R.string.comment_report_delete_msg else R.string.comment_report_spam_msg),
            action = reportLabel,
            onConfirm = { viewModel.reportComment(comment) },
            onClose = { asksReport = false },
        )
    }
    if (asksBlock) {
        ConfirmCommentAction(
            icon = Icons.Rounded.Block,
            title = stringResource(R.string.comment_block_title, comment.user?.username ?: stringResource(R.string.comment_anonymous)),
            text = stringResource(R.string.comment_block_msg),
            action = stringResource(R.string.comment_block_user),
            onConfirm = { viewModel.setCommentAuthorBlocked(comment, true) },
            onClose = { asksBlock = false },
        )
    }
}

/** One line of the menu; the ones that belong together share a rounded group. */
internal class CommentAction(val text: String, val icon: ImageVector, val danger: Boolean = false, val onClick: () -> Unit)

@Composable
internal fun CommentActionGroups(groups: List<List<CommentAction>>, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    groups.forEachIndexed { index, actions ->
        if (index > 0) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(index, groups.size), containerColor = colors.surfaceContainerHigh) {
            actions.forEachIndexed { row, action ->
                DropdownMenuItem(
                    onClick = hapticAction(HapticKind.UI) { onClose(); action.onClick() },
                    text = { Text(action.text, style = MaterialTheme.typography.labelLarge) },
                    shape = MenuDefaults.itemShape(row, actions.size).shape,
                    leadingIcon = { Icon(action.icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    colors = MenuDefaults.itemColors(
                        textColor = if (action.danger) colors.error else colors.onSurface,
                        leadingIconColor = if (action.danger) colors.error else colors.primary,
                    ),
                )
            }
        }
    }
}

/** Asks before something that others will notice or that cannot be undone. */
@Composable
internal fun ConfirmCommentAction(icon: ImageVector, title: String, text: String, action: String, onConfirm: () -> Unit, onClose: () -> Unit, danger: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.widthIn(max = 380.dp),
        icon = {
            Box(Modifier.size(72.dp).background(if (danger) colors.errorContainer else colors.primaryContainer, MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = if (danger) colors.onErrorContainer else colors.onPrimaryContainer, modifier = Modifier.size(32.dp))
            }
        },
        title = { Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) },
        text = {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = {
            // One above the other: "Report and delete" is long in most languages.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = hapticAction(HapticKind.UI) { onClose(); onConfirm() },
                    shapes = ButtonDefaults.shapes(),
                    colors = if (danger) ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError) else ButtonDefaults.buttonColors(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(action, style = MaterialTheme.typography.titleMedium) }
                FilledTonalButton(
                    onClick = hapticAction(HapticKind.UI) { onClose() },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(stringResource(R.string.btn_cancel), style = MaterialTheme.typography.titleMedium) }
            }
        },
        shape = RoundedCornerShape(32.dp),
        containerColor = colors.surfaceContainerHigh,
    )
}

@Composable
internal fun DeleteCommentDialog(onConfirm: () -> Unit, onClose: () -> Unit) = ConfirmCommentAction(
    icon = Icons.Rounded.DeleteOutline,
    title = stringResource(R.string.dialog_delete_comment_title),
    text = stringResource(R.string.dialog_delete_comment_msg),
    action = stringResource(R.string.btn_delete),
    onConfirm = onConfirm,
    onClose = onClose,
)

/** Why a comment is folded away, or null when it is shown. */
@Composable
internal fun foldedComment(comment: Comment, viewModel: PlayerViewModel): String? = when {
    comment.isDeleted -> stringResource(R.string.comment_deleted)
    comment.id.toString() in viewModel.reportedComments -> stringResource(R.string.comment_reported)
    comment.user?.id in viewModel.blockedUsers -> stringResource(R.string.comment_user_blocked)
    else -> null
}

@Composable
internal fun FoldedComment(reason: String, comment: Comment, viewModel: PlayerViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            reason,
            style = MaterialTheme.typography.bodySmall,
            fontStyle = FontStyle.Italic,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (!comment.isDeleted && comment.user?.id in viewModel.blockedUsers) {
            TextLink(stringResource(R.string.comment_unblock_user)) { viewModel.setCommentAuthorBlocked(comment, false) }
        }
    }
}

/** The rest of a thread, a page at a time. */
@Composable
internal fun MoreReplies(comment: Comment, viewModel: PlayerViewModel) {
    if (comment.repliesCursor == null) return
    if (comment.id in viewModel.loadingReplies) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    } else {
        TextLink(stringResource(R.string.comment_more_replies, comment.repliesLeft.coerceAtLeast(1))) { viewModel.loadMoreReplies(comment) }
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.clip(CircleShape).hapticClickable { onClick() }.padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

