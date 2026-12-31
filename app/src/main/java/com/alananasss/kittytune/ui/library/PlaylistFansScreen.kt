    package com.alananasss.kittytune.ui.library

    import androidx.compose.foundation.ExperimentalFoundationApi
    import androidx.compose.foundation.layout.*
    import androidx.compose.foundation.pager.HorizontalPager
    import androidx.compose.foundation.pager.rememberPagerState
    import androidx.compose.material.icons.Icons
    import androidx.compose.material.icons.automirrored.filled.ArrowBack
    import androidx.compose.material3.*
import com.alananasss.kittytune.ui.icons.Icon
    import androidx.compose.runtime.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.res.stringResource
    import androidx.compose.ui.text.style.TextOverflow
    import androidx.compose.ui.unit.dp
    import androidx.lifecycle.viewmodel.compose.viewModel
    import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
    import com.alananasss.kittytune.ui.track.GroupedUserListShimmer
    import com.alananasss.kittytune.ui.track.UserList // importing userlist from trackdetailscreen
    import kotlinx.coroutines.launch

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun PlaylistFansScreen(
        playlistId: String,
        initialTab: Int = 0,
        onBackClick: () -> Unit,
        onNavigate: (String) -> Unit,
        viewModel: PlaylistInfoViewModel = viewModel() // using the updated viewmodel
    ) {
        val pagerState = rememberPagerState(initialPage = initialTab) { 2 }
        val scope = rememberCoroutineScope()
        val tabs = listOf(
            stringResource(R.string.detail_likers),
            stringResource(R.string.detail_reposters)
        )

        LaunchedEffect(playlistId) {
            viewModel.loadPlaylistDetails(playlistId)
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = { Text(stringResource(R.string.menu_details), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        FilledTonalIconButton(
                            onClick = onBackClick,
                            shapes = IconButtonDefaults.shapes(),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.btn_close))
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(modifier = Modifier.padding(innerPadding)) {
                TabRow(selectedTabIndex = pagerState.currentPage, containerColor = MaterialTheme.colorScheme.background) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = pagerState.currentPage == index,
                            onClick = hapticAction(HapticKind.UI) { scope.launch { pagerState.animateScrollToPage(index) } },
                            text = { Text(text = title) }
                        )
                    }
                }

                HorizontalPager(state = pagerState) { page ->
                    when (page) {
                        0 -> if (viewModel.isLoading && viewModel.likers.isEmpty()) {
                            GroupedUserListShimmer(horizontalPadding = 16.dp)
                        } else {
                            UserList(
                                users = viewModel.likers,
                                onNavigate = onNavigate,
                                onLoadMore = { viewModel.loadMoreLikers() }, // wiring here
                                isLoadingMore = viewModel.isLikersLoadingMore // and here
                            )
                        }
                        1 -> if (viewModel.isLoading && viewModel.reposters.isEmpty()) {
                            GroupedUserListShimmer(horizontalPadding = 16.dp)
                        } else {
                            UserList(
                                users = viewModel.reposters,
                                onNavigate = onNavigate,
                                onLoadMore = { viewModel.loadMoreReposters() }, // wiring here
                                isLoadingMore = viewModel.isRepostersLoadingMore // and here
                            )
                        }
                    }
                }
            }
        }
    }

