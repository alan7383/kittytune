@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.alananasss.kittytune.ui.messages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.HorizontalDivider
import com.alananasss.kittytune.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.alananasss.kittytune.ui.common.ShimmerHost
import com.alananasss.kittytune.ui.common.ShimmerLine
import com.alananasss.kittytune.ui.common.ShimmerShape
import com.alananasss.kittytune.ui.common.ShimmerTone
import com.alananasss.kittytune.ui.common.shimmerGroupShape
import com.alananasss.kittytune.ui.common.shimmerSubtitleFraction
import com.alananasss.kittytune.ui.common.shimmerTitleFraction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.messages.Conversation
import com.alananasss.kittytune.data.messages.MessagesNotifier
import com.alananasss.kittytune.data.messages.MessagesRepository
import com.alananasss.kittytune.data.messages.messagingAvailable
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.profile.GROUP_GAP
import com.alananasss.kittytune.ui.profile.agoLabel
import com.alananasss.kittytune.ui.profile.artistGroupShape
import com.alananasss.kittytune.ui.profile.artistGutter
import com.alananasss.kittytune.ui.theme.animatePaletteColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class InboxFilter { ALL, UNREAD }

/** Fresh rows replace their old versions; the older pages already loaded stay below them. */
internal fun mergeInboxRefresh(fresh: List<Conversation>, loaded: List<Conversation>): List<Conversation> =
    (fresh + loaded).distinctBy { it.id }

/**
 * Adaptive Messages hub:
 * - On phones / compact & medium screens: shows the inbox list and navigates to [ConversationScreen].
 * - On expanded tablets (>= 840dp): shows a two-pane Master-Detail layout with Inbox on the left and
 *   live Conversation on the right.
 */
@Composable
fun MessagesScreen(
    playerViewModel: PlayerViewModel,
    onOpenConversation: (String) -> Unit,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
    initialTarget: String? = null,
) {
    if (!messagingAvailable(playerViewModel.currentUserId)) {
        MessagesSignedOut(onBack)
        return
    }
    val windowSizeInfo = rememberWindowSizeInfo()
    var selectedTarget by rememberSaveable(initialTarget) { mutableStateOf(initialTarget) }

    if (windowSizeInfo.isExpandedWidth) {
        val scheme = MaterialTheme.colorScheme
        Row(Modifier.fillMaxSize().background(scheme.background)) {
            Box(Modifier.widthIn(min = 320.dp, max = 400.dp).fillMaxHeight()) {
                InboxScreen(
                    playerViewModel = playerViewModel,
                    onOpen = { target -> selectedTarget = target },
                    onBack = onBack,
                    selectedId = selectedTarget,
                    bottomContentPadding = 110.dp,
                )
            }
            VerticalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val active = selectedTarget
                if (active != null) {
                    ConversationScreen(
                        target = active,
                        playerViewModel = playerViewModel,
                        onBack = { selectedTarget = null },
                        onNavigate = onNavigate,
                        showBackButton = false,
                        dockClearance = 88.dp,
                    )
                } else {
                    MessagesEmptyPane()
                }
            }
        }
    } else {
        InboxScreen(
            playerViewModel = playerViewModel,
            onOpen = onOpenConversation,
            onBack = onBack,
        )
    }
}

@Composable
internal fun MessagesEmptyPane() {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        InboxEmpty(stringResource(R.string.messages_empty), stringResource(R.string.messages_start_hint))
    }
}

@Composable
fun InboxScreen(
    playerViewModel: PlayerViewModel,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    selectedId: String? = null,
    bottomContentPadding: Dp = 180.dp,
) {
    val myId = playerViewModel.currentUserId
    if (!messagingAvailable(myId)) {
        MessagesSignedOut(onBack)
        return
    }
    val context = LocalContext.current
    val conversations = remember { mutableStateListOf<Conversation>() }
    var next by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var reloadGeneration by remember { mutableStateOf(0) }
    var pagingGeneration by remember { mutableStateOf(0) }
    var hasOlderPages by remember(myId) { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(InboxFilter.ALL) }
    var showSettings by remember { mutableStateOf(false) }
    val unread by MessagesRepository.unreadCount.collectAsState()
    val scope = rememberCoroutineScope()
    val gutter = artistGutter()
    val isTablet = rememberWindowSizeInfo().isTablet

    suspend fun reload(quiet: Boolean) {
        if (!quiet) {
            loading = true
            pagingGeneration++
        }
        val gen = ++reloadGeneration
        runCatching { MessagesRepository.conversations(myId) }
            .onSuccess { page ->
                if (gen != reloadGeneration) return@onSuccess
                val clean = MessagesRepository.deduplicateConversations(page.items)
                // The refresh in the background only knows the first page: what was scrolled to stays.
                val keepOlder = quiet && (hasOlderPages || loadingMore)
                val rows = if (keepOlder) mergeInboxRefresh(clean, conversations) else clean
                conversations.clear()
                conversations.addAll(rows)
                if (!keepOlder) {
                    next = page.next
                    hasOlderPages = false
                }
                failed = false
            }
            .onFailure {
                if (it is CancellationException) throw it
                if (!quiet && gen == reloadGeneration) failed = true
            }
        if (gen == reloadGeneration) loading = false
        // Counted by SoundCloud: an unread conversation can be past the first page.
        MessagesRepository.refreshUnread()
    }

    LaunchedEffect(myId) {
        reload(quiet = false)
        while (true) {
            delay(20_000)
            reload(quiet = true)
        }
    }

    val shown by remember {
        derivedStateOf {
            visibleInboxConversations(conversations, filter == InboxFilter.UNREAD, query)
        }
    }
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= listState.layoutInfo.totalItemsCount - 4 } == true
        }
    }
    LaunchedEffect(nearEnd, next) {
        val more = next
        if (nearEnd && more != null && !loadingMore) {
            loadingMore = true
            val gen = pagingGeneration
            runCatching { MessagesRepository.conversations(myId, more) }.onSuccess { page ->
                if (gen == pagingGeneration) {
                    val known = conversations.mapTo(HashSet()) { it.id }
                    conversations.addAll(MessagesRepository.deduplicateConversations(page.items).filter { it.id !in known })
                    next = page.next?.takeIf { it != more }
                    hasOlderPages = true
                }
            }
            loadingMore = false
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomContentPadding),
            modifier = Modifier
                .let { if (isTablet && selectedId == null) it.widthIn(max = 840.dp).fillMaxSize() else it.fillMaxSize() }
                .statusBarsPadding(),
        ) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(
                            onClick = hapticAction(HapticKind.UI, onBack),
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.btn_back))
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier.size(48.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Forum, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.messages_title),
                                style = if (isTablet) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (unread > 0) pluralStringResource(R.plurals.messages_unread_count, unread, unread)
                                else stringResource(R.string.messages_all_read),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (unread > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (unread > 0) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalIconButton(
                            onClick = hapticAction(HapticKind.UI) { scope.launch { reload(quiet = false) } },
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.messages_refresh))
                        }
                        Spacer(Modifier.width(6.dp))
                        FilledTonalIconToggleButton(
                            checked = showSettings,
                            onCheckedChange = { showSettings = it },
                            shapes = IconButtonDefaults.toggleableShapes(),
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.messages_settings))
                        }
                    }
                    AnimatedVisibility(visible = showSettings) {
                        MessagesSettingsCard(onOpenProfile = { playerViewModel.navigateToArtist(it) }, modifier = Modifier.padding(top = 12.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.messages_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }, shapes = IconButtonDefaults.shapes()) {
                                    Icon(Icons.Rounded.Close, null)
                                }
                            }
                        },
                        singleLine = true,
                        shape = CircleShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    val allLabel = stringResource(R.string.messages_filter_all)
                    val unreadLabel = stringResource(R.string.messages_filter_unread)
                    ExpressiveConnectedButtonGroup(
                        options = InboxFilter.entries,
                        selectedOption = filter,
                        onOptionSelected = { filter = it },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        labelProvider = { f ->
                            Text(
                                if (f == InboxFilter.ALL) allLabel else unreadLabel,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        },
                    )
                    Spacer(Modifier.height(14.dp))
                }
            }

            when {
                loading && conversations.isEmpty() -> item(key = "loading") {
                    ShimmerHost(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val count = 8
                            val avatarShape = MaterialShapes.Cookie9Sided.toShape()
                            repeat(count) { index ->
                                Surface(
                                    shape = shimmerGroupShape(index, count),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = gutter)
                                        .padding(bottom = GROUP_GAP),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ShimmerShape(
                                            shape = avatarShape,
                                            modifier = Modifier.size(52.dp),
                                            tone = ShimmerTone.OnContainer,
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(7.dp),
                                        ) {
                                            ShimmerLine(
                                                Modifier.fillMaxWidth(shimmerTitleFraction(index) * 0.78f).height(15.dp),
                                                tone = ShimmerTone.OnContainer,
                                            )
                                            ShimmerLine(
                                                Modifier.fillMaxWidth((shimmerSubtitleFraction(index) + 0.34f).coerceAtMost(0.92f)).height(12.dp),
                                                tone = ShimmerTone.OnContainer,
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        ShimmerLine(
                                            Modifier.width(34.dp).height(11.dp),
                                            tone = ShimmerTone.OnContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                failed && conversations.isEmpty() -> item(key = "failed") {
                    InboxEmpty(stringResource(R.string.messages_load_failed), stringResource(R.string.messages_load_failed_sub))
                }
                shown.isEmpty() -> item(key = "empty") {
                    if (query.isNotBlank() || filter == InboxFilter.UNREAD) InboxEmpty(stringResource(R.string.messages_nothing_found), null)
                    else InboxEmpty(stringResource(R.string.messages_empty), stringResource(R.string.messages_empty_sub))
                }
                else -> itemsIndexed(shown, key = { _, c -> "conv:${c.id}" }) { index, conversation ->
                    ConversationRow(
                        conversation = conversation,
                        myId = myId,
                        selected = conversation.id == selectedId,
                        shape = artistGroupShape(index, shown.size),
                        onClick = { onOpen(conversation.id) },
                        modifier = Modifier.padding(horizontal = gutter).padding(bottom = GROUP_GAP),
                    )
                }
            }
            if (loadingMore) item(key = "more") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(36.dp)) }
            }
        }
    }
}

internal fun visibleInboxConversations(
    conversations: List<Conversation>,
    unreadOnly: Boolean,
    query: String,
): List<Conversation> = conversations.asSequence()
    .filter { c ->
        (!unreadOnly || !c.read) &&
            (query.isBlank() || c.other?.username?.contains(query, ignoreCase = true) == true ||
                c.lastMessage?.text?.contains(query, ignoreCase = true) == true)
    }
    .distinctBy { it.id }
    .toList()

@Composable
private fun ConversationRow(
    conversation: Conversation,
    myId: Long,
    selected: Boolean,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val unread = !conversation.read
    val bg = animatePaletteColor(
        selected = selected,
        selectedColor = scheme.secondaryContainer,
        unselectedColor = if (unread) scheme.surfaceContainerHigh else scheme.surfaceContainer,
        animationSpec = tween(120),
        label = "conversationRow",
    )
    val other = conversation.other
    val last = conversation.lastMessage
    val titleColor = if (selected) scheme.onSecondaryContainer else scheme.onSurface
    val subColor = if (selected) scheme.onSecondaryContainer.copy(alpha = 0.8f) else if (unread) scheme.onSurface else scheme.onSurfaceVariant

    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .clickable(onClick = hapticAction(HapticKind.UI, onClick))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            MessageAvatar(other?.avatarUrl, 52.dp)
            if (unread) {
                Box(
                    Modifier.align(Alignment.TopEnd).size(16.dp).clip(CircleShape).background(bg).padding(3.dp).clip(CircleShape).background(scheme.primary)
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    other?.username ?: stringResource(R.string.messages_unknown_user),
                    style = MaterialTheme.typography.titleMedium,
                    color = titleColor,
                    fontWeight = if (unread) FontWeight.Black else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (other?.verified == true) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.Verified, null, tint = scheme.primary, modifier = Modifier.size(16.dp))
                }
            }
            if (last != null) {
                val mine = last.senderId == myId
                val preview = MessagesNotifier.previewOf(last.text, context)
                Text(
                    if (mine) stringResource(R.string.messages_you_prefix, preview) else preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = subColor,
                    fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        agoLabel(last?.sentAtMs?.takeIf { it > 0 })?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelMedium,
                color = if (unread) scheme.primary else subColor,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
internal fun MessageAvatar(url: String?, size: Dp, modifier: Modifier = Modifier) {
    val placeholder = painterResource(R.drawable.ic_default_user_artwork_placeholder_round)
    AsyncImage(
        model = url?.takeUnless { it.isDefaultAvatar() }?.replace("-large.", "-t200x200."),
        contentDescription = null,
        placeholder = placeholder,
        error = placeholder,
        fallback = placeholder,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

@Composable
internal fun MessagesSignedOut(onBack: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        if (onBack != null) {
            FilledTonalIconButton(
                onClick = hapticAction(HapticKind.UI, onBack),
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.btn_back))
            }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            InboxEmpty(stringResource(R.string.messages_signed_out), stringResource(R.string.messages_signed_out_sub))
        }
    }
}

@Composable
private fun InboxEmpty(title: String, subtitle: String?) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(104.dp).clip(MaterialShapes.SoftBurst.toShape()).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Forum, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            )
        }
    }
}
