@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.alananasss.kittytune.ui.messages

import com.alananasss.kittytune.data.messages.MessageDrafts
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Block
import com.alananasss.kittytune.ui.player.reportUrl
import com.alananasss.kittytune.ui.player.CommentActionGroups
import com.alananasss.kittytune.ui.player.CommentAction
import com.alananasss.kittytune.ui.common.FirstMessageNotice
import com.alananasss.kittytune.ui.common.BlockedConversationNotice
import com.alananasss.kittytune.ui.common.BlockPersonDialog
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.AccountBlocks
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import com.alananasss.kittytune.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.data.messages.ChatMessage
import com.alananasss.kittytune.data.messages.MessageAttachment
import com.alananasss.kittytune.data.messages.MessagePart
import com.alananasss.kittytune.data.messages.MessageUser
import com.alananasss.kittytune.data.messages.MessagesNotifier
import com.alananasss.kittytune.data.messages.MessagesRepository
import com.alananasss.kittytune.data.messages.SendResult
import com.alananasss.kittytune.data.messages.messagingAvailable
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.PlayingBars
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.profile.artistGutter
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import com.alananasss.kittytune.utils.LocaleUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal sealed interface ChatEntry {
    val key: String
    data class Bubble(val message: ChatMessage, val mine: Boolean, val joinedAbove: Boolean, val joinedBelow: Boolean) : ChatEntry {
        override val key get() = message.urn
    }
    data class Day(val label: String, override val key: String) : ChatEntry
}

private const val GROUP_WINDOW_MS = 5 * 60_000L

@Composable
fun ConversationScreen(
    target: String,
    playerViewModel: PlayerViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
    showBackButton: Boolean = true,
    dockClearance: Dp = 0.dp,
) {
    val myId = playerViewModel.currentUserId
    if (!messagingAvailable(myId)) {
        MessagesSignedOut(if (showBackButton) onBack else null)
        return
    }
    val context = LocalContext.current
    val otherId = remember(target, myId) {
        if (':' in target) target.split(':').mapNotNull { it.toLongOrNull() }.firstOrNull { it != myId } else target.toLongOrNull()
    }
    val messages = remember(target) { mutableStateListOf<ChatMessage>() }
    var next by remember(target) { mutableStateOf<String?>(null) }
    var loading by remember(target) { mutableStateOf(true) }
    var loadingOlder by remember(target) { mutableStateOf(false) }
    var other by remember(target) { mutableStateOf<MessageUser?>(null) }
    var canSend by remember(target) { mutableStateOf<Boolean?>(null) }
    val draftKey = otherId?.toString() ?: target
    var draft by remember(target) { mutableStateOf(MessageDrafts.read(myId, draftKey)) }
    // Kept a moment after the last key, so closing the app loses nothing, and at once on leaving.
    LaunchedEffect(target, draft) {
        delay(500)
        MessageDrafts.keep(myId, draftKey, draft)
    }
    DisposableEffect(target) { onDispose { MessageDrafts.keep(myId, draftKey, draft) } }
    var expandedTimeUrn by remember(target) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val gutter = artistGutter()
    val conversationId by remember(target) {
        derivedStateOf { messages.firstOrNull { it.conversationId != null }?.conversationId ?: target.takeIf { ':' in it } }
    }

    DisposableEffect(otherId, target) {
        MessagesNotifier.openConversation.value = otherId?.toString() ?: target
        onDispose { MessagesNotifier.openConversation.value = null }
    }

    fun merge(newest: List<ChatMessage>) {
        val known = messages.mapTo(HashSet()) { it.urn }
        val fresh = MessagesRepository.deduplicateMessages(newest).filter { it.urn !in known }
        if (fresh.isEmpty()) return
        // A bubble still being sent is replaced by its own answer, not by any message with the same words.
        messages.addAll(0, fresh)
        messages.sortByDescending { it.sentAtMs }
    }

    val blocked = AccountBlocks.isBlocked(otherId)
    var askBlock by remember(target) { mutableStateOf(false) }
    if (askBlock && otherId != null) BlockPersonDialog(otherId, other?.username) { askBlock = false }
    val links = LocalUriHandler.current
    val report = { if (otherId != null) links.openUri(reportUrl(myId, "soundcloud:users:$otherId")) }
    // Asked again after unblocking: SoundCloud answers no while they are blocked.
    LaunchedEffect(otherId, blocked) {
        if (otherId != null && !blocked) canSend = MessagesRepository.canSend(otherId)
    }

    LaunchedEffect(target) {
        otherId?.let { id ->
            launch { other = MessagesRepository.user(id) }
        }
        var opened = false
        var lastMarkedRead: String? = null
        while (true) {
            try {
                if (opened) {
                    merge(MessagesRepository.messagesSince(target, messages.mapTo(HashSet()) { it.urn }))
                } else {
                    // Also after a failed opening: only the first page says where the older messages start.
                    val page = MessagesRepository.messages(target)
                    merge(page.items)
                    next = page.next
                    opened = true
                }
                val latest = messages.firstOrNull { !it.pending && !it.failed }?.urn
                val id = conversationId
                if (latest != null && id != null && latest != lastMarkedRead && MessagesRepository.markRead(id)) lastMarkedRead = latest
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Asked again below.
            }
            loading = false
            delay(8_000)
        }
    }

    // Null until the library has answered, so the notice never flashes for somebody who is followed.
    val followed by produceState<Boolean?>(null, otherId) { value = otherId?.let { DownloadManager.isArtistSaved(it) } }
    var firstMessageSeen by remember(target) { mutableStateOf(target in dismissedFirstMessages) }
    val firstMessage by remember(target, myId) { derivedStateOf { next == null && isFirstMessage(messages, myId) } }

    val nearTop by remember {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= listState.layoutInfo.totalItemsCount - 3 } == true
        }
    }
    LaunchedEffect(nearTop, next) {
        val more = next
        if (nearTop && more != null && !loadingOlder) {
            loadingOlder = true
            runCatching { MessagesRepository.messages(target, more) }.onSuccess { page ->
                val known = messages.mapTo(HashSet()) { it.urn }
                messages.addAll(MessagesRepository.deduplicateMessages(page.items).filter { it.urn !in known })
                next = page.next?.takeIf { it != more }
            }
            loadingOlder = false
        }
    }

    fun send(text: String, replacing: ChatMessage? = null) {
        val words = text.trim()
        if (words.isEmpty()) return
        replacing?.let { r -> messages.removeAll { it.urn == r.urn } }
        val standIn = ChatMessage("pending:${System.nanoTime()}", words, conversationId, myId, System.currentTimeMillis(), pending = true)
        messages.add(0, standIn)
        scope.launch {
            listState.animateScrollToItem(0)
            when (val result = MessagesRepository.send(otherId?.toString() ?: target, words)) {
                is SendResult.Sent -> {
                    val sentUrn = result.urn
                    if (sentUrn != null) {
                        messages.removeAll { it.urn == sentUrn && it.urn != standIn.urn }
                    }
                    val i = messages.indexOfFirst { it.urn == standIn.urn }
                    if (i >= 0) messages[i] = standIn.copy(urn = sentUrn ?: standIn.urn, pending = sentUrn == null)
                    if (sentUrn == null) {
                        messages.removeAll { it.urn == standIn.urn }
                        runCatching { MessagesRepository.messages(target) }.onSuccess { merge(it.items) }
                    }
                }
                SendResult.NotAllowed -> {
                    canSend = false
                    val i = messages.indexOfFirst { it.urn == standIn.urn }
                    if (i >= 0) messages[i] = standIn.copy(pending = false, failed = true)
                }
                SendResult.Failed -> {
                    val i = messages.indexOfFirst { it.urn == standIn.urn }
                    if (i >= 0) messages[i] = standIn.copy(pending = false, failed = true)
                }
            }
        }
    }

    val entries by remember(target, context) { derivedStateOf { buildEntries(messages, myId, context) } }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val effectiveDockClearance = if (imeBottom > 0) 0.dp else dockClearance

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        ConversationHeader(
            other = other,
            showBack = showBackButton,
            onBack = onBack,
            blocked = blocked,
            onBlock = { askBlock = true },
            onReport = report,
            onProfile = { other?.let { onNavigate(it.profileNavId) } },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(56.dp)) }
                messages.isEmpty() -> ConversationStart(other)
                else -> LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    contentPadding = PaddingValues(horizontal = gutter, vertical = 16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(entries, key = { it.key }) { entry ->
                        when (entry) {
                            is ChatEntry.Day -> DayPill(entry.label)
                            is ChatEntry.Bubble -> MessageGroupMember(
                                entry = entry,
                                other = other,
                                playerViewModel = playerViewModel,
                                expandedTime = expandedTimeUrn == entry.message.urn,
                                onToggleTime = {
                                    expandedTimeUrn = if (expandedTimeUrn == entry.message.urn) null else entry.message.urn
                                },
                                onNavigate = onNavigate,
                                onRetry = { send(it.text, replacing = it) },
                            )
                        }
                    }
                    if (loadingOlder) item(key = "older") {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(32.dp)) }
                    }
                }
            }
        }
        if (firstMessage && !blocked && followed == false && !firstMessageSeen) {
            FirstMessageNotice(
                other?.username ?: stringResource(R.string.messages_unknown_user),
                onBlock = { askBlock = true },
                onReport = report,
                onClose = { dismissedFirstMessages += target; firstMessageSeen = true },
                modifier = Modifier.padding(horizontal = gutter, vertical = 8.dp),
            )
        }
        val composerInsetMod = if (effectiveDockClearance > 0.dp) {
            Modifier.padding(bottom = effectiveDockClearance).imePadding()
        } else {
            Modifier.imePadding().navigationBarsPadding()
        }
        Box(composerInsetMod) {
            if (blocked) {
                BlockedConversationNotice(onUnblock = { askBlock = true }, modifier = Modifier.padding(gutter))
            } else if (canSend == false) {
                NotAllowedNotice(other)
            } else {
                Composer(
                    draft = draft,
                    onDraft = { draft = it },
                    onSend = {
                    send(draft)
                    draft = ""
                    MessageDrafts.keep(myId, draftKey, "")
                },
                    onShareNowPlaying = {
                        val link = playerViewModel.currentTrack?.permalinkUrl
                        if (!link.isNullOrBlank()) draft = if (draft.isBlank()) link else "${draft.trimEnd()} $link"
                    },
                    canShareNowPlaying = !playerViewModel.currentTrack?.permalinkUrl.isNullOrBlank(),
                )
            }
        }
    }
}

/** Conversations whose first-message notice was closed, until the app is closed. */
private val dismissedFirstMessages = HashSet<String>()

/** They wrote, and this account has never answered. */
internal fun isFirstMessage(messages: List<ChatMessage>, myId: Long): Boolean = messages.isNotEmpty() && messages.none { it.senderId == myId }

private fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

private fun dayLabel(day: LocalDate, context: Context): String {
    val loc = runCatching { LocaleUtils.updateBaseContextLocale(context) }.getOrDefault(context)
    val locale = LocaleUtils.getLocale(context)
    val today = LocalDate.now()
    return when (day) {
        today -> loc.getString(R.string.messages_today)
        today.minusDays(1) -> loc.getString(R.string.messages_yesterday)
        else -> day.format(
            DateTimeFormatter.ofPattern(
                if (day.year == today.year) "EEEE d MMMM" else "d MMMM yyyy",
                locale,
            )
        ).replaceFirstChar { it.titlecase(locale) }
    }
}

private fun buildEntries(messages: List<ChatMessage>, myId: Long, context: Context): List<ChatEntry> {
    val deduped = MessagesRepository.deduplicateMessages(messages)
    val out = ArrayList<ChatEntry>(deduped.size + 8)
    val seenDays = HashSet<LocalDate>()
    deduped.forEachIndexed { i, m ->
        val newer = deduped.getOrNull(i - 1)
        val older = deduped.getOrNull(i + 1)
        fun together(a: ChatMessage?, b: ChatMessage) = a != null && a.senderId == b.senderId &&
            kotlin.math.abs(a.sentAtMs - b.sentAtMs) < GROUP_WINDOW_MS && dayOf(a.sentAtMs) == dayOf(b.sentAtMs)
        out += ChatEntry.Bubble(m, m.senderId == myId, joinedAbove = together(older, m), joinedBelow = together(newer, m))
        if (m.sentAtMs > 0 && (older == null || dayOf(older.sentAtMs) != dayOf(m.sentAtMs))) {
            val day = dayOf(m.sentAtMs)
            if (seenDays.add(day)) out += ChatEntry.Day(dayLabel(day, context), "day:$day")
        }
    }
    return out
}

@Composable
internal fun ConversationHeader(
    other: MessageUser?,
    showBack: Boolean,
    onBack: () -> Unit,
    blocked: Boolean,
    onBlock: () -> Unit,
    onReport: () -> Unit,
    onProfile: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val locale = remember(context) { LocaleUtils.getLocale(context) }
    val fmt = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = (artistGutter() - 6.dp).coerceAtLeast(8.dp), vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            FilledTonalIconButton(
                onClick = hapticAction(HapticKind.UI, onBack),
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = scheme.surfaceVariant.copy(alpha = 0.6f),
                    contentColor = scheme.onSurfaceVariant,
                ),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.btn_back))
            }
            Spacer(Modifier.width(4.dp))
        }
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).clickable(enabled = other != null, onClick = hapticAction(HapticKind.UI, onProfile)).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MessageAvatar(other?.avatarUrl, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        other?.username ?: " ",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (other?.verified == true) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Rounded.Verified, null, tint = scheme.primary, modifier = Modifier.size(18.dp))
                    }
                }
                other?.let {
                    Text(
                        listOfNotNull(
                            it.permalink?.let { p -> "@$p" },
                            it.followersCount.takeIf { c -> c > 0 }?.let { c -> pluralStringResource(R.plurals.home_followers_count, c, fmt.format(c)) },
                        ).joinToString("  ·  "),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (other != null) {
            FilledTonalIconButton(onClick = hapticAction(HapticKind.UI, onProfile), shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(R.string.messages_view_profile))
            }
            Box {
                FilledTonalIconButton(onClick = hapticAction(HapticKind.UI) { menuOpen = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.messages_more))
                }
                DropdownMenuPopup(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    CommentActionGroups(
                        listOf(
                            listOf(
                                CommentAction(stringResource(if (blocked) R.string.comment_unblock_user else R.string.comment_block_user), if (blocked) Icons.Rounded.PersonAdd else Icons.Rounded.Block, danger = !blocked, onClick = onBlock),
                                CommentAction(stringResource(R.string.menu_report), Icons.Rounded.Flag, onClick = onReport),
                            )
                        )
                    ) { menuOpen = false }
                }
            }
        }
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))
}

@Composable
private fun DayPill(label: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

private fun bubbleShape(mine: Boolean, joinedAbove: Boolean, joinedBelow: Boolean): Shape {
    val big = 22.dp
    val small = 6.dp
    val top = if (joinedAbove) small else big
    val bottom = if (joinedBelow) small else big
    return if (mine) RoundedCornerShape(topStart = big, topEnd = top, bottomEnd = bottom, bottomStart = big)
    else RoundedCornerShape(topStart = top, topEnd = big, bottomEnd = big, bottomStart = bottom)
}

@Composable
private fun MessageGroupMember(
    entry: ChatEntry.Bubble,
    other: MessageUser?,
    playerViewModel: PlayerViewModel,
    expandedTime: Boolean,
    onToggleTime: () -> Unit,
    onNavigate: (String) -> Unit,
    onRetry: (ChatMessage) -> Unit,
) {
    val m = entry.message
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isTablet = rememberWindowSizeInfo().isTablet
    val parts = remember(m.text) { MessagesRepository.parts(m.text) }
    val maxBubbleWidth = if (isTablet) 520.dp else 300.dp

    Row(
        Modifier.fillMaxWidth().padding(top = if (entry.joinedAbove) 2.dp else 10.dp),
        horizontalArrangement = if (entry.mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!entry.mine) {
            Box(Modifier.width(42.dp)) {
                if (!entry.joinedBelow) MessageAvatar(other?.avatarUrl, 34.dp)
            }
        }
        Column(
            Modifier.widthIn(max = maxBubbleWidth).weight(1f, fill = false),
            horizontalAlignment = if (entry.mine) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            parts.forEachIndexed { i, part ->
                val above = entry.joinedAbove || i > 0
                val below = entry.joinedBelow || i < parts.lastIndex
                when (part) {
                    is MessagePart.Words -> Text(
                        part.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (entry.mine) scheme.onPrimary else scheme.onSurface,
                        modifier = Modifier
                            .clip(bubbleShape(entry.mine, above, below))
                            .background(if (entry.mine) scheme.primary else scheme.surfaceContainerHigh)
                            .combinedClickable(
                                onClick = onToggleTime,
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("message", part.text))
                                    Toaster.show(part.text.take(48))
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                    is MessagePart.SoundCloudLink -> AttachmentCard(
                        url = part.url,
                        mine = entry.mine,
                        shape = bubbleShape(entry.mine, above, below),
                        playerViewModel = playerViewModel,
                        onNavigate = onNavigate,
                    )
                }
            }
            val time = remember(m.sentAtMs) {
                if (m.sentAtMs > 0) Instant.ofEpochMilli(m.sentAtMs).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())) else ""
            }
            when {
                m.failed -> Row(
                    Modifier.clip(CircleShape).clickable(onClick = hapticAction(HapticKind.UI) { onRetry(m) }).padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = scheme.error, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.messages_not_sent_retry), style = MaterialTheme.typography.labelSmall, color = scheme.error, fontWeight = FontWeight.SemiBold)
                }
                m.pending -> Text(stringResource(R.string.messages_sending), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
                !entry.joinedBelow || expandedTime -> if (time.isNotEmpty()) {
                    Text(time, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun AttachmentCard(
    url: String,
    mine: Boolean,
    shape: Shape,
    playerViewModel: PlayerViewModel,
    onNavigate: (String) -> Unit,
) {
    val attachment by produceState(MessagesRepository.cachedAttachment(url), url) {
        if (value == null) value = MessagesRepository.attachment(url)
    }
    val scheme = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val bg = if (mine) scheme.primaryContainer else scheme.surfaceContainerHigh
    val onBg = if (mine) scheme.onPrimaryContainer else scheme.onSurface
    val a = attachment
    if (a == null) {
        Text(
            url,
            style = MaterialTheme.typography.bodyLarge,
            color = if (mine) scheme.onPrimary else scheme.primary,
            textDecoration = TextDecoration.Underline,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(shape)
                .background(if (mine) scheme.primary else scheme.surfaceContainerHigh)
                .clickable { runCatching { uri.openUri(if (url.startsWith("http")) url else "https://$url") } }
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
        return
    }
    val open: () -> Unit = {
        when (a) {
            is MessageAttachment.Song -> playerViewModel.playPlaylist(listOf(a.track), 0)
            is MessageAttachment.Set -> onNavigate(a.playlist.id.toString())
            is MessageAttachment.Person -> onNavigate(a.user.profileNavId)
        }
    }
    val showMenu: (() -> Unit)? = when (a) {
        is MessageAttachment.Song -> { { playerViewModel.showTrackOptions(a.track) } }
        is MessageAttachment.Set -> { { playerViewModel.showPlaylistOptions(a.playlist) } }
        is MessageAttachment.Person -> null
    }

    Row(
        Modifier
            .widthIn(min = 240.dp, max = if (rememberWindowSizeInfo().isTablet) 360.dp else 300.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(),
                onClick = hapticAction(HapticKind.UI, open),
                onLongClick = showMenu?.let { menu ->
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menu()
                    }
                },
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (art, artShape) = when (a) {
            is MessageAttachment.Song -> a.track.fullResArtwork to RoundedCornerShape(14.dp)
            is MessageAttachment.Set -> (a.playlist.usableArtwork ?: a.playlist.artworkUrl?.replace("large", "t500x500")) to RoundedCornerShape(14.dp)
            is MessageAttachment.Person -> a.user.avatarUrl?.replace("-large.", "-t200x200.") to MaterialShapes.Cookie9Sided.toShape()
        }
        AsyncImage(
            model = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(60.dp).clip(artShape).background(scheme.surfaceContainerHighest),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val (kindIcon, kind) = when (a) {
                is MessageAttachment.Song -> Icons.Rounded.MusicNote to stringResource(R.string.messages_kind_track)
                is MessageAttachment.Set -> Icons.Rounded.QueueMusic to stringResource(R.string.messages_kind_playlist)
                is MessageAttachment.Person -> Icons.Rounded.Verified to stringResource(R.string.messages_kind_profile)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(kindIcon, null, tint = onBg.copy(alpha = 0.7f), modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(kind.uppercase(Locale.getDefault()), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = onBg.copy(alpha = 0.7f))
            }
            Text(
                when (a) {
                    is MessageAttachment.Song -> a.track.title.orEmpty()
                    is MessageAttachment.Set -> a.playlist.title.orEmpty()
                    is MessageAttachment.Person -> a.user.username.orEmpty()
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = onBg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val subText = when (a) {
                is MessageAttachment.Song -> a.track.user?.username.orEmpty()
                is MessageAttachment.Set -> listOfNotNull(
                    a.playlist.user?.username,
                    a.playlist.trackCount?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.playlist_num_tracks, it, it) },
                ).joinToString(" · ")
                is MessageAttachment.Person -> pluralStringResource(
                    R.plurals.home_followers_count,
                    a.user.followersCount,
                    NumberFormat.getIntegerInstance(Locale.getDefault()).format(a.user.followersCount),
                )
            }
            Text(
                subText,
                style = MaterialTheme.typography.bodySmall,
                color = onBg.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (a is MessageAttachment.Song) {
            val playing = playerViewModel.isPlaying && playerViewModel.uiCurrentTrack?.id == a.track.id
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(40.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(scheme.primary).clickable(onClick = hapticAction(HapticKind.UI, open)),
                contentAlignment = Alignment.Center,
            ) {
                if (playing) PlayingBars(true, Modifier.size(18.dp), color = scheme.onPrimary)
                else Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_play), tint = scheme.onPrimary, modifier = Modifier.size(22.dp))
            }
        } else if (showMenu != null) {
            IconButton(onClick = hapticAction(HapticKind.UI, showMenu), shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.btn_options), tint = onBg.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun Composer(
    draft: String,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    onShareNowPlaying: () -> Unit,
    canShareNowPlaying: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val canSend = draft.isNotBlank()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = artistGutter(), vertical = 10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(scheme.surfaceContainerHigh).padding(start = 6.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = hapticAction(HapticKind.UI, onShareNowPlaying), enabled = canShareNowPlaying, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.MusicNote, contentDescription = stringResource(R.string.messages_share_now_playing))
            }
            Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                if (draft.isEmpty()) Text(stringResource(R.string.chat_hint), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                BasicTextField(
                    value = draft,
                    onValueChange = onDraft,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        val sendBg = animatePaletteColor(
            selected = canSend,
            selectedColor = scheme.primary,
            unselectedColor = scheme.surfaceContainerHighest,
            animationSpec = tween(150),
            label = "sendButton",
        )
        Box(
            Modifier.size(52.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(sendBg).clickable(enabled = canSend, onClick = hapticAction(HapticKind.UI, onSend)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.Send,
                contentDescription = stringResource(R.string.chat_send),
                tint = if (canSend) scheme.onPrimary else scheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun NotAllowedNotice(other: MessageUser?) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(artistGutter()).clip(RoundedCornerShape(24.dp)).background(scheme.errorContainer).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Lock, null, tint = scheme.onErrorContainer)
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.messages_not_allowed, other?.username ?: stringResource(R.string.messages_unknown_user)),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onErrorContainer,
        )
    }
}

@Composable
private fun ConversationStart(other: MessageUser?) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        MessageAvatar(other?.avatarUrl, 112.dp)
        Spacer(Modifier.height(16.dp))
        Text(other?.username.orEmpty(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.messages_start_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
