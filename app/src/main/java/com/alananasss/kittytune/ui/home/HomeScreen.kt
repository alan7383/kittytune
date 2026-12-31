package com.alananasss.kittytune.ui.home

import android.net.Uri
import androidx.activity.compose.BackHandler
import com.alananasss.kittytune.ui.player.PlaybackContext
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontStyle
import com.alananasss.kittytune.domain.CaptionedRepostItem
import com.alananasss.kittytune.ui.library.getRelativeTime
import java.text.SimpleDateFormat
import java.util.Locale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.util.lerp
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.isGeneratedMixHistory
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.LikeRepository
import com.alananasss.kittytune.data.SearchCategory
import com.alananasss.kittytune.data.search.TrackVerification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import com.alananasss.kittytune.data.local.HistoryItem
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.TopResult
import com.alananasss.kittytune.domain.TopResultRanker
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.ui.common.ArtistCircleShimmer
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.RegisterLandscapeScrollable
import com.alananasss.kittytune.ui.common.ShimmerBox
import com.alananasss.kittytune.ui.common.ShimmerCircle
import com.alananasss.kittytune.ui.common.ShimmerHost
import com.alananasss.kittytune.ui.common.ShimmerLine
import com.alananasss.kittytune.ui.common.ShimmerPill
import com.alananasss.kittytune.ui.common.ShimmerShape
import com.alananasss.kittytune.ui.common.ShimmerShelfHeader
import com.alananasss.kittytune.ui.common.ShimmerTone
import com.alananasss.kittytune.ui.common.SquareCardShimmer
import com.alananasss.kittytune.ui.common.TrackListItemShimmer
import com.alananasss.kittytune.ui.common.shimmerCardTitleFraction
import com.alananasss.kittytune.ui.common.shimmerSubtitleFraction
import com.alananasss.kittytune.ui.common.shimmerTitleFraction
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import com.alananasss.kittytune.ui.common.moveCaretWithArrowKeys
import com.alananasss.kittytune.ui.common.rememberAppHaptics
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.library.DynamicPlaylistCard
import com.alananasss.kittytune.ui.library.TrackListItem
import com.alananasss.kittytune.ui.player.PlayerViewModel
import com.alananasss.kittytune.ui.profile.ArtistAvatar
import com.alananasss.kittytune.ui.profile.ArtistRelease
import com.alananasss.kittytune.ui.profile.ArtistReleaseStrip
import com.alananasss.kittytune.ui.profile.SquareCard
import com.alananasss.kittytune.ui.profile.openArtistRelease
import com.alananasss.kittytune.ui.profile.showArtistReleaseOptions
import com.alananasss.kittytune.ui.profile.rememberVisibleArtistReleases
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.absoluteValue
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.drawBehind
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest


@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    playerViewModel: PlayerViewModel,
    homeViewModel: HomeViewModel,
    onNavigate: (String) -> Unit
) {
    val history by homeViewModel.historyFlow.collectAsState(initial = emptyList())
    val haptics = rememberAppHaptics()
    val userProfile = homeViewModel.userProfile
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val searchFieldState = rememberSaveable(saver = TextFieldState.Saver) { TextFieldState() }
    val searchFieldInteractions = remember { MutableInteractionSource() }
    val isSearchFieldFocused by searchFieldInteractions.collectIsFocusedAsState()

    val homeClips by com.alananasss.kittytune.data.artist.ArtistClips.homeClips.collectAsState()
    val likes by com.alananasss.kittytune.data.LikeRepository.likedTracks.collectAsState()

    val clipArtists = remember(likes) { com.alananasss.kittytune.data.artist.ArtistClips.homeClipArtists(likes) }
    LaunchedEffect(clipArtists) {
        com.alananasss.kittytune.data.artist.ArtistClips.loadHomeClips(likes)
    }

    val isKeyboardOpen = WindowInsets.isImeVisible

    // When the full player expands, the search field must not keep the IME open underneath it.
    LaunchedEffect(playerViewModel.isPlayerExpanded) {
        if (playerViewModel.isPlayerExpanded) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    LaunchedEffect(Unit) {
        homeViewModel.navigateTo.collect { route ->
            onNavigate(route)
            homeViewModel.clearSearch()
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(Unit) {
        homeViewModel.playTrack.collect { track ->
            playerViewModel.playPlaylist(listOf(track), 0)
            homeViewModel.clearSearch()
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(playerViewModel.isPlayerExpanded) {
        if (playerViewModel.isPlayerExpanded) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    LaunchedEffect(homeViewModel.isSearching, homeViewModel.searchTrigger) {
        if (homeViewModel.isSearching) {
            if (!playerViewModel.isPlayerExpanded) {
                delay(400)
                try {
                    if (!playerViewModel.isPlayerExpanded) {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        } else {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    LaunchedEffect(searchFieldState) {
        snapshotFlow { searchFieldState.text.toString() }
            .distinctUntilChanged()
            .collect { text ->
                if (text != homeViewModel.searchQuery) {
                    homeViewModel.onSearchQueryChanged(text)
                }
            }
    }

    LaunchedEffect(homeViewModel.searchQuery) {
        val query = homeViewModel.searchQuery
        val current = searchFieldState.text.toString()
        if (current == query) return@LaunchedEffect
        // The field is the source of truth for what was typed. Writing an older
        // value back over it aborts the keyboard's composition, and the characters
        // typed since are lost — which is how a typed title turned into a
        // half-word and the search answered with something else. So a field that
        // already holds text is left alone; only an empty field (a search picked
        // from the history) and a cleared search are written to.
        if (query.isNotEmpty() && current.isNotEmpty()) return@LaunchedEffect
        searchFieldState.edit {
            replace(0, length, query)
            selection = TextRange(length)
        }
    }
    val context = LocalContext.current
    DisposableEffect(context) {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                homeViewModel.isOfflineMode = false
                homeViewModel.refreshData()
            }

            override fun onLost(network: Network) {
                homeViewModel.isOfflineMode = true
            }
        }
        try {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        } catch (_: Exception) {
            // Some OEM builds reject the default-callback registration.
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
        }
        onDispose {
            try {
                connectivityManager.unregisterNetworkCallback(networkCallback)
            } catch (_: Exception) {}
        }
    }

    BackHandler(enabled = homeViewModel.isSearching) {
        if (isKeyboardOpen) {
            focusManager.clearFocus()
        } else {
            homeViewModel.clearSearch()
        }
    }

    Scaffold(
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (homeViewModel.isSearching) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .padding(top = 8.dp)
            ) {
                Column {
                    // Animated Offline Banner
                    AnimatedVisibility(
                        visible = homeViewModel.isOfflineMode,
                        enter = fadeIn(tween(300)) + expandVertically(tween(300)),
                        exit = fadeOut(tween(300)) + shrinkVertically(tween(300))
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .hapticClickable { onNavigate("downloads") },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = stringResource(R.string.home_offline_banner),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = stringResource(R.string.offline_banner_action_downloads),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    val isSearching = homeViewModel.isSearching
                    val searchBarPadding by animateDpAsState(
                        targetValue = if (isSearching) 0.dp else 16.dp,
                        label = "SearchBarPadding"
                    )

                    val searchContainerColor = com.alananasss.kittytune.ui.theme.animatePaletteColor(
                        selected = isSearching,
                        selectedColor = MaterialTheme.colorScheme.surface,
                        unselectedColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    )

                    SearchBar(
                        inputField = {
                            SearchBarDefaults.InputField(
                                state = searchFieldState,
                                onSearch = {
                                    haptics.perform(HapticKind.UI)
                                    homeViewModel.suggester.close()
                                    focusManager.clearFocus()
                                },
                                expanded = isSearching,
                                onExpandedChange = {
                                    haptics.perform(HapticKind.LIGHT)
                                    if (it) homeViewModel.activateSearch() else {
                                        homeViewModel.clearSearch()
                                        focusManager.clearFocus()
                                    }
                                },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.search_hint),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .focusProperties {
                                        canFocus = !playerViewModel.isPlayerExpanded
                                    }
                                    .focusRequester(focusRequester),
                                interactionSource = searchFieldInteractions,
                                leadingIcon = {
                                    if (isSearching) {
                                        IconButton(
                                            onClick = {
                                                haptics.perform(HapticKind.LIGHT)
                                                homeViewModel.clearSearch()
                                                focusManager.clearFocus()
                                            },
                                            shapes = IconButtonDefaults.shapes()
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.ArrowBack,
                                                stringResource(R.string.btn_close)
                                            )
                                        }
                                    } else {
                                        IconButton(onClick = {
                                            haptics.perform(HapticKind.LIGHT)
                                            homeViewModel.activateSearch()
                                        }) {
                                            Icon(
                                                Icons.Default.Search,
                                                null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                },
                                 trailingIcon = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isSearching) {
                                            if (homeViewModel.searchQuery.isNotEmpty()) {
                                                IconButton(onClick = {
                                                    haptics.perform(HapticKind.LIGHT)
                                                    homeViewModel.onSearchQueryChanged("")
                                                }) {
                                                    Icon(Icons.Default.Close, stringResource(R.string.btn_close))
                                                }
                                            }
                                            IconButton(onClick = {
                                                haptics.perform(HapticKind.UI)
                                                onNavigate("recognition")
                                            }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.GraphicEq,
                                                    contentDescription = stringResource(R.string.recognize_music),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        } else {
                                            IconButton(onClick = {
                                                haptics.perform(HapticKind.UI)
                                                onNavigate("recognition")
                                            }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.GraphicEq,
                                                    contentDescription = stringResource(R.string.recognize_music),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            IconButton(onClick = {
                                                haptics.perform(HapticKind.UI)
                                                if (userProfile != null) {
                                                    onNavigate("my_profile_menu")
                                                } else {
                                                    onNavigate("login_required")
                                                }
                                            }) {
                                                if (userProfile?.avatarUrl != null) {
                                                    ArtistAvatar(
                                                        avatarUrl = userProfile.avatarUrl,
                                                        modifier = Modifier.size(32.dp).clip(CircleShape),
                                                        enableViewer = false
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Default.AccountCircle,
                                                        contentDescription = stringResource(R.string.guest_user),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(32.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            )
                        },
                        expanded = isSearching,
                        onExpandedChange = {
                            if (it) homeViewModel.activateSearch() else {
                                homeViewModel.clearSearch()
                                focusManager.clearFocus()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .moveCaretWithArrowKeys(searchFieldState, isSearchFieldFocused)
                            .padding(horizontal = searchBarPadding)
                            .padding(bottom = 8.dp),
                        colors = SearchBarDefaults.colors(
                            containerColor = searchContainerColor,
                            dividerColor = Color.Transparent
                        ),
                        content = {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .padding(top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AnimatedVisibility(
                                        visible = homeViewModel.activeSearchSource in listOf(
                                            SearchSource.SOUNDCLOUD,
                                            SearchSource.SPOTIFY,
                                            SearchSource.DEEZER,
                                            SearchSource.TIDAL,
                                            SearchSource.QOBUZ
                                        ),
                                        enter = fadeIn() + expandHorizontally(),
                                        exit = fadeOut() + shrinkHorizontally(),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        SearchFilters(
                                            activeFilter = homeViewModel.activeFilter,
                                            onFilterSelected = homeViewModel::onFilterChanged
                                        )
                                    }
                                    if (homeViewModel.activeSearchSource == SearchSource.YOUTUBE || homeViewModel.activeSearchSource == SearchSource.VK) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                    if (homeViewModel.verifiedFilterEnabled &&
                                        (homeViewModel.activeFilter == SearchFilter.ALL ||
                                            homeViewModel.activeFilter == SearchFilter.TRACKS ||
                                            homeViewModel.activeSearchSource == SearchSource.YOUTUBE ||
                                            homeViewModel.activeSearchSource == SearchSource.VK)
                                    ) {
                                        Spacer(Modifier.width(8.dp))
                                        VerifiedFilterButton(
                                            verifiedOnly = homeViewModel.verifiedOnly,
                                            status = homeViewModel.trackVerificationStatus,
                                            verifiedCount = homeViewModel.verifiedTrackKeys.size,
                                            onToggle = homeViewModel::onVerifiedFilterChanged
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    SearchSourceSelector(
                                        selectedSource = homeViewModel.activeSearchSource,
                                        onSelect = homeViewModel::onSearchSourceChanged
                                    )
                                }

                                val verifiedStatusText = when {
                                    !homeViewModel.verifiedOnly -> null
                                    homeViewModel.trackVerificationStatus == TrackVerification.Status.NO_MATCHES ->
                                        stringResource(R.string.search_verified_no_matches)
                                    homeViewModel.trackVerificationStatus == TrackVerification.Status.UNAVAILABLE ->
                                        stringResource(R.string.search_verified_unavailable)
                                    else -> null
                                }
                                AnimatedVisibility(
                                    visible = verifiedStatusText != null,
                                    enter = fadeIn() + expandVertically(),
                                    exit = fadeOut() + shrinkVertically()
                                ) {
                                    Text(
                                        text = verifiedStatusText.orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                            .padding(bottom = 2.dp)
                                    )
                                }

                                SearchSuggestions(
                                    suggester = homeViewModel.suggester,
                                    sidePadding = 16.dp,
                                    onHit = {
                                        focusManager.clearFocus()
                                        openLibraryHit(it, homeViewModel, playerViewModel, onNavigate)
                                    },
                                    onProposal = { proposal ->
                                        // The query first: the field then says nothing new, and no second search starts.
                                        homeViewModel.runRecentSearch(proposal)
                                        searchFieldState.edit {
                                            replace(0, length, proposal)
                                            selection = TextRange(length)
                                        }
                                        focusManager.clearFocus()
                                    },
                                )

                                // Determine the search display state for AnimatedContent
                                val searchDisplayState = when {
                                    homeViewModel.searchQuery.isEmpty() -> "categories"
                                    homeViewModel.isSearchLoading -> "loading"
                                    else -> "results_${homeViewModel.activeFilter}"
                                }

                                AnimatedContent(
                                    targetState = searchDisplayState,
                                    transitionSpec = {
                                        val enter = fadeIn(
                                            animationSpec = tween(
                                                320,
                                                easing = androidx.compose.animation.core.FastOutSlowInEasing
                                            )
                                        ) +
                                                scaleIn(
                                                    initialScale = 0.96f,
                                                    animationSpec = tween(
                                                        320,
                                                        easing = androidx.compose.animation.core.FastOutSlowInEasing
                                                    )
                                                )
                                        val exit = fadeOut(animationSpec = tween(200))
                                        enter.togetherWith(exit)
                                    },
                                    label = "SearchStateAnimation",
                                    modifier = Modifier.fillMaxSize().closesSuggestionsOnScroll(homeViewModel.suggester)
                                ) { state ->
                                    when {
                                        state == "categories" -> {
                                            SearchLanding(
                                                homeViewModel = homeViewModel,
                                                playerViewModel = playerViewModel,
                                                onNavigate = onNavigate,
                                                onCategoryClick = { category: SearchCategory ->
                                                    val encodedTitle = Uri.encode(category.title)
                                                    val encodedQuery = Uri.encode(category.query)
                                                    onNavigate("genre_detail/$encodedTitle/$encodedQuery")
                                                }
                                            )
                                        }

                                        state == "loading" -> {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.TopCenter
                                            ) {
                                                SearchResultsShimmer(
                                                    filter = homeViewModel.activeFilter,
                                                    source = homeViewModel.activeSearchSource,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .widthIn(max = 840.dp)
                                                )
                                            }
                                        }

                                        else -> {
                                            val currentFilter = homeViewModel.activeFilter
                                            // On wide screens center-cap the results column so rows
                                            // don't stretch across the whole tablet.
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.TopCenter
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .widthIn(max = 840.dp)
                                                ) {
                                                    SearchResultsList(
                                                        homeViewModel = homeViewModel,
                                                        playerViewModel = playerViewModel,
                                                        onNavigate = onNavigate,
                                                        activeFilter = currentFilter
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        content = { innerPadding ->
            Box(
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
            ) {
                if (homeViewModel.isLoading && homeViewModel.homeSections.isEmpty() && !homeViewModel.isOfflineMode) {
                    HomeScreenShimmer()
                } else if (homeViewModel.isOfflineMode && homeViewModel.homeSections.isEmpty()) {
                    OfflineHomeView(
                        onRetry = { homeViewModel.refreshData() },
                        onGoToDownloads = { onNavigate("downloads") },
                        backup = rememberOfflineBackup(true).orEmpty().takeIf { it.isNotEmpty() }?.let { tracks ->
                            { OfflineShelf(tracks, playerViewModel) }
                        },
                    )
                } else {
                    val pullRefreshState = rememberPullToRefreshState()

                    PullToRefreshBox(
                        isRefreshing = homeViewModel.isRefreshing,
                        onRefresh = {
                            haptics.perform(HapticKind.LIGHT)
                            homeViewModel.refreshData(forceReleases = true)
                        },
                        state = pullRefreshState,
                        modifier = Modifier.fillMaxSize(),
                        indicator = {
                            if (homeViewModel.isRefreshing || pullRefreshState.distanceFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 16.dp)
                                        .graphicsLayer {
                                            val fraction = pullRefreshState.distanceFraction
                                            alpha = fraction.coerceIn(0f, 1f)
                                            translationY = (fraction * 20.dp.toPx()) - 20.dp.toPx()
                                        }
                                ) {
                                    LoadingIndicator()
                                }
                            }
                        }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val fraction = pullRefreshState.distanceFraction

                                    translationY = fraction * 80.dp.toPx()

                                    val scale = 1f - (fraction * 0.02f).coerceIn(0f, 0.05f)
                                    scaleX = scale
                                    scaleY = scale
                                }
                        ) {
                            HomeContent(
                                homeViewModel = homeViewModel,
                                playerViewModel = playerViewModel,
                                history = history,
                                onNavigate = onNavigate
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
fun HomeContent(
    homeViewModel: HomeViewModel,
    playerViewModel: PlayerViewModel,
    history: List<HistoryItem>,
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val wrappedGuest = remember(context, homeViewModel.userProfile?.id) {
        com.alananasss.kittytune.data.TokenManager(context).isGuestMode()
    }
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val prefs = remember { com.alananasss.kittytune.data.local.PlayerPreferences(context) }
    val historyCount = remember { history.count { it.type == "TRACK" } }
    val isBannerEligible = remember { prefs.shouldShowSupportBanner(historyCount) }
    var isSupportBannerVisible by remember { mutableStateOf(isBannerEligible) }
    val showHomeYourMix by prefs.getShowHomeYourMixFlow().collectAsState(initial = prefs.getShowHomeYourMix())
    val showHomeListeningStats by prefs.getShowHomeListeningStatsFlow().collectAsState(initial = prefs.getShowHomeListeningStats())
    val statsSummary = if (showHomeListeningStats) rememberHomeStatsSummary() else null
    val showHomeMyWave by prefs.getShowHomeMyWaveFlow().collectAsState(initial = prefs.getShowHomeMyWave())
    val showHomeCharts by prefs.getShowHomeChartsFlow().collectAsState(initial = prefs.getShowHomeCharts())
    val layoutConfig by remember(prefs) { prefs.getHomeLayoutConfigFlow() }
        .collectAsState(initial = prefs.getHomeLayoutConfig())
    val chartCountry = remember {
        val appLang = prefs.getAppLanguage()
        val lang = if (appLang == com.alananasss.kittytune.data.local.AppLanguage.SYSTEM)
            java.util.Locale.getDefault().language
        else appLang.code
        ChartRepository.ChartCountry.forDevice(context, lang)
    }
    val chartEntries by produceState<List<ChartRepository.ChartEntry>>(
        initialValue = emptyList(),
        chartCountry,
        showHomeCharts,
    ) {
        if (!showHomeCharts) {
            value = emptyList()
            return@produceState
        }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ChartRepository.fetchChart(
                context = context,
                kind = ChartRepository.ChartKind.COUNTRY,
                genre = ChartRepository.chartGenres.first(),
                limit = 5,
                countryCode = chartCountry.code,
                country = chartCountry,
            )
        }
    }
    val homeClips by com.alananasss.kittytune.data.artist.ArtistClips.homeClips.collectAsState()
    val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
    val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()

    val scrollState = rememberLazyListState()
    // Let vertical swipes on the landscape navigation rail scroll the home feed.
    RegisterLandscapeScrollable(scrollState)
    val offlineBackup = rememberOfflineBackup(homeViewModel.isOfflineMode)
    val allSections = homeViewModel.homeSections
    val shortcuts = allSections.firstOrNull { it.layout == HomeLayout.SHORTCUTS }
    val shelves = remember(allSections.toList()) {
        allSections.filter { it.layout != HomeLayout.SHORTCUTS }
    }
    val variants = remember(shelves) {
        val counters = HashMap<SectionType, Int>()
        shelves.associate { s ->
            s.key to if (s.layout == null) {
                val n = counters[s.type] ?: 0
                counters[s.type] = n + 1
                n
            } else 0
        }
    }

    val cleanHistory = remember(history) {
        history.filter {
            it.id != "playlist:0" &&
                !it.title.equals("history", ignoreCase = true) &&
                !it.isGeneratedMixHistory()
        }.distinctBy { it.id }
    }
    val gutter = homeGutter()

    val hasUpload = com.alananasss.kittytune.ui.studio.hasLatestUpload(playerViewModel)
    val feedEntries = remember(
        hasUpload,
        cleanHistory,
        homeViewModel.artistReleases.toList(),
        homeClips,
        shelves,
        showHomeMyWave,
        showHomeCharts,
        chartEntries,
        homeViewModel.userProfile?.id,
        showHomeListeningStats,
        statsSummary?.listenedMs,
        showHomeYourMix,
        layoutConfig,
    ) {
        val visibleShelves = shelves.filter { s ->
            val canonical = com.alananasss.kittytune.data.local.canonicalHomeSectionKey(s.urn, s.id, s.title)
            val isSc = com.alananasss.kittytune.data.local.isSoundCloudDynamicKey(canonical) || s.layout != null
            canonical !in layoutConfig.hidden && (!isSc || layoutConfig.showSoundCloudShelves)
        }
        val base = buildHomeFeedEntries(
            hasContinue = cleanHistory.isNotEmpty() && com.alananasss.kittytune.data.local.HomeBuiltInSection.CONTINUE.key !in layoutConfig.hidden,
            hasLatestUpload = hasUpload && com.alananasss.kittytune.data.local.HomeBuiltInSection.LATEST_UPLOAD.key !in layoutConfig.hidden,
            hasArtistReleases = homeViewModel.artistReleases.isNotEmpty() && com.alananasss.kittytune.data.local.HomeBuiltInSection.FROM_ARTISTS.key !in layoutConfig.hidden,
            hasHomeClips = homeClips.isNotEmpty() && com.alananasss.kittytune.data.local.HomeBuiltInSection.HOME_CLIPS.key !in layoutConfig.hidden,
            showCharts = showHomeCharts && chartEntries.isNotEmpty(),
            showWrapped = (homeViewModel.userProfile?.id ?: 0L) > 0L,
            showListeningStats = showHomeListeningStats && (statsSummary == null || statsSummary.listenedMs > 0L),
            showMix = showHomeYourMix,
            shelves = visibleShelves,
        )
        val defaults = if (showHomeMyWave) listOf(HomeFeedEntry.MyWave) + base else base
        com.alananasss.kittytune.data.local.HomeLayoutResolver.resolveOrder(
            defaults = defaults,
            keyOf = { it.canonicalKey },
            isSoundCloudOf = { it.isSoundCloud },
            config = layoutConfig,
        )
    }

    val sectionSpacing = if (layoutConfig.density == com.alananasss.kittytune.data.local.HomeFeedDensity.COMPACT) 22.dp else 36.dp

    LazyColumn(
        state = scrollState,
        contentPadding = PaddingValues(bottom = 180.dp),
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(sectionSpacing)
    ) {
        item(key = "hero") {
            Column {
                HomeHeroBanner(
                    user = homeViewModel.userProfile,
                    shortcuts = shortcuts,
                    playerViewModel = playerViewModel,
                    onOpenProfile = {
                        val me = homeViewModel.userProfile
                        if (me != null) onNavigate(me.profileNavId) else onNavigate("login_required")
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = gutter).padding(top = 6.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    HomeCustomizeChip(onClick = hapticAction(HapticKind.UI) { onNavigate("home_design_settings") })
                }

                if (isBannerEligible) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isSupportBannerVisible,
                        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(300)) +
                            androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(300)),
                        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(250)) +
                            androidx.compose.animation.shrinkVertically(
                                animationSpec = androidx.compose.animation.core.tween(
                                    durationMillis = 400,
                                    easing = androidx.compose.animation.core.FastOutSlowInEasing
                                )
                            )
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(20.dp))
                            SupportBannerCard(
                                modifier = Modifier.padding(horizontal = gutter),
                                onStarGitHubClick = {
                                    uriHandler.openUri("https://github.com/alan7383/kittytune")
                                },
                                onSupportKofiClick = {
                                    uriHandler.openUri("https://ko-fi.com/alan7383")
                                },
                                onDismissClick = {
                                    isSupportBannerVisible = false
                                    prefs.setSupportBannerDismissed(true)
                                },
                                onRemindLaterClick = {
                                    isSupportBannerVisible = false
                                    prefs.snoozeSupportBanner(days = 3)
                                }
                            )
                        }
                    }
                }
            }
        }

        if (!offlineBackup.isNullOrEmpty()) {
            item(key = "offline_backup") { OfflineShelf(offlineBackup, playerViewModel) }
        }

        items(feedEntries, key = { it.stableKey }) { entry ->
            when (entry) {
                HomeFeedEntry.MyWave -> {
                    com.alananasss.kittytune.ui.home.MyWaveCard(
                        playerViewModel = playerViewModel,
                        modifier = Modifier.padding(horizontal = gutter),
                        onArcade = { onNavigate("arcade") },
                    )
                }
                HomeFeedEntry.Continue -> {
                    Column {
                        ShelfHeader(
                            title = stringResource(R.string.home_continue),
                            subtitle = null,
                            icon = Icons.Rounded.History,
                            accent = shelfAccent(2),
                            onSeeAll = { onNavigate("history") },
                            showBadge = layoutConfig.showSectionBadges,
                        )
                        ContinueGrid(
                            entries = cleanHistory.take(16),
                            playerViewModel = playerViewModel,
                            onItemClick = { historyItem ->
                                when {
                                    historyItem.id == "likes" -> onNavigate("likes")
                                    historyItem.id == "downloads" -> onNavigate("downloads")
                                    historyItem.id.startsWith("system_playlist:") -> onNavigate(historyItem.id)
                                    historyItem.id.startsWith("soundcloud:system-playlists:") -> onNavigate("system_playlist:${historyItem.id}")
                                    historyItem.originalUrl?.startsWith("system_playlist:") == true -> onNavigate(historyItem.originalUrl)
                                    historyItem.originalUrl?.startsWith("soundcloud:system-playlists:") == true -> onNavigate("system_playlist:${historyItem.originalUrl}")
                                    historyItem.id.startsWith("yt_radio:") -> onNavigate(historyItem.id)
                                    historyItem.id.startsWith("spotify_artist:") -> onNavigate(historyItem.id)
                                    historyItem.id.startsWith("spotify_radio:") -> onNavigate(historyItem.id)
                                    historyItem.id.startsWith("spotify:") -> onNavigate(historyItem.id)
                                    historyItem.type == "STATION" && historyItem.id.contains("spotify") -> {
                                        val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(historyItem.id)
                                        onNavigate("spotify_radio:$clean")
                                    }
                                    historyItem.type == "PROFILE" -> {
                                        val clean = com.alananasss.kittytune.data.spotify.SpotifyRepository.extractId(historyItem.id)
                                        if (clean.isNotBlank() && clean != "0" && (historyItem.id.contains("spotify") || clean.length == 22)) {
                                            onNavigate("spotify_artist:$clean")
                                        } else if (historyItem.id == "profile:0" || historyItem.numericId == 0L) {
                                            if (historyItem.title.isNotBlank()) onNavigate("profile:${historyItem.title}")
                                            else onNavigate(historyItem.id)
                                        } else {
                                            onNavigate(historyItem.id)
                                        }
                                    }
                                    historyItem.type == "STATION" -> onNavigate(historyItem.id)
                                    historyItem.type == "PLAYLIST" -> {
                                        val clean = historyItem.id.removePrefix("playlist:")
                                        if (clean.startsWith("system_playlist:") || clean.startsWith("soundcloud:system-playlists:")) {
                                            val target = if (clean.startsWith("system_playlist:")) clean else "system_playlist:$clean"
                                            onNavigate(target)
                                        } else if (historyItem.originalUrl?.contains("system-playlists") == true || historyItem.originalUrl?.contains("your-playback") == true) {
                                            val url = historyItem.originalUrl
                                            val target = if (url.startsWith("system_playlist:")) url else "system_playlist:$url"
                                            onNavigate(target)
                                        } else if (historyItem.title.contains("Playback", ignoreCase = true) || historyItem.title.contains("Wrapped", ignoreCase = true)) {
                                            val yr = Regex("\\b(20\\d\\d)\\b").find(historyItem.title)?.value ?: "2025"
                                            val cachedUserId = com.alananasss.kittytune.data.local.PlayerPreferences(context).getCachedUserId().takeIf { it != 0L }
                                                ?: playerViewModel.currentUserId.takeIf { it != 0L }
                                                ?: 0L
                                            if (cachedUserId != 0L) onNavigate("system_playlist:soundcloud:system-playlists:your-playback:$cachedUserId:$yr")
                                            else onNavigate(clean)
                                        } else {
                                            onNavigate(clean)
                                        }
                                    }
                                    historyItem.type == "TRACK" -> {
                                        val trackToPlay = Track(
                                            id = historyItem.numericId,
                                            title = historyItem.title,
                                            artworkUrl = historyItem.imageUrl,
                                            durationMs = 0L,
                                            user = User(0L, historyItem.subtitle, null),
                                            source = historyItem.source,
                                            permalinkUrl = historyItem.originalUrl
                                        )
                                        playerViewModel.playPlaylist(listOf(trackToPlay), 0)
                                    }
                                }
                            },
                        )
                    }
                }
                HomeFeedEntry.LatestUpload -> {
                    Column {
                        ShelfHeader(
                            title = stringResource(R.string.studio_latest_upload),
                            subtitle = null,
                            icon = Icons.Rounded.CloudUpload,
                            accent = shelfAccent(1),
                            onSeeAll = { onNavigate("studio_tracks/all") },
                            showBadge = layoutConfig.showSectionBadges,
                        )
                        Box(Modifier.padding(horizontal = gutter)) {
                            com.alananasss.kittytune.ui.studio.StudioRoute(playerViewModel, onNavigate, {}) { studio, links ->
                                com.alananasss.kittytune.ui.studio.LatestUpload(studio, links)
                            }
                        }
                    }
                }
                HomeFeedEntry.Charts -> {
                    HomeChartPreview(
                        entriesState = chartEntries,
                        playerViewModel = playerViewModel,
                        onOpenCharts = { onNavigate("charts") },
                        modifier = Modifier.padding(horizontal = gutter),
                    )
                }
                HomeFeedEntry.Wrapped -> {
                    homeViewModel.userProfile?.id?.takeIf { it > 0L }?.let { userId ->
                        com.alananasss.kittytune.ui.profile.HomeWrappedAnnouncementCard(
                            userId = userId.toString(),
                            isGuest = wrappedGuest,
                            onOpenWrapped = { onNavigate("yearly_playback") },
                            topSpacing = 0.dp,
                            modifier = Modifier.padding(horizontal = gutter),
                        )
                    }
                }
                HomeFeedEntry.ListeningStats -> {
                    ListeningStatsCard(
                        modifier = Modifier.padding(horizontal = gutter),
                        onNavigateToStats = { onNavigate("listening_stats") },
                        onNavigateToYearlyPlayback = { onNavigate("yearly_playback") },
                        preloadedSummary = statsSummary,
                        playerViewModel = playerViewModel,
                    )
                }
                HomeFeedEntry.HomeClips -> {
                    com.alananasss.kittytune.ui.profile.HomeClipsShelf(
                        playerViewModel = playerViewModel,
                        clips = homeClips,
                        onSeeAll = { onNavigate("home_clips") },
                    )
                }
                HomeFeedEntry.FromArtists -> {
                    FromYourArtistsSection(
                        releases = homeViewModel.artistReleases,
                        playerViewModel = playerViewModel,
                        onSeeAll = { onNavigate("artist_releases") },
                    )
                }
                HomeFeedEntry.Mix -> {
                    StartMixingCard(
                        playerViewModel = playerViewModel,
                        modifier = Modifier.padding(horizontal = gutter),
                    )
                }
                is HomeFeedEntry.Shelf -> {
                    val section = entry.section
                    val index = entry.shelfIndex
                    val visible = remember(section, blockedTrackIds, blockedArtistIds) {
                        val keep = section.content.map { item ->
                            when (item) {
                                is Track -> !com.alananasss.kittytune.data.BlockManager.isBlocked(item)
                                is User -> !com.alananasss.kittytune.data.BlockManager.isArtistBlocked(item.id)
                                is CaptionedRepostItem -> !com.alananasss.kittytune.data.BlockManager.isBlocked(item.track) &&
                                    !com.alananasss.kittytune.data.BlockManager.isArtistBlocked(item.reposter.id)
                                else -> true
                            }
                        }
                        if (keep.all { it }) section else section.copy(
                            content = section.content.filterIndexed { i, _ -> keep[i] },
                            notes = section.notes?.filterIndexed { i, _ -> keep.getOrElse(i) { true } },
                        )
                    }
                    if (visible.content.isNotEmpty()) {
                        Box(Modifier.shelfEntrance(section.key, index)) {
                            HomeShelf(
                                section = visible,
                                index = index,
                                variant = variants[section.key] ?: 0,
                                vm = homeViewModel,
                                playerViewModel = playerViewModel,
                                showSubtitles = layoutConfig.showSubtitles,
                                showSectionBadges = layoutConfig.showSectionBadges,
                            )
                        }
                    }
                }
            }
        }

        item(key = "customize_footer") {
            HomeCustomizeCard(
                onClick = hapticAction(HapticKind.UI) { onNavigate("home_design_settings") },
                modifier = Modifier.padding(horizontal = gutter).padding(top = 4.dp),
            )
        }
    }
}

internal sealed interface HomeFeedEntry {
    val stableKey: String
    val canonicalKey: String
    val isSoundCloud: Boolean get() = false

    data object MyWave : HomeFeedEntry {
        override val stableKey = "my_wave"
        override val canonicalKey = com.alananasss.kittytune.data.local.HomeBuiltInSection.MY_WAVE.key
    }
    data object Continue : HomeFeedEntry {
        override val stableKey = "continue"
        override val canonicalKey = com.alananasss.kittytune.data.local.HomeBuiltInSection.CONTINUE.key
    }
    data object LatestUpload : HomeFeedEntry {
        override val stableKey = "latest_upload"
        override val canonicalKey = com.alananasss.kittytune.data.local.HomeBuiltInSection.LATEST_UPLOAD.key
    }
    data object FromArtists : HomeFeedEntry {
        override val stableKey = "from_artists"
        override val canonicalKey = com.alananasss.kittytune.data.local.HomeBuiltInSection.FROM_ARTISTS.key
    }
    data object HomeClips : HomeFeedEntry {
        override val stableKey = "home_clips"
        override val canonicalKey = com.alananasss.kittytune.data.local.HomeBuiltInSection.HOME_CLIPS.key
    }
    data object Charts : HomeFeedEntry {
        override val stableKey = "charts"
        override val canonicalKey = com.alananasss.kittytune.data.local.HomeBuiltInSection.CHARTS.key
    }
    data object Wrapped : HomeFeedEntry {
        override val stableKey = "wrapped"
        override val canonicalKey = "builtin:wrapped"
    }
    data object ListeningStats : HomeFeedEntry {
        override val stableKey = "listening_stats"
        override val canonicalKey = com.alananasss.kittytune.data.local.HomeBuiltInSection.LISTENING_STATS.key
    }
    data object Mix : HomeFeedEntry {
        override val stableKey = "mix"
        override val canonicalKey = com.alananasss.kittytune.data.local.HomeBuiltInSection.YOUR_MIX.key
    }
    data class Shelf(val section: HomeSection, val shelfIndex: Int) : HomeFeedEntry {
        override val stableKey = "${section.key}#$shelfIndex"
        override val canonicalKey: String
            get() = com.alananasss.kittytune.data.local.canonicalHomeSectionKey(section.urn, section.id, section.title)
        override val isSoundCloud: Boolean
            get() = com.alananasss.kittytune.data.local.isSoundCloudDynamicKey(canonicalKey) || section.layout != null
    }
}

/**
 * Interleaves standalone feature cards (Charts, Wrapped, ListeningStats, Mix, SoundCloud promos) with
 * music shelves so big cards are spread across the feed instead of stacking directly below MyWave or
 * adjacent to one another.
 */
internal fun buildHomeFeedEntries(
    hasContinue: Boolean,
    hasLatestUpload: Boolean = false,
    hasArtistReleases: Boolean,
    hasHomeClips: Boolean,
    showCharts: Boolean,
    showWrapped: Boolean,
    showListeningStats: Boolean,
    showMix: Boolean,
    shelves: List<HomeSection>,
): List<HomeFeedEntry> {
    val result = ArrayList<HomeFeedEntry>()
    val musicSeparators = ArrayDeque<HomeFeedEntry>()
    if (hasContinue) musicSeparators += HomeFeedEntry.Continue
    if (hasLatestUpload) musicSeparators += HomeFeedEntry.LatestUpload
    if (hasArtistReleases) musicSeparators += HomeFeedEntry.FromArtists

    var homeClipsQueued = false
    shelves.forEachIndexed { index, section ->
        if (section.layout != HomeLayout.PROMO) {
            musicSeparators += HomeFeedEntry.Shelf(section, index)
            if (hasHomeClips && !homeClipsQueued) {
                musicSeparators += HomeFeedEntry.HomeClips
                homeClipsQueued = true
            }
        }
    }
    if (hasHomeClips && !homeClipsQueued) {
        musicSeparators += HomeFeedEntry.HomeClips
    }

    val cards = ArrayDeque<HomeFeedEntry>()
    if (showCharts) cards += HomeFeedEntry.Charts
    if (showWrapped) cards += HomeFeedEntry.Wrapped
    if (showListeningStats) cards += HomeFeedEntry.ListeningStats
    if (showMix) cards += HomeFeedEntry.Mix
    shelves.forEachIndexed { index, section ->
        if (section.layout == HomeLayout.PROMO) {
            cards += HomeFeedEntry.Shelf(section, index)
        }
    }

    // Place music shelves right after Hero + MyWave so Charts sits further down without starving later cards.
    val leadingSeparators = if (musicSeparators.size >= cards.size + 1) 2 else 1
    repeat(leadingSeparators) {
        musicSeparators.removeFirstOrNull()?.let { result += it }
    }

    // Alternate one feature card with at least one music shelf until either pool runs out.
    while (cards.isNotEmpty()) {
        result += cards.removeFirst()
        musicSeparators.removeFirstOrNull()?.let { result += it }
    }
    while (musicSeparators.isNotEmpty()) {
        result += musicSeparators.removeFirst()
    }
    return result
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueGrid(
    entries: List<HistoryItem>,
    playerViewModel: PlayerViewModel,
    onItemClick: (HistoryItem) -> Unit,
) {
    val tileWidth = if (com.alananasss.kittytune.ui.common.rememberWindowSizeInfo().isTablet) 270.dp else 236.dp
    LazyRow(
        contentPadding = PaddingValues(horizontal = homeGutter()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(entries, key = { it.id }) { entry ->
            ContinueRow(
                entry = entry,
                playerViewModel = playerViewModel,
                onClick = { onItemClick(entry) },
                modifier = Modifier.width(tileWidth),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueRow(
    entry: HistoryItem,
    playerViewModel: PlayerViewModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isTrack = entry.type == "TRACK" || entry.id.startsWith("track:")
    val isArtist = entry.type == "PROFILE" || entry.id.startsWith("profile:") || entry.id.startsWith("spotify_artist:")
    val isStation = entry.type == "STATION"
    val isPlaylist = entry.type == "PLAYLIST" || entry.id.startsWith("playlist:")
    val collectionIcon = when {
        entry.id == "likes" || entry.numericId == -1L || entry.id == "pin_likes" -> Icons.Rounded.Favorite
        entry.id == "downloads" || entry.numericId == -2L || entry.id == "pin_downloads" -> androidx.compose.material.icons.Icons.Rounded.Download
        entry.id == "local_files" || entry.id == "pin_local" -> androidx.compose.material.icons.Icons.Rounded.FolderOpen
        else -> null
    }
    val kind = when {
        isTrack -> stringResource(R.string.release_kind_track)
        isArtist -> stringResource(R.string.lib_artists)
        isStation -> stringResource(R.string.lib_stations)
        else -> stringResource(R.string.lib_playlists)
    }
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                onClick = hapticAction(HapticKind.UI, onClick),
                onLongClick = when {
                    isTrack -> {
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            playerViewModel.showTrackOptions(
                                Track(
                                    id = entry.numericId,
                                    title = entry.title,
                                    artworkUrl = entry.imageUrl,
                                    durationMs = 0L,
                                    user = User(0L, entry.subtitle ?: "", null),
                                    source = entry.source,
                                    permalinkUrl = entry.originalUrl,
                                )
                            )
                        }
                    }
                    isPlaylist && entry.numericId > 0L -> {
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            playerViewModel.showPlaylistOptions(
                                Playlist(
                                    id = entry.numericId,
                                    title = entry.title,
                                    artworkUrl = entry.imageUrl,
                                    calculatedArtworkUrl = null,
                                    trackCount = null,
                                    user = null,
                                    tracks = null,
                                )
                            )
                        }
                    }
                    else -> null
                },
            ),
    ) {
        Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
            if (collectionIcon != null) {
                Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(collectionIcon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            } else {
                AsyncImage(
                    model = entry.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(64.dp).background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.Center) {
                Text(entry.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    kind,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

fun LazyListScope.RenderHomeSection(
    section: HomeSection,
    onNavigate: (String) -> Unit,
    playerViewModel: PlayerViewModel
) {
    val hasContent = when (section.type) {
        SectionType.STATIONS_ROW -> section.content.any { it is Playlist }
        SectionType.TRACKS_ROW,
        SectionType.HIGHLIGHT_ROW,
        SectionType.ARTIST_UPDATES_ROW -> section.content.any { it is Track }
        SectionType.ARTISTS_ROW -> section.content.any { it is User }
        SectionType.REPOSTS_ROW -> section.content.any { it is CaptionedRepostItem }
        else -> false
    }
    if (!hasContent) return

    item {
        val context = androidx.compose.ui.platform.LocalContext.current
        val locTitle = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionTitle(section.title, context)
        val locSub = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionSubtitle(section.subtitle, context)

        when (section.type) {
            SectionType.STATIONS_ROW -> {
                StandardHorizontalSection(
                    title = locTitle,
                    subtitle = locSub
                ) {
                    val playlists = section.content.filterIsInstance<Playlist>()
                    items(playlists) { playlist ->
                        val navId = getStationNavId(playlist)
                        StationCardLarge(playlist) { onNavigate(navId) }
                    }
                }
            }

            SectionType.TRACKS_ROW -> {
                StandardHorizontalSection(
                    title = locTitle,
                    subtitle = locSub
                ) {
                    val tracks = section.content.filterIsInstance<Track>()
                    items(tracks) { track ->
                        TrackCardModern(track) { playerViewModel.playPlaylist(listOf(track), 0, null) }
                    }
                }
            }

            SectionType.ARTISTS_ROW -> {
                StandardHorizontalSection(
                    title = locTitle,
                    subtitle = locSub
                ) {
                    val artists = section.content.filterIsInstance<User>()
                    items(artists) { artist ->
                        ArtistCircle(artist) { onNavigate(artist.profileNavId) }
                    }
                }
            }

            SectionType.HIGHLIGHT_ROW -> {
                StandardHorizontalSection(
                    title = locTitle,
                    subtitle = locSub
                ) {
                    val tracks = section.content.filterIsInstance<Track>()
                    items(tracks) { track ->
                        HighlightTrackCard(track) { playerViewModel.playPlaylist(listOf(track), 0, null) }
                    }
                }
            }

            SectionType.ARTIST_UPDATES_ROW -> {
                // New songs from the artists the listener already plays, their shelf cut where the
                // releases actually come out: on Fridays. A slim marker stands at each week's start,
                // and a press plays the whole shelf from the song pressed (desktop PR #77, mobile UI).
                // Grouped here rather than in the row's scope, which is not composable.
                val tracks = section.content.filterIsInstance<Track>()
                val groups = remember(tracks) { ReleaseWeeks.group(tracks) }
                val language = com.alananasss.kittytune.utils.LocaleUtils.getLocale(context).language
                StandardHorizontalSection(
                    title = locTitle,
                    subtitle = locSub
                ) {
                    groups.forEach { group ->
                        item(key = "artist_updates_week_${group.week}") {
                            ReleaseWeekMarker(group, language)
                        }
                        items(group.tracks) { track ->
                            TrackCardModern(track) {
                                playerViewModel.playPlaylist(tracks, tracks.indexOf(track), null)
                            }
                        }
                    }
                }
            }

            SectionType.REPOSTS_ROW -> {
                val reposts = section.content.filterIsInstance<CaptionedRepostItem>()
                if (reposts.isNotEmpty()) {
                    StandardHorizontalSection(
                        title = locTitle,
                        subtitle = locSub
                    ) {
                        items(reposts) { repost ->
                            CaptionedRepostCard(
                                repost = repost,
                                onTrackClick = { playerViewModel.playPlaylist(listOf(repost.track), 0, null) },
                                onUserClick = { onNavigate(repost.reposter.profileNavId) }
                            )
                        }
                    }
                }
            }

            else -> {}
        }
    }
}

@Composable
fun HighlightTrackCard(track: Track, onClick: () -> Unit) {
    val haptics = rememberAppHaptics()
    val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
    val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
    if (track.id in blockedTrackIds || (track.user?.id != null && track.user.id in blockedArtistIds)) return

    Card(
        onClick = {
            haptics.perform(HapticKind.MEDIUM)
            onClick()
        },
        modifier = Modifier
            .width(200.dp)
            .height(280.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = track.fullResArtwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.5f),
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.8f)
                            )
                        )
                    )
            )

            Text(
                text = "NEW TRACK",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp
                ),
                color = Color.White,
                modifier = Modifier
                    .padding(16.dp)
                    .align(Alignment.TopStart)
            )

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = track.user?.avatarUrl ?: "https://picsum.photos/100",
                    contentDescription = null,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = track.displayArtist.ifBlank { track.user?.username ?: stringResource(R.string.unknown_user) },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.user?.verified == true) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = Color(0xFF1DA1F2),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

fun formatRelativeRepostTime(dateStr: String?, context: android.content.Context): String {
    val safeDate = dateStr?.takeIf { it.isNotBlank() } ?: return ""
    return getRelativeTime(safeDate, context)
}

@Composable
fun CaptionedRepostCard(
    repost: CaptionedRepostItem,
    onTrackClick: () -> Unit,
    onUserClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp
    val columns = maxOf(1, (screenWidth / 350f).toInt())
    val cardWidth = ((screenWidth * 0.82f) / columns).dp

    val context = LocalContext.current
    val timeAgo = remember(repost.createdAt) {
        formatRelativeRepostTime(repost.createdAt, context)
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = modifier
            .width(cardWidth)
            .wrapContentHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(8.dp))
                        .hapticClickable(onClick = onUserClick),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AsyncImage(
                        model = repost.reposter.avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                    Text(
                        text = repost.reposter.username ?: "",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (repost.reposter.verified) {
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = Color(0xFF1DA1F2),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.Repeat,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )

                if (timeAgo.isNotBlank()) {
                    Text(
                        text = timeAgo,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 44.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = "“",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 24.sp
                )
                Text(
                    text = repost.caption ?: "",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val artworkUrl = repost.track.fullResArtwork ?: repost.track.artworkUrl
            Surface(
                onClick = hapticAction(HapticKind.LIGHT, onTrackClick),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AsyncImage(
                        model = artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = repost.track.title ?: "",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = repost.track.displayArtist.ifBlank { repost.track.user?.username ?: "" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExplorerSection(onNavigate: (String) -> Unit) {
    // Orientation MUST come from the real window metrics, not LocalConfiguration:
    // on some tablets Configuration keeps reporting the natural (landscape) size even
    // after rotation, which made the capped width follow the wrong orientation.
    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize
    val windowWidthDp = with(density) { containerSize.width.toDp() }
    val windowHeightDp = with(density) { containerSize.height.toDp() }
    val isTablet = minOf(windowWidthDp, windowHeightDp) >= 600.dp
    val isLandscape = windowWidthDp > windowHeightDp
    // Stretch to the full width in landscape; in portrait keep the 840dp cap on tablets.
    val stretchExplorer = !isTablet || isLandscape

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp)
    ) {
        Text(
            text = stringResource(R.string.explorer_title),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp
            ),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(bottom = 20.dp)
        )

        Row(
            modifier = if (stretchExplorer) Modifier.fillMaxWidth() else Modifier.widthIn(max = 840.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ExplorerButton(
                icon = Icons.Rounded.NewReleases,
                label = stringResource(R.string.explorer_new_releases),
                baseColor = MaterialTheme.colorScheme.tertiary,
                onClick = { onNavigate("new_releases") },
                modifier = Modifier.weight(1f)
            )

            ExplorerButton(
                icon = Icons.Rounded.TrendingUp,
                label = stringResource(R.string.explorer_charts),
                baseColor = MaterialTheme.colorScheme.primary,
                onClick = { onNavigate("charts") },
                modifier = Modifier.weight(1f)
            )

            ExplorerButton(
                icon = Icons.Rounded.Mood,
                label = stringResource(R.string.explorer_moods_genres),
                baseColor = MaterialTheme.colorScheme.secondary,
                onClick = { onNavigate("genres") },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(16.dp))

        TogetherCard(
            onClick = { onNavigate("together") },
            modifier = if (stretchExplorer) Modifier.fillMaxWidth() else Modifier.widthIn(max = 840.dp)
        )
    }
}

@Composable
fun TogetherCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = hapticAction(HapticKind.MEDIUM, onClick),
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Groups,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = scheme.onPrimaryContainer
                    )
                }
            }

            Spacer(Modifier.width(16.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = stringResource(R.string.together_title),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.together_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(8.dp))

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = scheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
fun ExplorerButton(
    icon: ImageVector,
    label: String,
    baseColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = baseColor.copy(alpha = 0.12f)
    val contentColor = baseColor

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
        modifier = modifier
    ) {
        Surface(
            onClick = hapticAction(HapticKind.MEDIUM, onClick),
            shape = RoundedCornerShape(28.dp),
            color = containerColor,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = contentColor
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.sp
            ),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            lineHeight = 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeFilterRow(
    categories: List<SearchCategory>,
    onCategoryClick: (SearchCategory) -> Unit
) {
    val haptics = rememberAppHaptics()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp)
    ) {
        items(categories) { category ->
            Button(
                onClick = {
                    haptics.perform(HapticKind.LIGHT)
                    onCategoryClick(category)
                },
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(40.dp)
            ) {
                Text(
                    text = if (category.titleRes != 0) stringResource(category.titleRes) else category.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun QuickHistorySection(
    history: List<HistoryItem>,
    onItemClick: (HistoryItem) -> Unit
) {
    val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
    val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
    val cleanList = remember(history, blockedTrackIds, blockedArtistIds) {
        history.filter {
            it.id != "playlist:0" &&
            !it.title.equals("history", ignoreCase = true) &&
            !(it.type == "track" && it.numericId in blockedTrackIds) &&
            !(it.type == "artist" && it.numericId in blockedArtistIds) &&
            !(it.numericId in blockedTrackIds)
        }
    }
    if (cleanList.isEmpty()) return

    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            Icon(
                Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.home_recently_played),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(cleanList) { item ->
                QuickHistoryTile(item = item, onClick = { onItemClick(item) })
            }
        }
    }
}

@Composable
fun QuickHistoryTile(item: HistoryItem, onClick: () -> Unit) {
    val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
    val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
    if (item.numericId in blockedTrackIds || (item.type == "artist" && item.numericId in blockedArtistIds)) return

    Column(
        modifier = Modifier
            .width(110.dp)
            .clip(RoundedCornerShape(12.dp))
            .hapticClickable { onClick() }
            .padding(4.dp)
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .size(110.dp)
                .aspectRatio(1f)
        ) {
            when (item.id) {
                "likes" -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Favorite,
                            null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                "downloads" -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Folder,
                            null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }

                else -> {
                    AsyncImage(
                        model = item.imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = item.subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun StandardHorizontalSection(
    title: String,
    subtitle: String?,
    onTitleClick: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit
) {
    Column {
        Column(
            modifier = Modifier
                .then(if (onTitleClick != null) Modifier.hapticClickable { onTitleClick() } else Modifier)
                .padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (onTitleClick != null) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            content()
        }
    }
}

@Composable
fun DiscoverySectionCarousel(
    title: String,
    subtitle: String?,
    tracks: List<Track>,
    onTrackClick: (Track) -> Unit
) {
    val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
    val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
    val cleanTracks = remember(tracks, blockedTrackIds, blockedArtistIds) {
        tracks.filter { it.id !in blockedTrackIds && (it.user?.id == null || it.user.id !in blockedArtistIds) }
    }
    if (cleanTracks.isEmpty()) return

    val pagerState = rememberPagerState(pageCount = { minOf(cleanTracks.size, 8) })

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 32.dp),
            pageSpacing = 16.dp,
            pageSize = PageSize.Fill,
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
        ) { page ->
            val track = cleanTracks[page]

            val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            val scaleFactor = lerp(
                start = 0.92f,
                stop = 1f,
                fraction = 1f - pageOffset.absoluteValue.coerceIn(0f, 1f)
            )
            val alphaFactor = lerp(
                start = 0.7f,
                stop = 1f,
                fraction = 1f - pageOffset.absoluteValue.coerceIn(0f, 1f)
            )

            DiscoveryBigCard(
                track = track,
                scale = scaleFactor,
                alpha = alphaFactor,
                onClick = { onTrackClick(track) }
            )
        }
    }
}

@Composable
fun DiscoveryBigCard(
    track: Track,
    scale: Float,
    alpha: Float,
    onClick: () -> Unit
) {
    val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
    val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
    if (track.id in blockedTrackIds || (track.user?.id != null && track.user.id in blockedArtistIds)) return

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .hapticClickable { onClick() }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = track.fullResArtwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.5f),
                                Color.Black.copy(alpha = 0.9f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(24.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = track.title ?: stringResource(R.string.untitled_track),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 32.sp
                    ),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = track.displayArtist.ifBlank { track.user?.username ?: stringResource(R.string.unknown_artist) },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (track.user?.verified == true) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(16.dp)
                                .background(Color.White, CircleShape)
                                .padding(1.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                val contextText = if (!track.genre.isNullOrBlank()) {
                    stringResource(R.string.home_discovery_context_genre, track.genre)
                } else {
                    stringResource(R.string.home_section_similar, track.displayArtist.ifBlank { track.user?.username ?: "Music" })
                }

                Text(
                    text = contextText,
                    style = MaterialTheme.typography.labelMedium.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                    color = Color.White.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
fun StationCardLarge(playlist: Playlist, onClick: () -> Unit) {
    val isLikedBy = playlist.permalinkUrl == "liked_by_marker"
    val isArtistStation = playlist.permalinkUrl == "artist_station_marker"
    val context = androidx.compose.ui.platform.LocalContext.current

    val rawTitle = when {
        isLikedBy -> playlist.user?.username?.let { stringResource(R.string.home_liked_by_user_title, it) } ?: playlist.title
        isArtistStation -> playlist.user?.username
        else -> playlist.title
    } ?: stringResource(R.string.untitled_track)
    val title = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionTitle(rawTitle, context)

    val subtitle = when {
        isLikedBy -> (playlist.trackCount ?: 0).let { pluralStringResource(R.plurals.playlist_num_tracks, it, it) }
        isArtistStation -> stringResource(R.string.home_artist_station_subtitle)
        else -> playlist.user?.username?.let { com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionSubtitle(it, context) } ?: stringResource(R.string.lib_playlists)
    }

    Card(
        onClick = hapticAction(HapticKind.MEDIUM, onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.width(180.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .height(180.dp)
                    .fillMaxWidth()
            ) {
                AsyncImage(
                    model = playlist.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), CircleShape)
                        .padding(8.dp)
                ) {
                    Icon(
                        imageVector = if (isArtistStation) Icons.Default.Radio else Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Where one release week begins in the "From your artists" shelf: a slim standing marker on the theme's
 * accent, the week's name and the Friday its songs came out on (desktop PR #77, mobile UI).
 */
@Composable
private fun ReleaseWeekMarker(group: ReleaseWeeks.Group, language: String) {
    val scheme = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .height(160.dp)
            .width(58.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.primary.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 12.dp)
    ) {
        Text(
            text = when (group.week) {
                ReleaseWeeks.Week.THIS_FRIDAY -> stringResource(R.string.home_releases_this_friday)
                ReleaseWeeks.Week.LAST_FRIDAY -> stringResource(R.string.home_releases_last_friday)
                ReleaseWeeks.Week.EARLIER -> stringResource(R.string.home_releases_earlier)
            },
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = scheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        group.since?.let { since ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = ReleaseWeeks.shortDate(since, language),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.primary.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TrackCardModern(track: Track, onClick: () -> Unit) {
    val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
    val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
    if (track.id in blockedTrackIds || (track.user?.id != null && track.user.id in blockedArtistIds)) return

    Column(
        modifier = Modifier
            .width(160.dp)
            .hapticClickable(onClick = onClick)
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(4.dp)
        ) {
            AsyncImage(
                model = track.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(160.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = track.title ?: stringResource(R.string.untitled_track),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.displayArtist.ifBlank { track.user?.username ?: stringResource(R.string.unknown_artist) },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SearchSourceSelector(
    selectedSource: SearchSource,
    onSelect: (SearchSource) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var isSourceMenuExpanded by remember { mutableStateOf(false) }

    Box {
        FilledTonalIconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                isSourceMenuExpanded = true
            },
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(44.dp)
        ) {
            val iconRes = when (selectedSource) {
                SearchSource.SOUNDCLOUD -> R.drawable.ic_soundcloud
                SearchSource.YOUTUBE -> R.drawable.ic_logo_youtube_music
                SearchSource.SPOTIFY -> R.drawable.ic_logo_spotify
                SearchSource.VK -> R.drawable.ic_vk
                SearchSource.DEEZER -> R.drawable.ic_logo_deezer
                SearchSource.TIDAL -> R.drawable.ic_logo_tidal
                SearchSource.QOBUZ -> R.drawable.ic_logo_qobuz
            }
            Icon(
                painter = androidx.compose.ui.res.painterResource(iconRes),
                contentDescription = "Change Search Source",
                modifier = Modifier.size(22.dp)
            )
        }

        DropdownMenu(
            expanded = isSourceMenuExpanded,
            onDismissRequest = { isSourceMenuExpanded = false }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.search_source_soundcloud)) },
                leadingIcon = {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_soundcloud),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(SearchSource.SOUNDCLOUD)
                    isSourceMenuExpanded = false
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.search_source_youtube)) },
                leadingIcon = {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_logo_youtube_music),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(SearchSource.YOUTUBE)
                    isSourceMenuExpanded = false
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.search_source_spotify)) },
                leadingIcon = {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_logo_spotify),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(SearchSource.SPOTIFY)
                    isSourceMenuExpanded = false
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.search_source_vk)) },
                leadingIcon = {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_vk),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(SearchSource.VK)
                    isSourceMenuExpanded = false
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.search_source_deezer)) },
                leadingIcon = {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_logo_deezer),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(SearchSource.DEEZER)
                    isSourceMenuExpanded = false
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.search_source_tidal)) },
                leadingIcon = {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_logo_tidal),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(SearchSource.TIDAL)
                    isSourceMenuExpanded = false
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.search_source_qobuz)) },
                leadingIcon = {
                    Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.ic_logo_qobuz),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(SearchSource.QOBUZ)
                    isSourceMenuExpanded = false
                }
            )
        }
    }
}

fun getStationNavId(playlist: Playlist): String {
    val isLikedBy = playlist.permalinkUrl == "liked_by_marker"
    val isArtistStation = playlist.permalinkUrl == "artist_station_marker"
    val isTrackStation = playlist.permalinkUrl == "track_station_marker"
    val isYoutubeRadio = playlist.permalinkUrl?.startsWith("yt_radio:") == true
    val isSpotifyRadio = playlist.permalinkUrl?.startsWith("spotify_radio:") == true || playlist.permalinkUrl?.startsWith("spotify:") == true
    val isSystemPlaylist = playlist.urn?.startsWith("soundcloud:system-playlists:") == true ||
            playlist.permalinkUrl?.contains("discover/sets/") == true ||
            playlist.permalinkUrl?.contains("system-playlists") == true ||
            playlist.permalinkUrl?.contains("your-playback") == true

    return when {
        playlist.urn?.startsWith("deezer:") == true -> playlist.urn!!
        playlist.urn?.startsWith("tidal:") == true -> playlist.urn!!
        playlist.urn?.startsWith("qobuz:") == true -> playlist.urn!!
        playlist.permalinkUrl?.startsWith("deezer:") == true -> playlist.permalinkUrl!!
        playlist.permalinkUrl?.startsWith("tidal:") == true -> playlist.permalinkUrl!!
        playlist.permalinkUrl?.startsWith("qobuz:") == true -> playlist.permalinkUrl!!
        isSystemPlaylist -> {
            if (playlist.urn?.startsWith("soundcloud:system-playlists:") == true) {
                "system_playlist:${playlist.urn}"
            } else {
                "system_playlist:${android.net.Uri.encode(playlist.permalinkUrl ?: playlist.id.toString())}"
            }
        }
        isLikedBy -> "liked_by:${playlist.id}"
        isArtistStation -> "station_artist:${playlist.id}"
        isYoutubeRadio -> playlist.permalinkUrl ?: playlist.id.toString()
        isSpotifyRadio -> playlist.permalinkUrl ?: playlist.id.toString()
        isTrackStation -> "station:${playlist.id}"
        else -> playlist.id.toString()
    }
}

@Composable
fun SearchCategoriesGrid(
    moods: List<SearchCategory>,
    genres: List<SearchCategory>,
    onCategoryClick: (SearchCategory) -> Unit
) {
    val allCategories = (moods + genres).distinctBy { it.id }
    val officialCategories = allCategories.filter { !it.artworkUrl.isNullOrBlank() }
    val manualCategories = allCategories.filter { it.artworkUrl.isNullOrBlank() }.sortedBy { it.title }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 180.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (officialCategories.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.search_section_genres),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(bottom = 8.dp, top = 8.dp)
                )
            }

            items(officialCategories) { category ->
                SearchCategoryCard(category = category) { onCategoryClick(category) }
            }
        }

        if (manualCategories.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.search_section_other_genres),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(top = 24.dp, bottom = 8.dp)
                )
            }

            items(manualCategories) { category ->
                SearchCategoryCard(category = category) { onCategoryClick(category) }
            }
        }
    }
}

@Composable
fun SearchCategoryCard(
    category: SearchCategory,
    isSquare: Boolean = false,
    onClick: () -> Unit
) {
    val containerColor = MaterialTheme.colorScheme.secondaryContainer
    val contentColor = MaterialTheme.colorScheme.onSecondaryContainer

    Card(
        onClick = hapticAction(HapticKind.MEDIUM, onClick),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!category.artworkUrl.isNullOrBlank()) {
                AsyncImage(
                    model = category.artworkUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(90.dp)
                        .offset(x = 10.dp, y = 10.dp)
                        .graphicsLayer {
                            rotationZ = -5f
                            alpha = 0.5f
                        },
                    contentScale = ContentScale.Crop
                )
            } else {
                category.icon?.let { icon ->
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = 0.15f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(100.dp)
                            .offset(x = 20.dp, y = 20.dp)
                            .graphicsLayer {
                                rotationZ = -10f
                                alpha = 0.5f
                            }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = if (category.titleRes != 0) stringResource(category.titleRes) else category.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(
                            color = contentColor.copy(alpha = 0.2f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = contentColor
                    )
                }
            }
        }
    }
}

@Composable
fun SearchFilters(activeFilter: SearchFilter, onFilterSelected: (SearchFilter) -> Unit) {
    val filters = SearchFilter.entries
    ExpressiveConnectedButtonGroup(
        options = filters,
        selectedOption = activeFilter,
        onOptionSelected = onFilterSelected,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        labelProvider = { filter ->
            Text(
                text = when (filter) {
                    SearchFilter.ALL -> stringResource(R.string.all_filters)
                    SearchFilter.TRACKS -> stringResource(R.string.profile_tracks)
                    SearchFilter.ARTISTS -> stringResource(R.string.lib_artists)
                    SearchFilter.PLAYLISTS -> stringResource(R.string.lib_playlists)
                },
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

/**
 * Compact Verified toggle for the search bar.
 *
 * It lives beside the source selector, using the same expressive button shape, and stays visually
 * quiet (flat and transparent) until the filter is enabled. A label would make it compete with the
 * search filters; the status hint below only appears when the comparison has something to report.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VerifiedFilterButton(
    verifiedOnly: Boolean,
    status: TrackVerification.Status,
    verifiedCount: Int,
    onToggle: (Boolean) -> Unit,
) {
    val label = stringResource(R.string.search_verified_filter)
    val statusDescription = when {
        !verifiedOnly -> null
        status == TrackVerification.Status.VERIFIED && verifiedCount > 0 ->
            stringResource(R.string.search_verified_count, verifiedCount)
        status == TrackVerification.Status.NO_MATCHES ->
            stringResource(R.string.search_verified_no_matches)
        status == TrackVerification.Status.UNAVAILABLE ->
            stringResource(R.string.search_verified_unavailable)
        status == TrackVerification.Status.INCONCLUSIVE ->
            stringResource(R.string.search_verified_inconclusive)
        else -> null
    }
    val colors = IconButtonDefaults.iconButtonColors(
        containerColor = if (verifiedOnly) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        contentColor = if (verifiedOnly) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
        }
    )

    IconButton(
        onClick = hapticAction(HapticKind.LIGHT) { onToggle(!verifiedOnly) },
        shapes = IconButtonDefaults.shapes(),
        colors = colors,
        modifier = Modifier
            .size(44.dp)
            .semantics {
                contentDescription = label
                selected = verifiedOnly
                statusDescription?.let { stateDescription = it }
            }
    ) {
        Icon(
            imageVector = Icons.Rounded.Verified,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun SearchResultsList(
    homeViewModel: HomeViewModel,
    playerViewModel: PlayerViewModel,
    onNavigate: (String) -> Unit,
    activeFilter: SearchFilter = homeViewModel.activeFilter
) {
    val downloadProgress by DownloadManager.downloadProgress.collectAsState()
    val downloadedIds by DownloadManager.downloadedIds.collectAsState()
    val context = LocalContext.current
    var selectedPlaylistForMenu by remember { mutableStateOf<Playlist?>(null) }
    when (homeViewModel.activeSearchSource) {
        SearchSource.YOUTUBE -> {
            val listState = rememberLazyListState()
            val shouldLoadMore = remember {
                derivedStateOf {
                    val totalItems = listState.layoutInfo.totalItemsCount
                    val lastVisibleItem = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    totalItems > 0 && lastVisibleItem >= totalItems - 5
                }
            }
            LaunchedEffect(shouldLoadMore.value) {
                if (shouldLoadMore.value && !homeViewModel.isSearchLoadingMore) {
                    homeViewModel.loadMoreSearchResults()
                }
            }
            if (homeViewModel.searchResultsYoutube.isEmpty()) Box(
                modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(if (homeViewModel.youtubeSearchFailed) R.string.search_youtube_refused else R.string.no_results),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            else LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 180.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                val isScrolling = listState.isScrollInProgress
                itemsIndexed(homeViewModel.searchResultsYoutube) { index, track ->
                    StaggeredItem(index, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                        val isDownloaded = downloadedIds.contains(track.id)
                        TrackListItem(
                            track = track,
                            isVerifiedMatch = homeViewModel.isVerifiedMatch(track),
                            currentlyPlayingTrack = playerViewModel.uiCurrentTrack,
                            index = index,
                            isDownloading = false,
                            isDownloaded = isDownloaded,
                            downloadProgress = 0,
                            onClick = { playerViewModel.playPlaylist(listOf(track), 0) },
                            onOptionClick = { playerViewModel.showTrackOptions(track) })
                    }
                }
            }
        }

        SearchSource.VK -> {
            val listState = rememberLazyListState()
            val shouldLoadMore = remember {
                derivedStateOf {
                    val totalItems = listState.layoutInfo.totalItemsCount
                    val lastVisibleItem = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    totalItems > 0 && lastVisibleItem >= totalItems - 5
                }
            }
            LaunchedEffect(shouldLoadMore.value) {
                if (shouldLoadMore.value && !homeViewModel.isSearchLoadingMore) {
                    homeViewModel.loadMoreSearchResults()
                }
            }

            if (homeViewModel.searchResultsVk.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(R.string.no_results),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = 180.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val isScrolling = listState.isScrollInProgress
                    itemsIndexed(homeViewModel.searchResultsVk) { index, track ->
                        StaggeredItem(index, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                            val isDownloaded = downloadedIds.contains(track.id)
                            TrackListItem(
                                track = track,
                                isVerifiedMatch = homeViewModel.isVerifiedMatch(track),
                                currentlyPlayingTrack = playerViewModel.uiCurrentTrack,
                                index = index,
                                isDownloading = false,
                                isDownloaded = isDownloaded,
                                downloadProgress = 0,
                                onClick = { playerViewModel.playPlaylist(listOf(track), 0) },
                                onOptionClick = { playerViewModel.showTrackOptions(track) }
                            )
                        }
                    }
                    if (homeViewModel.isSearchLoadingMore) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                        }
                    }
                }
            }
        }

        SearchSource.SPOTIFY -> {
            val listState = rememberLazyListState()
            val isScrolling = listState.isScrollInProgress
            var globalIndex = 0

            val hasTracks = homeViewModel.searchResultsSpotify.isNotEmpty()
            val hasArtists = homeViewModel.searchResultsSpotifyArtists.isNotEmpty()
            val hasPlaylistsOrAlbums = homeViewModel.searchResultsSpotifyPlaylists.isNotEmpty() || homeViewModel.searchResultsSpotifyAlbums.isNotEmpty()

            val spotifyUsers = remember(homeViewModel.searchResultsSpotifyArtists.toList()) {
                homeViewModel.searchResultsSpotifyArtists.map { it.toUser() }
            }
            val spotifyAlbumsRaw = homeViewModel.searchResultsSpotifyAlbums.toList()
            val spotifyAlbums = remember(spotifyAlbumsRaw) { spotifyAlbumsRaw.map { it.toPlaylist() } }
            val spotifyAlbumArtists = remember(spotifyAlbumsRaw, spotifyAlbums) {
                spotifyAlbums.zip(spotifyAlbumsRaw).associate { (pl, raw) -> pl.id to raw.artistName }
            }
            val spotifyPlaylists = remember(homeViewModel.searchResultsSpotifyPlaylists.toList()) {
                homeViewModel.searchResultsSpotifyPlaylists.map { it.toPlaylist() }
            }
            val spotifyTracks = homeViewModel.searchResultsSpotify.toList()
            val spotifyTopUris = homeViewModel.searchResultsSpotifyTopUris.toList()

            val spotifyTopResult = remember(
                spotifyUsers,
                spotifyTracks,
                spotifyAlbums,
                spotifyPlaylists,
                spotifyTopUris,
                homeViewModel.searchQuery,
            ) {
                TopResultRanker.findTopResult(
                    query = homeViewModel.searchQuery,
                    artists = spotifyUsers,
                    tracks = spotifyTracks,
                    albums = spotifyAlbums,
                    playlists = spotifyPlaylists,
                    albumArtistResolver = { spotifyAlbumArtists[it.id] ?: it.user?.username },
                    providerTopUris = spotifyTopUris,
                    timesPicked = { key ->
                        com.alananasss.kittytune.data.search.SearchPicks.timesPickedKey(homeViewModel.searchQuery, key)
                    },
                )
            }

            if (!hasTracks && !hasArtists && !hasPlaylistsOrAlbums) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(stringResource(R.string.no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                val spotifyArtistNavId: (User) -> String = { u ->
                    val cleanId = u.permalink ?: u.urn?.removePrefix("spotify:artist:") ?: u.id.toString()
                    "spotify_artist:$cleanId"
                }
                val spotifyPlaylistNavId: (Playlist) -> String = { pl ->
                    pl.urn ?: if (pl.isRealAlbum) "spotify:album:${pl.permalink ?: pl.id}" else "spotify:playlist:${pl.permalink ?: pl.id}"
                }
                val isArtistSearch = activeFilter == SearchFilter.ALL && spotifyTopResult is TopResult.Artist
                val topSpotifyArtistId = if (activeFilter == SearchFilter.ALL) (spotifyTopResult as? TopResult.Artist)?.user?.id else null
                val topCollectionId = if (activeFilter == SearchFilter.ALL) {
                    when (spotifyTopResult) {
                        is TopResult.Album -> spotifyTopResult.playlist.id
                        is TopResult.PlaylistMatch -> spotifyTopResult.playlist.id
                        else -> null
                    }
                } else null
                val visibleSpotifyArtists = if (topSpotifyArtistId != null) {
                    spotifyUsers.filter { it.id != topSpotifyArtistId }
                } else {
                    spotifyUsers
                }
                val artistSpotifyAlbums = remember(spotifyAlbums, spotifyAlbumArtists, spotifyTopResult, isArtistSearch) {
                    if (isArtistSearch) {
                        TopResultRanker.selectSearchAlbums(
                            albums = spotifyAlbums,
                            preferFullAlbums = true,
                            artistHint = (spotifyTopResult as TopResult.Artist).user,
                            albumArtistResolver = { spotifyAlbumArtists[it.id] ?: it.user?.username },
                        )
                    } else {
                        spotifyAlbums.filter { it.id != topCollectionId }
                    }
                }
                val visibleSpotifyTracks = remember(spotifyTracks, artistSpotifyAlbums, isArtistSearch) {
                    if (isArtistSearch) {
                        TopResultRanker.filterArtistSearchTracks(
                            tracks = spotifyTracks,
                            albums = artistSpotifyAlbums,
                            isArtistSearch = true,
                        )
                    } else {
                        spotifyTracks
                    }
                }
                val allSpotifyCollections = remember(spotifyAlbums, spotifyPlaylists) {
                    (spotifyAlbums + spotifyPlaylists).distinctBy { it.id }
                }
                val visibleSpotifyPlaylists = remember(allSpotifyCollections, spotifyPlaylists, isArtistSearch, topCollectionId) {
                    val base = if (isArtistSearch) spotifyPlaylists else allSpotifyCollections
                    base.filter { it.id != topCollectionId }
                }

                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val availableWidth = maxWidth
                    val isWideArtistLayout = isArtistSearch && availableWidth >= 660.dp
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = 180.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (isWideArtistLayout && spotifyTopResult != null) {
                        item {
                            ArtistSearchWideHeroRow(
                                topResult = spotifyTopResult,
                                allTracks = spotifyTracks,
                                filteredTracks = visibleSpotifyTracks,
                                remainingArtists = visibleSpotifyArtists,
                                artistAlbums = artistSpotifyAlbums,
                                isSpotify = true,
                                homeViewModel = homeViewModel,
                                playerViewModel = playerViewModel,
                                downloadedIds = downloadedIds,
                                artistNavId = spotifyArtistNavId,
                                playlistNavId = spotifyPlaylistNavId,
                                onNavigate = onNavigate,
                                onPlaylistOptionClick = { selectedPlaylistForMenu = it },
                            )
                        }
                    } else {
                        // TOP RESULT EXPRESSIVE HERO CARD
                        if (spotifyTopResult != null && activeFilter == SearchFilter.ALL) {
                            item {
                                val idx = globalIndex++
                                StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                    SearchTopResultCardHost(
                                        topResult = spotifyTopResult,
                                        allTracks = spotifyTracks,
                                        isSpotify = true,
                                        homeViewModel = homeViewModel,
                                        playerViewModel = playerViewModel,
                                        artistNavId = spotifyArtistNavId,
                                        playlistNavId = spotifyPlaylistNavId,
                                        onNavigate = onNavigate,
                                        onPlaylistOptionClick = { selectedPlaylistForMenu = it },
                                    )
                                }
                            }
                        }

                        // ARTISTS SECTION
                        if (visibleSpotifyArtists.isNotEmpty() && (activeFilter == SearchFilter.ALL || activeFilter == SearchFilter.ARTISTS)) {
                            if (activeFilter == SearchFilter.ALL) {
                                item {
                                    val idx = globalIndex++
                                    StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                        Text(
                                            stringResource(R.string.lib_artists),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                }
                                item {
                                    val idx = globalIndex++
                                    StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 16.dp),
                                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                                        ) {
                                            items(visibleSpotifyArtists) { u ->
                                                ArtistCircle(u) {
                                                    homeViewModel.noteOpenedArtist(u)
                                                    onNavigate(spotifyArtistNavId(u))
                                                }
                                            }
                                        }
                                    }
                                }
                            } else if (activeFilter == SearchFilter.ARTISTS) {
                                searchArtistsGridSection(
                                    artists = spotifyUsers,
                                    availableWidth = availableWidth,
                                    keyPrefix = "sp-artist",
                                ) { u ->
                                    homeViewModel.noteOpenedArtist(u)
                                    onNavigate(spotifyArtistNavId(u))
                                }
                            }
                        }

                        // ALBUMS SECTION (shown only above Tracks when searching an artist)
                        if (isArtistSearch && artistSpotifyAlbums.isNotEmpty()) {
                            item {
                                val idx = globalIndex++
                                StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                    Text(
                                        stringResource(R.string.lib_albums),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp)
                                    )
                                }
                            }
                            item {
                                val idx = globalIndex++
                                StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        items(artistSpotifyAlbums) { album ->
                                            SquareCard(album) {
                                                val navId = spotifyPlaylistNavId(album)
                                                homeViewModel.noteOpenedPlaylist(album, navId)
                                                onNavigate(navId)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // TRACKS SECTION
                        val tracksToDisplay = if (activeFilter == SearchFilter.ALL) visibleSpotifyTracks else spotifyTracks
                        if (tracksToDisplay.isNotEmpty() && (activeFilter == SearchFilter.ALL || activeFilter == SearchFilter.TRACKS)) {
                            if (activeFilter == SearchFilter.ALL) {
                                item {
                                    val idx = globalIndex++
                                    StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                        Text(
                                            stringResource(R.string.profile_tracks),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
                                        )
                                    }
                                }
                            }
                            itemsIndexed(tracksToDisplay) { index, track ->
                                val idx = globalIndex++
                                StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                    val isDownloaded = downloadedIds.contains(track.id)
                                    TrackListItem(
                                        track = track,
                                        isVerifiedMatch = homeViewModel.isVerifiedMatch(track),
                                        currentlyPlayingTrack = playerViewModel.uiCurrentTrack,
                                        index = index,
                                        isDownloading = false,
                                        isDownloaded = isDownloaded,
                                        downloadProgress = 0,
                                        onClick = {
                                            homeViewModel.noteOpenedTrack(track)
                                            playerViewModel.playPlaylist(listOf(track), 0)
                                        },
                                        onOptionClick = { playerViewModel.showTrackOptions(track) }
                                    )
                                }
                            }
                        }

                    }

                    // PLAYLISTS SECTION (albums + playlists combined, except artist-search ALL where Albums shelf renders above)
                    val spotifyPlaylistsForTab = if (activeFilter == SearchFilter.PLAYLISTS) allSpotifyCollections else visibleSpotifyPlaylists
                    if (spotifyPlaylistsForTab.isNotEmpty() && (activeFilter == SearchFilter.ALL || activeFilter == SearchFilter.PLAYLISTS)) {
                        if (activeFilter == SearchFilter.ALL) {
                            item {
                                val idx = globalIndex++
                                StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                    Text(
                                        stringResource(R.string.lib_playlists),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
                                    )
                                }
                            }
                            item {
                                val idx = globalIndex++
                                StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        items(spotifyPlaylistsForTab) { playlist ->
                                            SquareCard(playlist) {
                                                val navId = spotifyPlaylistNavId(playlist)
                                                homeViewModel.noteOpenedPlaylist(playlist, navId)
                                                onNavigate(navId)
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (activeFilter == SearchFilter.PLAYLISTS) {
                            items(spotifyPlaylistsForTab) { playlist ->
                                val idx = globalIndex++
                                StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                    DynamicPlaylistCard(
                                        playlist = playlist,
                                        isGrid = false,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        onOptionClick = { selectedPlaylistForMenu = playlist },
                                        onClick = {
                                            val navId = spotifyPlaylistNavId(playlist)
                                            homeViewModel.noteOpenedPlaylist(playlist, navId)
                                            onNavigate(navId)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }

        SearchSource.DEEZER -> {
            ProviderSearchResults(
                tracks = homeViewModel.searchResultsDeezerTracks,
                artists = homeViewModel.searchResultsDeezerArtists,
                albums = homeViewModel.searchResultsDeezerAlbums,
                playlists = homeViewModel.searchResultsDeezerPlaylists,
                homeViewModel = homeViewModel,
                playerViewModel = playerViewModel,
                downloadedIds = downloadedIds,
                activeFilter = activeFilter,
                onNavigate = onNavigate,
                onPlaylistOptionClick = { selectedPlaylistForMenu = it }
            )
        }

        SearchSource.TIDAL -> {
            ProviderSearchResults(
                tracks = homeViewModel.searchResultsTidalTracks,
                artists = homeViewModel.searchResultsTidalArtists,
                albums = homeViewModel.searchResultsTidalAlbums,
                playlists = homeViewModel.searchResultsTidalPlaylists,
                homeViewModel = homeViewModel,
                playerViewModel = playerViewModel,
                downloadedIds = downloadedIds,
                activeFilter = activeFilter,
                onNavigate = onNavigate,
                onPlaylistOptionClick = { selectedPlaylistForMenu = it }
            )
        }

        SearchSource.QOBUZ -> {
            ProviderSearchResults(
                tracks = homeViewModel.searchResultsQobuzTracks,
                artists = homeViewModel.searchResultsQobuzArtists,
                albums = homeViewModel.searchResultsQobuzAlbums,
                playlists = homeViewModel.searchResultsQobuzPlaylists,
                homeViewModel = homeViewModel,
                playerViewModel = playerViewModel,
                downloadedIds = downloadedIds,
                activeFilter = activeFilter,
                onNavigate = onNavigate,
                onPlaylistOptionClick = { selectedPlaylistForMenu = it }
            )
        }

        SearchSource.SOUNDCLOUD -> {
            val listState = rememberLazyListState()
            val shouldLoadMore by remember {
                derivedStateOf {
                    val layoutInfo = listState.layoutInfo;
                    val totalItems = layoutInfo.totalItemsCount;
                    val lastVisibleItemIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index
                        ?: 0; totalItems > 0 && lastVisibleItemIndex >= totalItems - 5 && activeFilter != SearchFilter.ALL
                }
            }
            LaunchedEffect(shouldLoadMore) { if (shouldLoadMore && !homeViewModel.isSearchLoadingMore) homeViewModel.loadMoreSearchResults() }

            val scArtists = homeViewModel.searchResultsArtists.toList()
            val scTracks = homeViewModel.searchResultsTracks.toList()
            val rawScAlbums = homeViewModel.searchResultsAlbums.toList()
            val rawScPlaylists = homeViewModel.searchResultsPlaylists.toList()
            val scAlbums = remember(rawScAlbums, rawScPlaylists) {
                TopResultRanker.selectSearchAlbums(albums = rawScAlbums, extraPlaylists = rawScPlaylists)
            }
            val scNonAlbumPlaylists = remember(rawScPlaylists, scAlbums) {
                TopResultRanker.filterNonAlbumPlaylists(playlists = rawScPlaylists, excludedAlbums = scAlbums)
            }
            val soundCloudTopResult = remember(scArtists, scTracks, scAlbums, scNonAlbumPlaylists, homeViewModel.searchQuery) {
                TopResultRanker.findTopResult(
                    query = homeViewModel.searchQuery,
                    artists = scArtists,
                    tracks = scTracks,
                    albums = scAlbums,
                    playlists = scNonAlbumPlaylists,
                    timesPicked = { key ->
                        com.alananasss.kittytune.data.search.SearchPicks.timesPickedKey(homeViewModel.searchQuery, key)
                    },
                )
            }
            val isArtistSearch = activeFilter == SearchFilter.ALL && soundCloudTopResult is TopResult.Artist
            val topScArtistId = if (activeFilter == SearchFilter.ALL) (soundCloudTopResult as? TopResult.Artist)?.user?.id else null
            val topCollectionId = if (activeFilter == SearchFilter.ALL) {
                when (soundCloudTopResult) {
                    is TopResult.Album -> soundCloudTopResult.playlist.id
                    is TopResult.PlaylistMatch -> soundCloudTopResult.playlist.id
                    else -> null
                }
            } else null
            val visibleScArtists = if (topScArtistId != null) {
                scArtists.filter { it.id != topScArtistId }
            } else {
                scArtists
            }
            val artistScAlbums = remember(scAlbums, soundCloudTopResult, isArtistSearch, topCollectionId) {
                if (isArtistSearch) {
                    TopResultRanker.selectSearchAlbums(
                        albums = scAlbums,
                        preferFullAlbums = true,
                        artistHint = (soundCloudTopResult as TopResult.Artist).user,
                    )
                } else {
                    scAlbums.filter { it.id != topCollectionId }
                }
            }
            val visibleScTracks = remember(scTracks, artistScAlbums, isArtistSearch) {
                if (isArtistSearch) {
                    TopResultRanker.filterArtistSearchTracks(
                        tracks = scTracks,
                        albums = artistScAlbums,
                        isArtistSearch = true,
                    )
                } else {
                    scTracks
                }
            }
            val allScCollections = remember(scAlbums, rawScPlaylists) {
                (scAlbums + rawScPlaylists).distinctBy { it.id }
            }
            val visibleScPlaylists = remember(allScCollections, scNonAlbumPlaylists, isArtistSearch, topCollectionId) {
                val base = if (isArtistSearch) scNonAlbumPlaylists else allScCollections
                base.filter { it.id != topCollectionId }
            }

            BoxWithConstraints(Modifier.fillMaxSize()) {
                val availableWidth = maxWidth
                val isWideArtistLayout = isArtistSearch && availableWidth >= 660.dp
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 180.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                var globalIndex = 0
                val isScrolling = listState.isScrollInProgress

                val corrected = homeViewModel.searchCorrectedQuery
                if (corrected != null && homeViewModel.searchQuery.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.search_showing_results_for, corrected),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                }

                if (isWideArtistLayout && soundCloudTopResult != null) {
                    item {
                        ArtistSearchWideHeroRow(
                            topResult = soundCloudTopResult,
                            allTracks = scTracks,
                            filteredTracks = visibleScTracks,
                            remainingArtists = visibleScArtists,
                            artistAlbums = artistScAlbums,
                            isSpotify = false,
                            homeViewModel = homeViewModel,
                            playerViewModel = playerViewModel,
                            downloadedIds = downloadedIds,
                            downloadProgress = downloadProgress,
                            artistNavId = { it.profileNavId },
                            playlistNavId = { it.id.toString() },
                            onNavigate = onNavigate,
                            onPlaylistOptionClick = { selectedPlaylistForMenu = it },
                        )
                    }
                } else {
                    if (soundCloudTopResult != null && activeFilter == SearchFilter.ALL) {
                        item {
                            val idx = globalIndex++
                            StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                SearchTopResultCardHost(
                                    topResult = soundCloudTopResult,
                                    allTracks = scTracks,
                                    isSpotify = false,
                                    homeViewModel = homeViewModel,
                                    playerViewModel = playerViewModel,
                                    artistNavId = { it.profileNavId },
                                    playlistNavId = { it.id.toString() },
                                    onNavigate = onNavigate,
                                    onPlaylistOptionClick = { selectedPlaylistForMenu = it },
                                )
                            }
                        }
                    }

                    if (visibleScArtists.isNotEmpty() && (activeFilter == SearchFilter.ALL || activeFilter == SearchFilter.ARTISTS)) {
                        if (activeFilter == SearchFilter.ALL) item {
                            val idx = globalIndex++; StaggeredItem(
                            idx,
                            key = homeViewModel.searchQuery,
                            isScrolling = isScrolling
                        ) {
                            Text(
                                stringResource(R.string.lib_artists),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                        }
                        if (activeFilter == SearchFilter.ARTISTS) {
                            searchArtistsGridSection(
                                artists = scArtists,
                                availableWidth = availableWidth,
                                keyPrefix = "sc-artist",
                            ) { artist ->
                                homeViewModel.noteOpenedArtist(artist)
                                onNavigate(artist.profileNavId)
                            }
                        } else item {
                            val idx = globalIndex++; StaggeredItem(
                            idx,
                            key = homeViewModel.searchQuery,
                            isScrolling = isScrolling
                        ) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                items(visibleScArtists) { artist ->
                                    ArtistCircle(artist) {
                                        homeViewModel.noteOpenedArtist(artist)
                                        onNavigate(artist.profileNavId)
                                    }
                                }
                            }
                        }
                        }
                    }

                    // ALBUMS SECTION (above Tracks when searching an artist, or dedicated ALBUMS tab)
                    if (isArtistSearch && artistScAlbums.isNotEmpty()) {
                        item {
                            val idx = globalIndex++
                            StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                Text(
                                    stringResource(R.string.lib_albums),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp)
                                )
                            }
                        }
                        item {
                            val idx = globalIndex++
                            StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    items(artistScAlbums) { album ->
                                        SquareCard(album) {
                                            homeViewModel.noteOpenedPlaylist(album, album.id.toString())
                                            onNavigate(album.id.toString())
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val tracksToDisplay = if (activeFilter == SearchFilter.ALL) visibleScTracks else scTracks
                    if (tracksToDisplay.isNotEmpty() && (activeFilter == SearchFilter.ALL || activeFilter == SearchFilter.TRACKS)) {
                        if (activeFilter == SearchFilter.ALL) item {
                            val idx = globalIndex++; StaggeredItem(
                            idx,
                            key = homeViewModel.searchQuery,
                            isScrolling = isScrolling
                        ) {
                            Text(
                                stringResource(R.string.profile_tracks),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
                            )
                        }
                        }
                        itemsIndexed(tracksToDisplay) { index, track ->
                            val idx = globalIndex++; StaggeredItem(
                            idx,
                            key = homeViewModel.searchQuery,
                            isScrolling = isScrolling
                        ) {
                            TrackListItem(
                                track = track,
                                isVerifiedMatch = homeViewModel.isVerifiedMatch(track),
                                currentlyPlayingTrack = playerViewModel.uiCurrentTrack,
                                index = index,
                                isDownloading = downloadProgress[track.id] != null,
                                isDownloaded = downloadedIds.contains(track.id),
                                downloadProgress = downloadProgress[track.id] ?: 0,
                                onClick = {
                                    homeViewModel.noteOpenedTrack(track)
                                    playerViewModel.playPlaylist(listOf(track), 0)
                                },
                                onOptionClick = { playerViewModel.showTrackOptions(track) })
                        }
                        }
                    }

                }

                val playlistsForTab = if (activeFilter == SearchFilter.PLAYLISTS) {
                    allScCollections
                } else {
                    visibleScPlaylists
                }
                if (playlistsForTab.isNotEmpty() && (activeFilter == SearchFilter.ALL || activeFilter == SearchFilter.PLAYLISTS)) {
                    if (activeFilter == SearchFilter.ALL) item {
                        val idx = globalIndex++; StaggeredItem(
                        idx,
                        key = homeViewModel.searchQuery,
                        isScrolling = isScrolling
                    ) {
                        Text(
                            stringResource(R.string.lib_playlists),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
                        )
                    }
                    }
                    if (activeFilter == SearchFilter.PLAYLISTS) items(playlistsForTab) { playlist ->
                        val idx = globalIndex++
                        StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                            DynamicPlaylistCard(
                                playlist = playlist,
                                isGrid = false,
                                modifier = Modifier.padding(horizontal = 16.dp),
                                onOptionClick = { selectedPlaylistForMenu = playlist },
                                onClick = {
                                    homeViewModel.noteOpenedPlaylist(playlist, playlist.id.toString())
                                    onNavigate(playlist.id.toString())
                                }
                            )
                        }
                    }
                    else item {
                        val idx = globalIndex++; StaggeredItem(
                        idx,
                        key = homeViewModel.searchQuery,
                        isScrolling = isScrolling
                    ) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(playlistsForTab) { playlist ->
                                SquareCard(playlist) {
                                    homeViewModel.noteOpenedPlaylist(playlist, playlist.id.toString())
                                    onNavigate(
                                        playlist.id.toString()
                                    )
                                }
                            }
                        }
                    }
                    }
                }
                if (scTracks.isEmpty() && scArtists.isEmpty() && scAlbums.isEmpty() && scNonAlbumPlaylists.isEmpty()) item {
                    Box(
                        modifier = Modifier.fillParentMaxSize(),
                        contentAlignment = Alignment.Center
                    ) { Text(stringResource(R.string.no_results), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (homeViewModel.isSearchLoadingMore) item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp), contentAlignment = Alignment.Center
                    ) { ContainedLoadingIndicator() }
                }
            }
            }
        }
    }

    if (selectedPlaylistForMenu != null) {
        val playlist = selectedPlaylistForMenu!!
        val permalink =
            playlist.permalinkUrl ?: if (playlist.id > 0) "https://soundcloud.com/playlists/${playlist.id}" else ""
        val likedPlaylistsRepo by LikeRepository.likedPlaylists.collectAsState()
        val libraryPlaylistId = remember(playlist.id, playlist.permalinkUrl) {
            com.alananasss.kittytune.data.local.ExternalPlaylists.libraryIdFor(playlist.permalinkUrl, playlist.id)
        }
        val isPlaylistLiked = remember(libraryPlaylistId, likedPlaylistsRepo) {
            LikeRepository.isPlaylistLiked(libraryPlaylistId)
        }
        val primaryColor = MaterialTheme.colorScheme.primary

        com.alananasss.kittytune.ui.common.KittyModalBottomSheet(
            onDismissRequest = { selectedPlaylistForMenu = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 32.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                        .padding(horizontal = 8.dp)
                ) {
                    AsyncImage(
                        model = playlist.fullResArtwork,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlist.title ?: stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val typeLabel = if (playlist.isRealAlbum) stringResource(R.string.release_kind_album) else stringResource(R.string.search_kind_playlist)
                        val trackCount = playlist.trackCount?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.playlist_num_tracks, it, it) }
                        val detail = trackCount ?: (playlist.user?.username ?: stringResource(R.string.me_artist))
                        Text(
                            text = "$typeLabel • $detail",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val coroutineScope = rememberCoroutineScope()
                fun playHelper(shuffle: Boolean = false, insertNext: Boolean = false, addToQueue: Boolean = false, togetherCode: String? = null) {
                    coroutineScope.launch(Dispatchers.IO) {
                        val rawTracks: List<Track> = if (!playlist.tracks.isNullOrEmpty()) {
                            playlist.tracks!!
                        } else if (playlist.id > 0) {
                            try {
                                com.alananasss.kittytune.data.network.PlaylistSecretTokenStore.rememberFromPlaylist(playlist)
                                val api = com.alananasss.kittytune.data.network.RetrofitClient.create(context)
                                val urn = playlist.urn?.takeIf { it.startsWith("soundcloud:") }
                                    ?: com.alananasss.kittytune.data.network.playlistUrnForId(playlist.id)
                                val online = com.alananasss.kittytune.data.network.SoundCloudPlaylistRepository.fetcher
                                    .fetchPlaylistResult(api, urn, playlist.secretToken)
                                    .playlist.let { com.alananasss.kittytune.data.DownloadManager.joinPlaylistParts(it) }
                                online.tracks ?: emptyList()
                            } catch (e: Exception) {
                                emptyList()
                            }
                        } else emptyList()

                        val tracks = if (rawTracks.isNotEmpty()) {
                            try {
                                com.alananasss.kittytune.data.DownloadManager.hydrateTracksIfNeeded(rawTracks)
                            } catch (_: Exception) {
                                rawTracks
                            }
                        } else emptyList()

                        if (togetherCode != null) {
                            kotlinx.coroutines.withContext(Dispatchers.Main) {
                                com.alananasss.kittytune.data.together.Together.proposePlaylist(togetherCode, tracks)
                                selectedPlaylistForMenu = null
                            }
                        } else if (tracks.isNotEmpty()) {
                            kotlinx.coroutines.withContext(Dispatchers.Main) {
                                if (shuffle) {
                                    playerViewModel.playPlaylistShuffled(tracks)
                                } else if (insertNext) {
                                    playerViewModel.insertNext(tracks)
                                } else if (addToQueue) {
                                    playerViewModel.addToQueue(tracks)
                                } else {
                                    playerViewModel.playPlaylist(
                                        tracks,
                                        0,
                                        PlaybackContext(
                                            context.getString(R.string.context_playlist, playlist.title.orEmpty()),
                                            // A provider playlist opens again by its urn, a SoundCloud one by its id.
                                            playlist.urn?.takeUnless { it.startsWith("soundcloud:") } ?: playlist.id.toString(),
                                            playlist.artworkUrl,
                                            artistName = playlist.user?.username,
                                            isVerified = playlist.user?.verified == true
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                val togetherCode by com.alananasss.kittytune.data.together.Together.active.collectAsState()
                val playlistActionItems = remember(playlist, isPlaylistLiked, primaryColor, togetherCode) {
                    listOf(
                        Triple(Icons.Rounded.PlayArrow, context.getString(R.string.btn_play)) {
                            playHelper(shuffle = false)
                            selectedPlaylistForMenu = null
                        },
                        Triple(Icons.Default.Shuffle, context.getString(R.string.btn_shuffle)) {
                            playHelper(shuffle = true)
                            selectedPlaylistForMenu = null
                        },
                        Triple(Icons.AutoMirrored.Rounded.PlaylistPlay, context.getString(R.string.menu_play_next)) {
                            playHelper(insertNext = true)
                            selectedPlaylistForMenu = null
                        },
                        Triple(Icons.AutoMirrored.Rounded.QueueMusic, context.getString(R.string.menu_add_queue)) {
                            playHelper(addToQueue = true)
                            selectedPlaylistForMenu = null
                        },
                        *listOfNotNull(togetherCode?.let { code ->
                            Triple(Icons.Rounded.Groups, context.getString(R.string.together_propose_playlist)) {
                                playHelper(togetherCode = code)
                            }
                        }).toTypedArray(),
                        Triple(
                            if (isPlaylistLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            if (isPlaylistLiked) context.getString(R.string.action_unlike) else context.getString(R.string.player_like_action)
                        ) {
                            if (!isPlaylistLiked) {
                                    val isExternal = com.alananasss.kittytune.data.local.ExternalPlaylists.isExternalProvider(
                                        playlist.permalinkUrl, playlist.urn
                                    )
                                    com.alananasss.kittytune.data.DownloadManager.importPlaylistToLibrary(
                                        playlist = playlist,
                                        tracks = playlist.tracks ?: emptyList(),
                                        syncToCloud = !isExternal,
                                        likePlaylist = true
                                    )
                            } else {
                                LikeRepository.togglePlaylistLike(
                                    libraryPlaylistId,
                                    false,
                                    playlist.permalinkUrl ?: "",
                                    playlist.urn ?: ""
                                )
                            }
                        },
                        Triple(Icons.Outlined.Share, context.getString(R.string.btn_share)) {
                            if (permalink.isNotEmpty()) {
                                com.alananasss.kittytune.ui.share.ShareLink.request(
                                    context,
                                    com.alananasss.kittytune.ui.share.ShareLink.shareableOf(playlist.copy(permalinkUrl = permalink)),
                                    permalink,
                                )
                            }
                            selectedPlaylistForMenu = null
                        }
                    )
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(playlistActionItems) { (icon, text, action) ->
                        val tint =
                            if (text == context.getString(R.string.action_unlike)) primaryColor else MaterialTheme.colorScheme.onSurface
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .hapticClickable { action() }
                                .padding(8.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = text,
                                modifier = Modifier.size(32.dp),
                                tint = tint
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = text,
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = tint
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchTopResultCardHost(
    topResult: TopResult,
    allTracks: List<Track>,
    isSpotify: Boolean,
    homeViewModel: HomeViewModel,
    playerViewModel: PlayerViewModel,
    artistNavId: (User) -> String,
    playlistNavId: (Playlist) -> String,
    onNavigate: (String) -> Unit,
    onPlaylistOptionClick: (Playlist) -> Unit,
) {
    val isCurrentTrackPlaying = topResult is TopResult.TrackMatch &&
        playerViewModel.uiCurrentTrack?.id == topResult.track.id &&
        playerViewModel.isPlaying

    val onPrimaryClick: () -> Unit = {
        when (topResult) {
            is TopResult.Artist -> {
                homeViewModel.noteOpenedArtist(topResult.user)
                onNavigate(artistNavId(topResult.user))
            }
            is TopResult.TrackMatch -> {
                if (isCurrentTrackPlaying) {
                    playerViewModel.togglePlayPause()
                } else {
                    homeViewModel.noteOpenedTrack(topResult.track)
                    val queue = listOf(topResult.track) + allTracks.filter { it.id != topResult.track.id }
                    playerViewModel.playPlaylist(queue, 0)
                }
            }
            is TopResult.Album -> {
                val dest = playlistNavId(topResult.playlist)
                homeViewModel.noteOpenedPlaylist(topResult.playlist, dest)
                onNavigate(dest)
            }
            is TopResult.PlaylistMatch -> {
                val dest = playlistNavId(topResult.playlist)
                homeViewModel.noteOpenedPlaylist(topResult.playlist, dest)
                onNavigate(dest)
            }
        }
    }

    val onPlayClick: () -> Unit = {
        when (topResult) {
            is TopResult.Artist -> {
                homeViewModel.noteOpenedArtist(topResult.user)
                val normArtist = TopResultRanker.normalize(topResult.user.username.orEmpty())
                val artistTracks = allTracks.filter { t ->
                    TopResultRanker.normalize(t.displayArtist) == normArtist ||
                        TopResultRanker.normalize(t.user?.username.orEmpty()) == normArtist
                }
                val toPlay = artistTracks.ifEmpty { allTracks }
                if (toPlay.isNotEmpty()) {
                    playerViewModel.playPlaylist(toPlay, 0)
                } else {
                    onNavigate(artistNavId(topResult.user))
                }
            }
            is TopResult.TrackMatch -> onPrimaryClick()
            is TopResult.Album -> {
                val dest = playlistNavId(topResult.playlist)
                homeViewModel.noteOpenedPlaylist(topResult.playlist, dest)
                val preloaded = topResult.playlist.tracks
                if (!preloaded.isNullOrEmpty()) {
                    playerViewModel.playPlaylist(preloaded, 0)
                } else {
                    onNavigate(dest)
                }
            }
            is TopResult.PlaylistMatch -> {
                val dest = playlistNavId(topResult.playlist)
                homeViewModel.noteOpenedPlaylist(topResult.playlist, dest)
                val preloaded = topResult.playlist.tracks
                if (!preloaded.isNullOrEmpty()) {
                    playerViewModel.playPlaylist(preloaded, 0)
                } else {
                    onNavigate(dest)
                }
            }
        }
    }

    val onSecondaryAction: () -> Unit = when (topResult) {
        is TopResult.Artist -> ({
            homeViewModel.noteOpenedArtist(topResult.user)
            onNavigate(artistNavId(topResult.user))
        })
        is TopResult.TrackMatch -> ({ playerViewModel.showTrackOptions(topResult.track) })
        is TopResult.Album -> ({ onPlaylistOptionClick(topResult.playlist) })
        is TopResult.PlaylistMatch -> ({ onPlaylistOptionClick(topResult.playlist) })
    }

    SearchTopResultHeroCard(
        result = topResult,
        onPrimaryClick = onPrimaryClick,
        onPlayClick = onPlayClick,
        onSecondaryAction = onSecondaryAction,
        isCurrentlyPlaying = isCurrentTrackPlaying,
        isSpotify = isSpotify,
        showTopResultBadge = true,
    )
}

/**
 * Wide-screen / tablet two-column artist search layout:
 *  - Left column: Top Result card + horizontal scrollable Artists row constrained to the card width.
 *  - Right column: Horizontal scrollable Albums row (strictly albums, never playlists) + Tracks
 *    underneath (excluding tracks belonging to an album).
 */
@Composable
private fun ArtistSearchWideHeroRow(
    topResult: TopResult,
    allTracks: List<Track>,
    filteredTracks: List<Track>,
    remainingArtists: List<User>,
    artistAlbums: List<Playlist>,
    isSpotify: Boolean,
    homeViewModel: HomeViewModel,
    playerViewModel: PlayerViewModel,
    downloadedIds: Set<Long>,
    downloadProgress: Map<Long, Int> = emptyMap(),
    artistNavId: (User) -> String,
    playlistNavId: (Playlist) -> String,
    onNavigate: (String) -> Unit,
    onPlaylistOptionClick: (Playlist) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SearchTopResultCardHost(
                topResult = topResult,
                allTracks = allTracks,
                isSpotify = isSpotify,
                homeViewModel = homeViewModel,
                playerViewModel = playerViewModel,
                artistNavId = artistNavId,
                playlistNavId = playlistNavId,
                onNavigate = onNavigate,
                onPlaylistOptionClick = onPlaylistOptionClick,
            )
            if (remainingArtists.isNotEmpty()) {
                Text(
                    stringResource(R.string.lib_artists),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(remainingArtists) { artist ->
                        ArtistCircle(artist) {
                            homeViewModel.noteOpenedArtist(artist)
                            onNavigate(artistNavId(artist))
                        }
                    }
                }
            }
        }
        if (artistAlbums.isNotEmpty() || filteredTracks.isNotEmpty()) {
            Column(modifier = Modifier.weight(1.1f)) {
                if (artistAlbums.isNotEmpty()) {
                    Text(
                        stringResource(R.string.lib_albums),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 10.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(start = 8.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(artistAlbums) { album ->
                            SquareCard(album) {
                                val dest = playlistNavId(album)
                                homeViewModel.noteOpenedPlaylist(album, dest)
                                onNavigate(dest)
                            }
                        }
                    }
                }
                if (filteredTracks.isNotEmpty()) {
                    Text(
                        stringResource(R.string.profile_tracks),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp),
                    )
                    filteredTracks.take(5).forEachIndexed { index, track ->
                        TrackListItem(
                            track = track,
                            isVerifiedMatch = homeViewModel.isVerifiedMatch(track),
                            currentlyPlayingTrack = playerViewModel.uiCurrentTrack,
                            index = index,
                            isDownloading = downloadProgress[track.id] != null,
                            isDownloaded = downloadedIds.contains(track.id),
                            downloadProgress = downloadProgress[track.id] ?: 0,
                            onClick = {
                                homeViewModel.noteOpenedTrack(track)
                                playerViewModel.playPlaylist(filteredTracks, index)
                            },
                            onOptionClick = { playerViewModel.showTrackOptions(track) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ProviderSearchResults(
    tracks: List<Track>,
    artists: List<User>,
    albums: List<Playlist>,
    playlists: List<Playlist>,
    homeViewModel: HomeViewModel,
    playerViewModel: PlayerViewModel,
    downloadedIds: Set<Long>,
    activeFilter: SearchFilter,
    onNavigate: (String) -> Unit,
    onPlaylistOptionClick: (Playlist) -> Unit
) {
    val listState = rememberLazyListState()
    val isScrolling = listState.isScrollInProgress
    var globalIndex = 0

    val tracksSnapshot = tracks.toList()
    val artistsSnapshot = artists.toList()
    val rawAlbums = albums.toList()
    val rawPlaylists = playlists.toList()
    val albumsSnapshot = remember(rawAlbums, rawPlaylists) {
        TopResultRanker.selectSearchAlbums(albums = rawAlbums, extraPlaylists = rawPlaylists)
    }
    val playlistsSnapshot = remember(rawPlaylists, albumsSnapshot) {
        TopResultRanker.filterNonAlbumPlaylists(playlists = rawPlaylists, excludedAlbums = albumsSnapshot)
    }

    val hasTracks = tracksSnapshot.isNotEmpty()
    val hasArtists = artistsSnapshot.isNotEmpty()
    val hasAlbums = albumsSnapshot.isNotEmpty()
    val hasPlaylists = playlistsSnapshot.isNotEmpty()

    val providerTopResult = remember(
        artistsSnapshot,
        tracksSnapshot,
        albumsSnapshot,
        playlistsSnapshot,
        homeViewModel.searchQuery,
    ) {
        TopResultRanker.findTopResult(
            query = homeViewModel.searchQuery,
            artists = artistsSnapshot,
            tracks = tracksSnapshot,
            albums = albumsSnapshot,
            playlists = playlistsSnapshot,
            timesPicked = { key ->
                com.alananasss.kittytune.data.search.SearchPicks.timesPickedKey(homeViewModel.searchQuery, key)
            },
        )
    }

    if (!hasTracks && !hasArtists && !hasAlbums && !hasPlaylists) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(stringResource(R.string.no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        val isArtistSearch = activeFilter == SearchFilter.ALL && providerTopResult is TopResult.Artist
        val topProvArtistId = if (activeFilter == SearchFilter.ALL) (providerTopResult as? TopResult.Artist)?.user?.id else null
        val topCollectionId = if (activeFilter == SearchFilter.ALL) {
            when (providerTopResult) {
                is TopResult.Album -> providerTopResult.playlist.id
                is TopResult.PlaylistMatch -> providerTopResult.playlist.id
                else -> null
            }
        } else null
        val visibleProvArtists = if (topProvArtistId != null) {
            artistsSnapshot.filter { it.id != topProvArtistId }
        } else {
            artistsSnapshot
        }
        val artistProvAlbums = remember(albumsSnapshot, providerTopResult, isArtistSearch, topCollectionId) {
            if (isArtistSearch) {
                TopResultRanker.selectSearchAlbums(
                    albums = albumsSnapshot,
                    preferFullAlbums = true,
                    artistHint = (providerTopResult as TopResult.Artist).user,
                )
            } else {
                albumsSnapshot.filter { it.id != topCollectionId }
            }
        }
        val visibleProvTracks = remember(tracksSnapshot, artistProvAlbums, isArtistSearch) {
            if (isArtistSearch) {
                TopResultRanker.filterArtistSearchTracks(
                    tracks = tracksSnapshot,
                    albums = artistProvAlbums,
                    isArtistSearch = true,
                )
            } else {
                tracksSnapshot
            }
        }
        val allProvCollections = remember(albumsSnapshot, playlistsSnapshot) {
            (albumsSnapshot + playlistsSnapshot).distinctBy { it.id }
        }
        val visibleProvPlaylists = remember(allProvCollections, playlistsSnapshot, isArtistSearch, topCollectionId) {
            val base = if (isArtistSearch) playlistsSnapshot else allProvCollections
            base.filter { it.id != topCollectionId }
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val availableWidth = maxWidth
            val isWideArtistLayout = isArtistSearch && availableWidth >= 660.dp
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 180.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (isWideArtistLayout && providerTopResult != null) {
                item {
                    ArtistSearchWideHeroRow(
                        topResult = providerTopResult,
                        allTracks = tracksSnapshot,
                        filteredTracks = visibleProvTracks,
                        remainingArtists = visibleProvArtists,
                        artistAlbums = artistProvAlbums,
                        isSpotify = false,
                        homeViewModel = homeViewModel,
                        playerViewModel = playerViewModel,
                        downloadedIds = downloadedIds,
                        artistNavId = { it.urn ?: it.id.toString() },
                        playlistNavId = { it.urn ?: it.permalink ?: it.id.toString() },
                        onNavigate = onNavigate,
                        onPlaylistOptionClick = onPlaylistOptionClick,
                    )
                }
            } else {
                // TOP RESULT EXPRESSIVE HERO CARD
                if (providerTopResult != null && activeFilter == SearchFilter.ALL) {
                    item {
                        val idx = globalIndex++
                        StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                            SearchTopResultCardHost(
                                topResult = providerTopResult,
                                allTracks = tracksSnapshot,
                                isSpotify = false,
                                homeViewModel = homeViewModel,
                                playerViewModel = playerViewModel,
                                artistNavId = { it.urn ?: it.id.toString() },
                                playlistNavId = { it.urn ?: it.permalink ?: it.id.toString() },
                                onNavigate = onNavigate,
                                onPlaylistOptionClick = onPlaylistOptionClick,
                            )
                        }
                    }
                }

                // ARTISTS SECTION
                if (visibleProvArtists.isNotEmpty() && (activeFilter == SearchFilter.ALL || activeFilter == SearchFilter.ARTISTS)) {
                    if (activeFilter == SearchFilter.ALL) {
                        item {
                            val idx = globalIndex++
                            StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                Text(
                                    stringResource(R.string.lib_artists),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                        item {
                            val idx = globalIndex++
                            StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    items(visibleProvArtists) { artist ->
                                        ArtistCircle(artist) {
                                            homeViewModel.noteOpenedArtist(artist)
                                            onNavigate(artist.urn ?: artist.id.toString())
                                        }
                                    }
                                }
                            }
                        }
                    } else if (activeFilter == SearchFilter.ARTISTS) {
                        searchArtistsGridSection(
                            artists = artistsSnapshot,
                            availableWidth = availableWidth,
                            keyPrefix = "prov-artist",
                        ) { artist ->
                            homeViewModel.noteOpenedArtist(artist)
                            onNavigate(artist.urn ?: artist.id.toString())
                        }
                    }
                }

                // ALBUMS SECTION (above Tracks when searching an artist)
                if (isArtistSearch && artistProvAlbums.isNotEmpty()) {
                    item {
                        val idx = globalIndex++
                        StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                            Text(
                                stringResource(R.string.lib_albums),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp)
                            )
                        }
                    }
                    item {
                        val idx = globalIndex++
                        StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                items(artistProvAlbums) { album ->
                                    SquareCard(album) {
                                        val dest = album.urn ?: album.permalink ?: album.id.toString()
                                        homeViewModel.noteOpenedPlaylist(album, dest)
                                        onNavigate(dest)
                                    }
                                }
                            }
                        }
                    }
                }

                // TRACKS SECTION
                val tracksToDisplay = if (activeFilter == SearchFilter.ALL) visibleProvTracks else tracksSnapshot
                if (tracksToDisplay.isNotEmpty() && (activeFilter == SearchFilter.ALL || activeFilter == SearchFilter.TRACKS)) {
                    if (activeFilter == SearchFilter.ALL) {
                        item {
                            val idx = globalIndex++
                            StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                                Text(
                                    stringResource(R.string.profile_tracks),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
                                )
                            }
                        }
                    }
                    itemsIndexed(tracksToDisplay) { index, track ->
                        val idx = globalIndex++
                        StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                            val isDownloaded = downloadedIds.contains(track.id)
                            TrackListItem(
                                track = track,
                                isVerifiedMatch = homeViewModel.isVerifiedMatch(track),
                                currentlyPlayingTrack = playerViewModel.uiCurrentTrack,
                                index = index,
                                isDownloading = false,
                                isDownloaded = isDownloaded,
                                downloadProgress = 0,
                                onClick = {
                                    homeViewModel.noteOpenedTrack(track)
                                    playerViewModel.playPlaylist(tracksToDisplay, index)
                                },
                                onOptionClick = { playerViewModel.showTrackOptions(track) }
                            )
                        }
                    }
                }

            }

            // PLAYLISTS SECTION (albums + playlists combined, except artist-search ALL where Albums shelf renders above)
            val playlistsForTab = if (activeFilter == SearchFilter.PLAYLISTS) allProvCollections else visibleProvPlaylists
            if (playlistsForTab.isNotEmpty() && (activeFilter == SearchFilter.ALL || activeFilter == SearchFilter.PLAYLISTS)) {
                if (activeFilter == SearchFilter.ALL) {
                    item {
                        val idx = globalIndex++
                        StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                            Text(
                                stringResource(R.string.lib_playlists),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
                            )
                        }
                    }
                    item {
                        val idx = globalIndex++
                        StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                items(playlistsForTab) { playlist ->
                                    SquareCard(playlist) {
                                        val dest = playlist.urn ?: playlist.permalink ?: playlist.id.toString()
                                        homeViewModel.noteOpenedPlaylist(playlist, dest)
                                        onNavigate(dest)
                                    }
                                }
                            }
                        }
                    }
                } else if (activeFilter == SearchFilter.PLAYLISTS) {
                    items(playlistsForTab) { playlist ->
                        val idx = globalIndex++
                        StaggeredItem(idx, key = homeViewModel.searchQuery, isScrolling = isScrolling) {
                            DynamicPlaylistCard(
                                playlist = playlist,
                                isGrid = false,
                                modifier = Modifier.padding(horizontal = 16.dp),
                                onOptionClick = { onPlaylistOptionClick(playlist) },
                                onClick = {
                                    val dest = playlist.urn ?: playlist.permalink ?: playlist.id.toString()
                                    homeViewModel.noteOpenedPlaylist(playlist, dest)
                                    onNavigate(dest)
                                }
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
fun StaggeredItem(
    index: Int,
    key: Any? = null,
    isScrolling: Boolean = false,
    content: @Composable () -> Unit
) {
    var hasAnimated by rememberSaveable(key) { mutableStateOf(false) }

    val skipAnimation = hasAnimated || index >= 8 || isScrolling

    val alpha = remember(key) { Animatable(if (skipAnimation) 1f else 0f) }
    val offsetY = remember(key) { Animatable(if (skipAnimation) 0f else 20f) }
    val scale = remember(key) { Animatable(if (skipAnimation) 1f else 0.95f) }

    LaunchedEffect(key) {
        if (!skipAnimation) {
            val staggerDelay = index * 30L
            delay(staggerDelay)
            val a = launch { alpha.animateTo(1f, animationSpec = tween(200)) }
            val o = launch { offsetY.animateTo(0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) }
            val s = launch { scale.animateTo(1f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) }
            a.join()
            o.join()
            s.join()
            hasAnimated = true
        }
    }

    Box(
        modifier = Modifier
            .graphicsLayer {
                this.alpha = alpha.value
                this.translationY = offsetY.value * density
                this.scaleX = scale.value
                this.scaleY = scale.value
            }
    ) {
        content()
    }
}

@Composable
fun rememberMonetColor(key: String): Color {
    val isDark = isSystemInDarkTheme()
    return remember(key, isDark) {
        val hue = abs(key.hashCode()) % 360f
        val saturation = if (isDark) 0.5f else 0.6f
        val lightness = if (isDark) 0.35f else 0.85f
        Color.hsl(hue, saturation, lightness)
    }
}

@Composable
fun getCategoryGradient(seedColor: Color): Brush {
    val isDark = isSystemInDarkTheme()
    val startAlpha = if (isDark) 0.4f else 0.3f
    val endAlpha = if (isDark) 0.1f else 0.05f
    return Brush.linearGradient(
        colors = listOf(seedColor.copy(alpha = startAlpha), seedColor.copy(alpha = endAlpha)),
        start = androidx.compose.ui.geometry.Offset.Zero,
        end = androidx.compose.ui.geometry.Offset.Infinite
    )
}

@Composable
fun ArtistCircle(user: User, onClick: () -> Unit) {
    val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
    if (user.id in blockedArtistIds) return

    Column(
        horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier
            .width(120.dp)
            .hapticClickable { onClick() }) {
        ArtistAvatar(
            avatarUrl = user.avatarUrl, enableViewer = false, modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text(
                text = user.username ?: stringResource(R.string.unknown_artist),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (user.verified) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Rounded.Verified,
                    null,
                    tint = if (user.urn?.startsWith("spotify") == true) Color(0xFF1DB954) else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreenShimmer() {
    val windowSize = rememberWindowSizeInfo()
    val isTablet = windowSize.isTablet
    val gutter = if (isTablet) 20.dp else 16.dp
    val scheme = MaterialTheme.colorScheme
    val cookie = MaterialShapes.Cookie9Sided.toShape()

    ShimmerHost(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 180.dp),
            verticalArrangement = Arrangement.spacedBy(36.dp),
            userScrollEnabled = false,
        ) {
            item(key = "home_hero_shimmer") {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = gutter)
                        .padding(top = 16.dp),
                ) {
                    val wide = maxWidth >= 900.dp
                    val tabletPortrait = isTablet && !wide
                    val avatarSize = when {
                        wide -> 148.dp
                        tabletPortrait -> 116.dp
                        else -> 84.dp
                    }
                    val ring = when {
                        wide -> 7.dp
                        tabletPortrait -> 5.dp
                        else -> 4.dp
                    }
                    val identity: @Composable (Modifier) -> Unit = { m ->
                        Row(m, verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(avatarSize)
                                    .clip(cookie)
                                    .background(scheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                ShimmerShape(
                                    shape = cookie,
                                    modifier = Modifier.size(avatarSize - ring * 2),
                                    tone = ShimmerTone.Accent,
                                )
                            }
                            Spacer(Modifier.width(if (wide) 22.dp else 16.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(if (wide) 10.dp else 7.dp),
                            ) {
                                ShimmerLine(
                                    Modifier.width(if (wide) 140.dp else 112.dp).height(12.dp),
                                    tone = ShimmerTone.Accent,
                                )
                                ShimmerLine(
                                    Modifier.width(if (wide) 200.dp else 156.dp).height(if (wide) 24.dp else 20.dp),
                                )
                                ShimmerLine(
                                    Modifier.width(if (wide) 168.dp else 132.dp).height(if (wide) 34.dp else 26.dp),
                                )
                            }
                        }
                    }
                    val shortcuts: @Composable (Modifier) -> Unit = { m ->
                        Column(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            repeat(2) { r ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    repeat(2) { c ->
                                        val isLikes = r == 1 && c == 1
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(60.dp)
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(
                                                    if (isLikes) scheme.primaryContainer.copy(alpha = 0.35f)
                                                    else scheme.surfaceContainer
                                                )
                                                .padding(7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            ShimmerBox(
                                                modifier = Modifier.size(46.dp),
                                                shape = if (isLikes) cookie else RoundedCornerShape(13.dp),
                                                tone = if (isLikes) ShimmerTone.Accent else ShimmerTone.OnContainer,
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            ShimmerLine(
                                                Modifier.fillMaxWidth(if (isLikes) 0.58f else 0.72f).height(13.dp),
                                                tone = ShimmerTone.OnContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (wide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            identity(Modifier.weight(1f))
                            Spacer(Modifier.width(24.dp))
                            shortcuts(Modifier.weight(1f))
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            identity(Modifier.fillMaxWidth())
                            shortcuts(Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            item(key = "home_wave_shimmer") {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = gutter),
                ) {
                    val singleRowModes = maxWidth >= 520.dp
                    val modeGap = ButtonGroupDefaults.ConnectedSpaceBetween
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(32.dp))
                            .background(scheme.surfaceContainer)
                            .padding(bottom = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = 20.dp, bottomEnd = 20.dp))
                                .background(scheme.surfaceContainerHigh)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ShimmerLine(Modifier.width(96.dp).height(12.dp), tone = ShimmerTone.Accent)
                                    ShimmerLine(Modifier.fillMaxWidth(0.74f).height(24.dp), tone = ShimmerTone.OnContainer)
                                    ShimmerLine(Modifier.fillMaxWidth(0.56f).height(13.dp), tone = ShimmerTone.OnContainer)
                                }
                                Spacer(Modifier.width(14.dp))
                                ShimmerShape(
                                    shape = cookie,
                                    modifier = Modifier.size(100.dp),
                                    tone = ShimmerTone.Accent,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ShimmerPill(width = 148.dp, height = 56.dp, tone = ShimmerTone.Accent)
                                ShimmerCircle(size = 56.dp, tone = ShimmerTone.OnContainer)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (singleRowModes) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(modeGap),
                            ) {
                                repeat(4) { i ->
                                    val shape = when (i) {
                                        0 -> RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 8.dp, bottomEnd = 8.dp)
                                        3 -> RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 22.dp, bottomEnd = 22.dp)
                                        else -> RoundedCornerShape(8.dp)
                                    }
                                    ShimmerBox(
                                        modifier = Modifier.weight(1f).height(44.dp),
                                        shape = shape,
                                        tone = if (i == 0) ShimmerTone.Accent else ShimmerTone.OnContainer,
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(modeGap),
                            ) {
                                repeat(2) { r ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(modeGap)) {
                                        repeat(2) { c ->
                                            val shape = RoundedCornerShape(
                                                topStart = if (r == 0 && c == 0) 20.dp else 8.dp,
                                                topEnd = if (r == 0 && c == 1) 20.dp else 8.dp,
                                                bottomStart = if (r == 1 && c == 0) 20.dp else 8.dp,
                                                bottomEnd = if (r == 1 && c == 1) 20.dp else 8.dp,
                                            )
                                            ShimmerBox(
                                                modifier = Modifier.weight(1f).height(44.dp),
                                                shape = shape,
                                                tone = if (r == 0 && c == 0) ShimmerTone.Accent else ShimmerTone.OnContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "home_continue_shimmer") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShimmerShelfHeader(
                        modifier = Modifier.padding(horizontal = gutter),
                        badgeIndex = 2,
                        titleWidth = 172.dp,
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = gutter),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        userScrollEnabled = false,
                    ) {
                        items(5) { idx ->
                            Row(
                                modifier = Modifier
                                    .width(if (isTablet) 270.dp else 236.dp)
                                    .height(64.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(scheme.surfaceContainerHigh),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ShimmerBox(
                                    modifier = Modifier.size(64.dp),
                                    shape = RoundedCornerShape(0.dp),
                                    tone = ShimmerTone.OnContainer,
                                )
                                Column(
                                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    ShimmerLine(
                                        Modifier.fillMaxWidth(if (idx % 2 == 0) 0.78f else 0.62f).height(13.dp),
                                        tone = ShimmerTone.OnContainer,
                                    )
                                    ShimmerLine(
                                        Modifier.fillMaxWidth(0.44f).height(10.dp),
                                        tone = ShimmerTone.OnContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "home_cards_shimmer") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShimmerShelfHeader(
                        modifier = Modifier.padding(horizontal = gutter),
                        badgeIndex = 0,
                        titleWidth = 204.dp,
                        subtitleWidth = 138.dp,
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = gutter),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        userScrollEnabled = false,
                    ) {
                        items(6) { idx ->
                            SquareCardShimmer(
                                width = if (isTablet) 172.dp else 152.dp,
                                cornerRadius = 18.dp,
                                index = idx,
                            )
                        }
                    }
                }
            }

            item(key = "home_artists_shimmer") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShimmerShelfHeader(
                        modifier = Modifier.padding(horizontal = gutter),
                        badgeIndex = 4,
                        titleWidth = 164.dp,
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = gutter),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        userScrollEnabled = false,
                    ) {
                        items(6) { idx ->
                            ArtistCircleShimmer(
                                size = if (isTablet) 148.dp else 124.dp,
                                innerSize = if (isTablet) 118.dp else 98.dp,
                                index = idx,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryCard(
    item: HistoryItem,
    onClick: () -> Unit
) {
    val blockedTrackIds by com.alananasss.kittytune.data.BlockManager.blockedTrackIdsFlow.collectAsState()
    val blockedArtistIds by com.alananasss.kittytune.data.BlockManager.blockedArtistIdsFlow.collectAsState()
    if (item.numericId in blockedTrackIds || (item.type == "artist" && item.numericId in blockedArtistIds)) return

    Card(
        onClick = hapticAction(HapticKind.MEDIUM, onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.width(280.dp)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                when (item.id) {
                    "likes" -> Icon(
                        Icons.Rounded.Favorite,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )

                    "downloads" -> Icon(
                        Icons.Rounded.Folder,
                        null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(32.dp)
                    )

                    else -> {
                        if (item.type == "PROFILE") {
                            ArtistAvatar(
                                avatarUrl = item.imageUrl,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                                enableViewer = false
                            )
                        } else if (!item.imageUrl.isNullOrBlank()) {
                            val imageModel = if (item.imageUrl.startsWith("/")) {
                                java.io.File(item.imageUrl)
                            } else {
                                item.imageUrl
                            }
                            AsyncImage(
                                model = imageModel,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(16.dp))
            val context = androidx.compose.ui.platform.LocalContext.current
            val displayTitle = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionTitle(item.title, context)
            val displaySubtitle = com.alananasss.kittytune.utils.SoundCloudLocalizationUtils.localizeSectionSubtitle(item.subtitle, context) ?: item.subtitle

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun OfflineHomeView(
    onRetry: () -> Unit,
    onGoToDownloads: () -> Unit,
    backup: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 32.dp, bottom = if (backup != null) 180.dp else 32.dp),
        verticalArrangement = Arrangement.Center
    ) {
        if (backup != null) {
            backup()
            Spacer(Modifier.height(40.dp))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                modifier = Modifier.size(120.dp),
                shape = RoundedCornerShape(32.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(32.dp))

            Text(
                text = stringResource(R.string.home_offline_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                ),
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.home_offline_desc),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(Modifier.height(48.dp))

            Button(
                onClick = hapticAction(HapticKind.MEDIUM, onRetry),
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 24.dp)
            ) {
                Icon(Icons.Rounded.Refresh, null)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.home_offline_btn_retry), fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(12.dp))

            FilledTonalButton(
                onClick = hapticAction(HapticKind.UI, onGoToDownloads),
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 24.dp)
            ) {
                Icon(Icons.Rounded.Download, null)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.home_offline_btn_downloads), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HomeChartPreview(
    entriesState: List<ChartRepository.ChartEntry>,
    playerViewModel: PlayerViewModel,
    onOpenCharts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entriesState.isEmpty()) return
    val context = androidx.compose.ui.platform.LocalContext.current

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .hapticClickable(onClick = onOpenCharts)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.chart_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                SeeAllButton(onClick = onOpenCharts)
            }
            Spacer(Modifier.height(4.dp))
            entriesState.forEachIndexed { index, entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .hapticClickable {
                            playerViewModel.playPlaylist(
                                tracks = entriesState.map { it.track },
                                startIndex = index,
                                context = PlaybackContext(
                                    displayText = context.getString(R.string.chart_section_title),
                                    navigationId = "charts",
                                ),
                            )
                        }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.rank.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        color = if (entry.rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(32.dp),
                    )
                    AsyncImage(
                        model = entry.track.artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = entry.track.title.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = entry.track.displayArtist.ifBlank { entry.track.user?.username.orEmpty() },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun FromYourArtistsSection(
    releases: List<ArtistRelease>,
    playerViewModel: PlayerViewModel,
    onSeeAll: (() -> Unit)? = null,
) {
    val visible = rememberVisibleArtistReleases(releases)
    if (visible.isEmpty()) return

    val title = stringResource(R.string.home_from_your_artists)
    Column {
        ShelfHeader(
            title = title,
            subtitle = null,
            icon = androidx.compose.material.icons.Icons.Rounded.NewReleases,
            accent = shelfAccent(0),
            onSeeAll = onSeeAll,
        )
        ArtistReleaseStrip(
            releases = visible,
            onOptions = playerViewModel::showArtistReleaseOptions,
            onOpen = { release ->
                playerViewModel.openArtistRelease(
                    release,
                    PlaybackContext(displayText = title, navigationId = "home"),
                )
            },
        )
    }
}



@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchResultsShimmer(
    filter: SearchFilter,
    source: SearchSource,
    modifier: Modifier = Modifier,
) {
    val tracksOnly = source == SearchSource.YOUTUBE || source == SearchSource.VK
    val effectiveFilter = if (tracksOnly) SearchFilter.TRACKS else filter
    ShimmerHost(modifier = modifier) {
        when (effectiveFilter) {
            SearchFilter.TRACKS -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 180.dp),
                ) {
                    repeat(9) { index ->
                        TrackListItemShimmer(index = index)
                    }
                }
            }
            SearchFilter.PLAYLISTS -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 180.dp),
                ) {
                    repeat(9) { index ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ShimmerBox(
                                modifier = Modifier.size(56.dp),
                                shape = RoundedCornerShape(8.dp),
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                ShimmerLine(Modifier.fillMaxWidth(shimmerTitleFraction(index)).height(15.dp))
                                ShimmerLine(Modifier.fillMaxWidth(shimmerSubtitleFraction(index)).height(12.dp))
                            }
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                ShimmerCircle(size = 20.dp)
                            }
                        }
                    }
                }
            }
            SearchFilter.ARTISTS -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = ((maxWidth - 18.dp) / 182.dp).toInt().coerceIn(2, 5)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        repeat(3) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                repeat(columns) { col ->
                                    val idx = row * columns + col
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        ShimmerBox(
                                            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                            shape = CircleShape,
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        ShimmerLine(Modifier.fillMaxWidth(shimmerCardTitleFraction(idx).coerceAtMost(0.76f)).height(13.dp))
                                        Spacer(Modifier.height(5.dp))
                                        ShimmerLine(Modifier.fillMaxWidth(0.46f).height(10.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            SearchFilter.ALL -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 180.dp),
                ) {
                    // Top result hero card
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        val mediaSize = if (maxWidth >= 460.dp) 114.dp else 90.dp
                        Surface(
                            shape = RoundedCornerShape(32.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ShimmerPill(width = 86.dp, height = 26.dp, tone = ShimmerTone.Accent)
                                    ShimmerPill(width = 62.dp, height = 26.dp, tone = ShimmerTone.OnContainer)
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ShimmerShape(
                                        shape = MaterialShapes.Cookie12Sided.toShape(),
                                        modifier = Modifier.size(mediaSize),
                                        tone = ShimmerTone.OnContainer,
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        ShimmerLine(Modifier.fillMaxWidth(0.78f).height(22.dp), tone = ShimmerTone.OnContainer)
                                        ShimmerLine(Modifier.fillMaxWidth(0.48f).height(14.dp), tone = ShimmerTone.OnContainer)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ShimmerLine(Modifier.width(104.dp).height(13.dp), tone = ShimmerTone.Surface)
                                        ShimmerPill(width = 112.dp, height = 40.dp, tone = ShimmerTone.Accent)
                                    }
                                }
                            }
                        }
                    }

                    // Tracks section
                    ShimmerLine(
                        modifier = Modifier
                            .padding(start = 16.dp, top = 20.dp, bottom = 8.dp)
                            .width(96.dp)
                            .height(17.dp),
                    )
                    repeat(4) { index ->
                        TrackListItemShimmer(index = index)
                    }

                    // Artists row
                    ShimmerLine(
                        modifier = Modifier
                            .padding(start = 16.dp, top = 16.dp, bottom = 12.dp)
                            .width(88.dp)
                            .height(17.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        repeat(4) { index ->
                            Column(
                                modifier = Modifier.width(120.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                ShimmerCircle(size = 120.dp)
                                Spacer(Modifier.height(8.dp))
                                ShimmerLine(Modifier.fillMaxWidth(shimmerCardTitleFraction(index).coerceAtMost(0.74f)).height(14.dp))
                            }
                        }
                    }

                    // Playlists row
                    ShimmerLine(
                        modifier = Modifier
                            .padding(start = 16.dp, top = 24.dp, bottom = 12.dp)
                            .width(108.dp)
                            .height(17.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        repeat(4) { index ->
                            SquareCardShimmer(width = 140.dp, cornerRadius = 12.dp, index = index)
                        }
                    }
                }
            }
        }
    }
}
