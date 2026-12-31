@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.alananasss.kittytune.ui.messages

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.alananasss.kittytune.ui.icons.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.data.messages.MessageUser
import com.alananasss.kittytune.data.messages.MessagesRepository
import com.alananasss.kittytune.data.messages.SendResult
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.profile.artistGroupShape
import com.alananasss.kittytune.ui.share.ShareLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class Recipient(val user: MessageUser, val target: String, val conversation: Boolean)

@Composable
fun SendToOverlay(myId: Long) {
    val item by MessageShare.pending
    item?.let { share ->
        androidx.compose.runtime.key(share, myId) {
            SendToDialog(share, myId) { MessageShare.dismiss(share) }
        }
    }
}

internal fun matchesRecipient(user: MessageUser, query: String): Boolean =
    user.username.contains(query, ignoreCase = true) || user.permalink?.contains(query, ignoreCase = true) == true

internal data class RecipientOutcomes<T>(val sent: List<T>, val refused: List<T>, val failed: List<T>)

internal fun <T> summarizeRecipientOutcomes(results: List<Pair<T, SendResult>>): RecipientOutcomes<T> =
    RecipientOutcomes(
        results.filter { it.second is SendResult.Sent }.map { it.first },
        results.filter { it.second == SendResult.NotAllowed }.map { it.first },
        results.filter { it.second == SendResult.Failed }.map { it.first },
    )

@Composable
private fun SendToDialog(item: ShareInMessage, myId: Long, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val api = remember(context) { RetrofitClient.create(context) }
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val conversations = remember { mutableStateListOf<Recipient>() }
    val found = remember { mutableStateListOf<Recipient>() }
    val picked = remember { mutableStateListOf<Recipient>() }
    var query by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var searching by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }

    var next by remember { mutableStateOf<String?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var sendStatus by remember { mutableStateOf<List<String>>(emptyList()) }

    suspend fun loadRecipients(cursor: String?) {
        loading = true
        loadFailed = false
        try {
            val page = MessagesRepository.conversations(myId, cursor)
            val known = conversations.mapTo(HashSet()) { it.user.id }
            conversations.addAll(page.items.mapNotNull { c ->
                c.other?.takeIf { known.add(it.id) }?.let { Recipient(it, c.id, true) }
            })
            next = page.next?.takeIf { it != cursor }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
        } finally {
            loading = false
        }
    }

    LaunchedEffect(myId) { loadRecipients(null) }

    LaunchedEffect(query) {
        found.clear()
        searching = false
        val name = query.trim().removePrefix("@").trim()
        if (!query.trim().startsWith("@") || name.length < 2) return@LaunchedEffect
        delay(300)
        searching = true
        try {
            val users = api.searchUsers(name, limit = 12).collection
            val known = conversations.associateBy { it.user.id }
            found.addAll(users.filter { it.id != myId }.distinctBy { it.id }.map {
                known[it.id] ?: Recipient(
                    MessageUser(it.id, it.username.orEmpty(), it.avatarUrl, it.permalink, it.verified, it.followersCount),
                    it.id.toString(), false,
                )
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The people already written to can still be searched.
        } finally {
            searching = false
        }
    }

    val filter = query.trim().removePrefix("@").trim()
    val shown = (conversations.filter { matchesRecipient(it.user, filter) } + found).distinctBy { it.user.id }
    val isTablet = rememberWindowSizeInfo().isTablet

    val sheetContent: @Composable (Modifier) -> Unit = { containerMod ->
        Column(containerMod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(scheme.surfaceContainerHigh).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = item.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(52.dp)
                        .clip(if (item.roundArtwork) MaterialShapes.Cookie9Sided.toShape() else RoundedCornerShape(14.dp))
                        .background(scheme.surfaceContainerHighest),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    item.subtitle?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                enabled = !sending,
                placeholder = { Text(stringResource(R.string.messages_send_to_search), maxLines = 1) },
                leadingIcon = { Icon(if (query.startsWith("@")) Icons.Rounded.AlternateEmail else Icons.Rounded.Search, null) },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = scheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            )
            Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = if (isTablet) 300.dp else 250.dp)) {
                when {
                    loading && conversations.isEmpty() -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(40.dp)) }
                    shown.isEmpty() && !searching && next == null && !loadFailed -> Text(
                        stringResource(if (query.startsWith("@")) R.string.messages_send_to_nobody else R.string.messages_send_to_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                    else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        itemsIndexed(shown, key = { _, r -> "recipient:${r.user.id}" }) { index, r ->
                            val selected = picked.any { it.user.id == r.user.id }
                            val firstNew = !r.conversation && (index == 0 || shown[index - 1].conversation)
                            if (firstNew) {
                                Text(
                                    stringResource(R.string.messages_send_to_new),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.primary,
                                    modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 4.dp),
                                )
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(artistGroupShape(index, shown.size, outer = 18.dp))
                                    .background(if (selected) scheme.secondaryContainer else scheme.surfaceContainer)
                                    .clickable(enabled = !sending, onClick = hapticAction(HapticKind.UI) {
                                        if (selected) picked.removeAll { it.user.id == r.user.id } else picked.add(r)
                                    })
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MessageAvatar(r.user.avatarUrl, 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(r.user.username, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    r.user.permalink?.let { Text("@$it", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1) }
                                }
                                Box(
                                    Modifier.size(26.dp).clip(CircleShape).background(if (selected) scheme.primary else scheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.Center,
                                ) { if (selected) Icon(Icons.Rounded.Check, null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp)) }
                            }
                        }
                        if (next != null || loadFailed) item(key = "more_conversations") {
                            TextButton(
                                onClick = hapticAction(HapticKind.UI) {
                                    val cursor = next
                                    loading = true
                                    scope.launch { loadRecipients(cursor) }
                                },
                                enabled = !loading && !sending,
                                shapes = ButtonDefaults.shapes(),
                            ) { Text(stringResource(if (loadFailed) R.string.btn_retry else R.string.messages_more_conversations)) }
                        }
                        if (searching || loading) item(key = "searching") {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                enabled = !sending,
                placeholder = { Text(stringResource(R.string.messages_send_to_note), maxLines = 1) },
                maxLines = 3,
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = scheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            )
            sendStatus.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    enabled = !sending,
                    onClick = hapticAction(HapticKind.UI) {
                        onDismiss()
                        ShareLink.request(context, item.shareable, item.link, copy = true)
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Rounded.Link, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.artist_share_copy_link), maxLines = 1)
                }
                Button(
                    onClick = hapticAction(HapticKind.UI) {
                        sending = true
                        val recipients = picked.toList()
                        val text = listOf(note.trim(), item.link).filter { it.isNotEmpty() }.joinToString("\n")
                        scope.launch {
                            try {
                                val outcome = summarizeRecipientOutcomes(recipients.map { r -> r to MessagesRepository.send(r.target, text) })
                                // Whoever got it is no longer picked, so trying again reaches only the others.
                                val sentIds = outcome.sent.mapTo(HashSet()) { it.user.id }
                                picked.removeAll { it.user.id in sentIds }
                                fun names(group: List<Recipient>) = group.joinToString(", ") {
                                    it.user.username.ifBlank { it.user.permalink ?: it.user.id.toString() }
                                }
                                sendStatus = buildList {
                                    if (outcome.sent.isNotEmpty()) add(context.getString(R.string.messages_sent_to, names(outcome.sent)))
                                    if (outcome.refused.isNotEmpty()) add(context.getString(R.string.messages_not_allowed, names(outcome.refused)))
                                    if (outcome.failed.isNotEmpty()) add(context.getString(R.string.messages_send_failed_to, names(outcome.failed)))
                                }
                                if (outcome.sent.size == recipients.size) {
                                    Toaster.show(context.getString(R.string.messages_sent_to, names(outcome.sent)))
                                    onDismiss()
                                }
                            } finally {
                                sending = false
                            }
                        }
                    },
                    enabled = picked.isNotEmpty() && !sending,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    if (sending) {
                        LoadingIndicator(Modifier.size(24.dp), color = scheme.onPrimary)
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.Send, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (picked.size > 1) stringResource(R.string.messages_send_to_count, picked.size)
                            else stringResource(R.string.chat_send),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    if (isTablet) {
        AlertDialog(
            onDismissRequest = { if (!sending) onDismiss() },
            title = { Text(stringResource(R.string.messages_send_to_title), fontWeight = FontWeight.Black) },
            text = { sheetContent(Modifier.widthIn(min = 380.dp, max = 460.dp)) },
            confirmButton = {
                TextButton(onClick = { if (!sending) onDismiss() }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.btn_close))
                }
            },
        )
    } else {
        KittyModalBottomSheet(
            onDismissRequest = { if (!sending) onDismiss() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = scheme.surfaceContainerLow,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text(stringResource(R.string.messages_send_to_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(14.dp))
                sheetContent(Modifier.fillMaxWidth())
            }
        }
    }
}
