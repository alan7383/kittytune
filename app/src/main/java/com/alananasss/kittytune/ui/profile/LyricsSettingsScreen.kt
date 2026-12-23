    package com.alananasss.kittytune.ui.profile

    import androidx.compose.foundation.clickable
    import androidx.compose.foundation.layout.*
    import androidx.compose.foundation.lazy.LazyColumn
    import androidx.compose.foundation.lazy.items
    import androidx.compose.foundation.shape.RoundedCornerShape
    import androidx.compose.material.icons.Icons
    import androidx.compose.material.icons.rounded.Add
    import androidx.compose.material.icons.rounded.Article
    import androidx.compose.material.icons.rounded.Description
    import androidx.compose.material.icons.rounded.FormatAlignLeft
    import androidx.compose.material.icons.rounded.FormatSize
    import androidx.compose.material.icons.rounded.Remove
    import androidx.compose.material.icons.rounded.SdStorage
    import androidx.compose.material3.*
    import com.alananasss.kittytune.audio.haptics.performAppHaptic
    import com.alananasss.kittytune.ui.common.HapticKind
    import com.alananasss.kittytune.ui.common.hapticAction
    import com.alananasss.kittytune.ui.common.Slider
    import androidx.compose.runtime.*
    import androidx.compose.ui.Alignment
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.graphics.Shape
    import androidx.compose.ui.platform.LocalContext
    import androidx.compose.ui.res.stringResource
    import androidx.compose.ui.text.font.FontWeight
    import androidx.compose.ui.unit.dp
    import androidx.compose.ui.window.Dialog
    import com.alananasss.kittytune.R
    import com.alananasss.kittytune.data.local.InstrumentalIndicatorStyle
    import com.alananasss.kittytune.data.local.LyricsAlignment
    import com.alananasss.kittytune.data.local.LyricsFont
    import com.alananasss.kittytune.data.local.LyricsSurfaceMode
    import com.alananasss.kittytune.data.local.LyricsUnderCoverPlacement
    import com.alananasss.kittytune.data.local.PlayerPreferences
    import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
    import com.alananasss.kittytune.ui.common.SettingsGroup
    import com.alananasss.kittytune.ui.common.AutoScrollToHighlightedItem
    import com.alananasss.kittytune.ui.common.SettingsItem
    import com.alananasss.kittytune.ui.common.SettingsScaffold
    import com.alananasss.kittytune.ui.common.SettingsGroupTitle
    import com.alananasss.kittytune.ui.common.getSettingsShape
    import com.alananasss.kittytune.ui.player.PlayerViewModel
    import androidx.compose.material3.OutlinedTextField
    import com.alananasss.kittytune.data.lyrics.providers.PreferredLyricsProvider
    import com.alananasss.kittytune.data.lyrics.providers.DefaultLyricsProviderOrder
    import com.alananasss.kittytune.data.lyrics.clients.PaxsenixClient
    import com.alananasss.kittytune.ui.common.SettingsSwitch
    import android.view.HapticFeedbackConstants
    import androidx.compose.animation.core.animateDpAsState
    import androidx.compose.foundation.lazy.itemsIndexed
    import androidx.compose.foundation.lazy.rememberLazyListState
    import androidx.compose.material.icons.rounded.DragIndicator
    import androidx.compose.ui.draw.alpha
    import androidx.compose.ui.platform.LocalView
    import sh.calvin.reorderable.ReorderableItem
    import sh.calvin.reorderable.rememberReorderableLazyListState
    import kotlin.math.roundToInt

    @Composable
    fun LyricsSettingsScreen(
        onBackClick: () -> Unit,
        playerViewModel: PlayerViewModel
    ) {
        val context = LocalContext.current
        val prefs = remember { PlayerPreferences(context) }
        val colorOsAvailable = remember { com.alananasss.kittytune.data.coloros.ColorOSIntegration.isAvailable(context) }

    var selectedMode by remember { mutableStateOf(LyricsSurfaceMode.FULLSCREEN) }
    val isFsMode = selectedMode == LyricsSurfaceMode.FULLSCREEN
    val isSbMode = selectedMode == LyricsSurfaceMode.SIDEBAR

    var preferLocal by remember { mutableStateOf(prefs.getLyricsPreferLocal()) }
    var showLyricsButton by remember { mutableStateOf(prefs.getShowLyricsButtonEnabled()) }
    var inlineLyrics by remember { mutableStateOf(prefs.getInlineLyricsEnabled()) }
    var landscapeMiniLyrics by remember { mutableStateOf(prefs.getLandscapeMiniLyrics()) }
    var showInstrumentalDialog by remember { mutableStateOf(false) }

    var showAlignmentDialog by remember { mutableStateOf(false) }
    var showFontSizeDialog by remember { mutableStateOf(false) }
    var showActiveScaleDialog by remember { mutableStateOf(false) }
    var showHorizontalMarginDialog by remember { mutableStateOf(false) }
    var showVerticalOffsetDialog by remember { mutableStateOf(false) }

    var provider by remember { mutableStateOf(playerViewModel.lyricsProvider) }
    var targetLang by remember { mutableStateOf(playerViewModel.lyricsTranslationLang) }

    var showProviderDialog by remember { mutableStateOf(false) }
    var showLangDialog by remember { mutableStateOf(false) }

    var lyricsUnderCover by remember { mutableStateOf(prefs.getLyricsUnderCoverEnabled()) }
    var lyricsMultiState by remember { mutableStateOf(prefs.getLyricsMultiStateToggle()) }
    var lyricsUnderCoverPlacement by remember { mutableStateOf(prefs.getLyricsUnderCoverPlacement()) }
    var lyricsUnderCoverAlways by remember { mutableStateOf(prefs.getLyricsUnderCoverAlwaysVisible()) }
    var showPlacementDialog by remember { mutableStateOf(false) }
    var showPaxsenixKeyDialog by remember { mutableStateOf(false) }
    var paxsenixKeyInput by remember { mutableStateOf(prefs.getPaxsenixApiKey()) }
    var showProviderOrderDialog by remember { mutableStateOf(false) }
    var providerOrder by remember { mutableStateOf(prefs.getLyricsProviderOrder()) }

    var showLyricsFontDialog by remember { mutableStateOf(false) }
    var showBounceFactorDialog by remember { mutableStateOf(false) }
    var showGlowFactorDialog by remember { mutableStateOf(false) }
    var showFillTransitionDialog by remember { mutableStateOf(false) }
    var showLineSpacingDialog by remember { mutableStateOf(false) }

        if (showProviderDialog) {
            AlertDialog(
                onDismissRequest = { showProviderDialog = false },
                title = { Text(stringResource(R.string.pref_lyrics_provider_title)) },
                text = {
                    Column {
                        Row(Modifier.fillMaxWidth().clickable {
                            provider = com.alananasss.kittytune.ui.player.LyricsProvider.MAX_QUALITY
                            playerViewModel.updateLyricsProvider(provider)
                            showProviderDialog = false
                        }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = (provider == com.alananasss.kittytune.ui.player.LyricsProvider.MAX_QUALITY), onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.pref_lyrics_provider_max_quality))
                        }
                        Row(Modifier.fillMaxWidth().clickable {
                            provider = com.alananasss.kittytune.ui.player.LyricsProvider.OPEN_SOURCE
                            playerViewModel.updateLyricsProvider(provider)
                            showProviderDialog = false
                        }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = (provider == com.alananasss.kittytune.ui.player.LyricsProvider.OPEN_SOURCE), onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.pref_lyrics_provider_open_source))
                        }
                    }
                },
                confirmButton = { TextButton(onClick = hapticAction(HapticKind.UI) { showProviderDialog = false }) { Text(stringResource(R.string.btn_cancel)) } }
            )
        }

        if (showLangDialog) {
            val systemLangCode = java.util.Locale.getDefault().language
            val systemLabel = stringResource(R.string.theme_system)
            val allLanguages = remember {
                val locales = java.util.Locale.getISOLanguages()
                    .map { code ->
                        val loc = java.util.Locale.forLanguageTag(code)
                        code to loc.getDisplayLanguage(loc).replaceFirstChar { if (it.isLowerCase()) it.titlecase(loc) else it.toString() }
                    }
                    .filter { it.second.isNotBlank() && it.first.length == 2 }
                    .distinctBy { it.first }
                    .sortedBy { it.second }

                val list = mutableListOf<Pair<String, String>>()
                val systemLoc = locales.find { it.first == systemLangCode }
                if (systemLoc != null) {
                    list.add(systemLoc.first to "${systemLoc.second} ($systemLabel)")
                }
                list.addAll(locales.filter { it.first != systemLangCode })
                list
            }

            AlertDialog(
                onDismissRequest = { showLangDialog = false },
                title = { Text(stringResource(R.string.pref_lyrics_translation_lang)) },
                text = {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                        items(allLanguages) { (code, name) ->
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    targetLang = code
                                    showLangDialog = false
                                    playerViewModel.updateLyricsTranslationLang(code)
                                }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = (targetLang == code), onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Text(name)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = hapticAction(HapticKind.UI) { showLangDialog = false }) { Text(stringResource(R.string.btn_cancel)) } }
            )
        }

        if (showPlacementDialog) {
            AlertDialog(
                onDismissRequest = { showPlacementDialog = false },
                title = { Text(stringResource(R.string.pref_lyrics_under_cover_placement)) },
                text = {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                lyricsUnderCoverPlacement = LyricsUnderCoverPlacement.REPLACE_TITLE_ARTIST
                                prefs.setLyricsUnderCoverPlacement(lyricsUnderCoverPlacement)
                                showPlacementDialog = false
                            }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = (lyricsUnderCoverPlacement == LyricsUnderCoverPlacement.REPLACE_TITLE_ARTIST), onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.pref_lyrics_under_cover_replace))
                        }
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                lyricsUnderCoverPlacement = LyricsUnderCoverPlacement.ABOVE_TITLE_ARTIST
                                prefs.setLyricsUnderCoverPlacement(lyricsUnderCoverPlacement)
                                showPlacementDialog = false
                            }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = (lyricsUnderCoverPlacement == LyricsUnderCoverPlacement.ABOVE_TITLE_ARTIST), onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.pref_lyrics_under_cover_above))
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = hapticAction(HapticKind.UI) { showPlacementDialog = false }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            )
        }

        if (showPaxsenixKeyDialog) {
            var tempKey by remember { mutableStateOf(paxsenixKeyInput) }
            AlertDialog(
                onDismissRequest = { showPaxsenixKeyDialog = false },
                title = { Text(stringResource(R.string.pref_lyrics_paxsenix_key)) },
                text = {
                    Column {
                        Text(stringResource(R.string.pref_lyrics_paxsenix_key_sub), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = tempKey,
                            onValueChange = { tempKey = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text("Bearer token...") }
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        paxsenixKeyInput = tempKey
                        prefs.setPaxsenixApiKey(tempKey)
                        PaxsenixClient.setApiKey(tempKey)
                        showPaxsenixKeyDialog = false
                    }) {
                        Text(stringResource(R.string.btn_save))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showPaxsenixKeyDialog = false }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            )
        }

        if (showProviderOrderDialog) {
            val view = LocalView.current
            val dialogListState = rememberLazyListState()
            val currentOrder = remember(showProviderOrderDialog) {
                mutableStateListOf<PreferredLyricsProvider>().apply { addAll(prefs.getLyricsProviderOrder()) }
            }
            var currentEnabled by remember(showProviderOrderDialog) {
                mutableStateOf(
                    PreferredLyricsProvider.entries.associateWith { prefs.getLyricsProviderEnabled(it) }
                )
            }
            val reorderState = rememberReorderableLazyListState(
                lazyListState = dialogListState,
                onMove = { from, to ->
                    val item = currentOrder.removeAt(from.index)
                    currentOrder.add(to.index, item)
                    view.performAppHaptic(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
                }
            )
            AlertDialog(
                onDismissRequest = { showProviderOrderDialog = false },
                title = { Text(stringResource(R.string.pref_lyrics_order)) },
                text = {
                    LazyColumn(
                        state = dialogListState,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(currentOrder, key = { _, provider -> provider.name }) { index, provider ->
                            ReorderableItem(state = reorderState, key = provider.name) { isDragging ->
                                val elevation by animateDpAsState(
                                    if (isDragging) 6.dp else 0.dp,
                                    label = "providerDrag"
                                )
                                val isEnabled = currentEnabled[provider] ?: true
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shadowElevation = elevation,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .padding(horizontal = 4.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .draggableHandle(
                                                    onDragStarted = {
                                                        view.performAppHaptic(HapticFeedbackConstants.LONG_PRESS)
                                                    },
                                                    onDragStopped = {
                                                        view.performAppHaptic(HapticFeedbackConstants.GESTURE_END)
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DragIndicator,
                                                contentDescription = stringResource(R.string.reorder_handle),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .alpha(if (isEnabled) 1f else 0.45f),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "${index + 1}",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.width(28.dp)
                                            )
                                            Text(
                                                provider.displayName,
                                                style = MaterialTheme.typography.bodyLarge,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        SettingsSwitch(
                                            checked = isEnabled,
                                            onCheckedChange = { checked ->
                                                currentEnabled = currentEnabled + (provider to checked)
                                            }
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = hapticAction(HapticKind.UI) {
                        providerOrder = currentOrder.toList()
                        prefs.setLyricsProviderOrder(currentOrder.toList())
                        currentEnabled.forEach { (p, enabled) ->
                            prefs.setLyricsProviderEnabled(p, enabled)
                        }
                        showProviderOrderDialog = false
                    }) {
                        Text(stringResource(R.string.btn_save))
                    }
                },
                dismissButton = {
                    TextButton(onClick = hapticAction(HapticKind.UI) { showProviderOrderDialog = false }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            )
        }

        if (showLyricsFontDialog) {
            val currentFont = playerViewModel.lyricsFontFor(isFsMode, isSbMode)
            AlertDialog(
                onDismissRequest = { showLyricsFontDialog = false },
                title = { Text(stringResource(R.string.pref_lyrics_font_title)) },
                text = {
                    Column {
                        LyricsFont.entries.forEach { font ->
                            val label = when (font) {
                                LyricsFont.APPLE -> stringResource(R.string.pref_lyrics_font_apple)
                                LyricsFont.APP_DEFAULT -> stringResource(R.string.pref_lyrics_font_app_default)
                            }
                            Row(
                                Modifier.fillMaxWidth().clickable {
                                    when (selectedMode) {
                                        LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenFont(font)
                                        LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarFont(font)
                                        LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsFont(font)
                                    }
                                    showLyricsFontDialog = false
                                }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = (currentFont == font), onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Text(label)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = hapticAction(HapticKind.UI) { showLyricsFontDialog = false }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                }
            )
        }

        if (showBounceFactorDialog) {
            val current = playerViewModel.bounceFactorFor(isFsMode, isSbMode)
            val setVal: (Float) -> Unit = { v ->
                when (selectedMode) {
                    LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenBounceFactor(v)
                    LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarBounceFactor(v)
                    LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsBounceFactor(v)
                }
            }
            Dialog(onDismissRequest = { showBounceFactorDialog = false }) {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(stringResource(R.string.pref_lyrics_bounce_factor_title), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${(current * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(60.dp))
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current - 0.1f).coerceAtLeast(0f)) }) { Icon(Icons.Rounded.Remove, null) }
                            Slider(
                                value = current,
                                onValueChange = setVal,
                                valueRange = 0f..2f,
                                steps = 19,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current + 0.1f).coerceAtMost(2f)) }) { Icon(Icons.Rounded.Add, null) }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = hapticAction(HapticKind.UI) { setVal(1f) }) { Text(stringResource(R.string.pref_lyrics_reset)) }
                            TextButton(onClick = hapticAction(HapticKind.UI) { showBounceFactorDialog = false }) { Text(stringResource(R.string.btn_close)) }
                        }
                    }
                }
            }
        }

        if (showGlowFactorDialog) {
            val current = playerViewModel.glowFactorFor(isFsMode, isSbMode)
            val setVal: (Float) -> Unit = { v ->
                when (selectedMode) {
                    LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenGlowFactor(v)
                    LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarGlowFactor(v)
                    LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsGlowFactor(v)
                }
            }
            Dialog(onDismissRequest = { showGlowFactorDialog = false }) {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(stringResource(R.string.pref_lyrics_glow_factor_title), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${(current * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(60.dp))
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current - 0.1f).coerceAtLeast(0f)) }) { Icon(Icons.Rounded.Remove, null) }
                            Slider(
                                value = current,
                                onValueChange = setVal,
                                valueRange = 0f..2f,
                                steps = 19,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current + 0.1f).coerceAtMost(2f)) }) { Icon(Icons.Rounded.Add, null) }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = hapticAction(HapticKind.UI) { setVal(1f) }) { Text(stringResource(R.string.pref_lyrics_reset)) }
                            TextButton(onClick = hapticAction(HapticKind.UI) { showGlowFactorDialog = false }) { Text(stringResource(R.string.btn_close)) }
                        }
                    }
                }
            }
        }

        if (showFillTransitionDialog) {
            val current = playerViewModel.fillTransitionWidthFor(isFsMode, isSbMode)
            val setVal: (Float) -> Unit = { v ->
                when (selectedMode) {
                    LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenFillTransitionWidth(v)
                    LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarFillTransitionWidth(v)
                    LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsFillTransitionWidth(v)
                }
            }
            Dialog(onDismissRequest = { showFillTransitionDialog = false }) {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(stringResource(R.string.pref_lyrics_fill_transition_title), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${current.toInt()} dp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(60.dp))
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current - 2f).coerceAtLeast(2f)) }) { Icon(Icons.Rounded.Remove, null) }
                            Slider(
                                value = current,
                                onValueChange = setVal,
                                valueRange = 2f..24f,
                                steps = 10,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current + 2f).coerceAtMost(24f)) }) { Icon(Icons.Rounded.Add, null) }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = hapticAction(HapticKind.UI) { setVal(8f) }) { Text(stringResource(R.string.pref_lyrics_reset)) }
                            TextButton(onClick = hapticAction(HapticKind.UI) { showFillTransitionDialog = false }) { Text(stringResource(R.string.btn_close)) }
                        }
                    }
                }
            }
        }

        if (showLineSpacingDialog) {
            val current = playerViewModel.lineSpacingFor(isFsMode, isSbMode)
            val maxSpacing = if (isFsMode) 64f else 48f
            val setVal: (Float) -> Unit = { v ->
                when (selectedMode) {
                    LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenLineSpacing(v)
                    LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarLineSpacing(v)
                    LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsLineSpacing(v)
                }
            }
            Dialog(onDismissRequest = { showLineSpacingDialog = false }) {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(stringResource(R.string.pref_lyrics_line_spacing_title), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${current.toInt()} dp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(60.dp))
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current - 2f).coerceAtLeast(0f)) }) { Icon(Icons.Rounded.Remove, null) }
                            Slider(
                                value = current.coerceIn(0f, maxSpacing),
                                onValueChange = setVal,
                                valueRange = 0f..maxSpacing,
                                steps = (maxSpacing / 2f).toInt() - 1,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current + 2f).coerceAtMost(maxSpacing)) }) { Icon(Icons.Rounded.Add, null) }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = hapticAction(HapticKind.UI) { setVal(0f) }) { Text(stringResource(R.string.pref_lyrics_reset)) }
                            TextButton(onClick = hapticAction(HapticKind.UI) { showLineSpacingDialog = false }) { Text(stringResource(R.string.btn_close)) }
                        }
                    }
                }
            }
        }

        if (showFontSizeDialog) {
            val current = playerViewModel.fontSizeFor(isFsMode, isSbMode)
            val defaultVal = when (selectedMode) {
                LyricsSurfaceMode.FULLSCREEN -> 42f
                LyricsSurfaceMode.SIDEBAR -> 22f
                LyricsSurfaceMode.CENTRAL -> 26f
            }
            val setVal: (Float) -> Unit = { v ->
                when (selectedMode) {
                    LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenFontSize(v)
                    LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarFontSize(v)
                    LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsFontSize(v)
                }
            }
            Dialog(onDismissRequest = { showFontSizeDialog = false }) {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(stringResource(R.string.pref_lyrics_size), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${current.roundToInt()} sp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(60.dp))
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current - 2f).coerceAtLeast(12f)) }) { Icon(Icons.Rounded.Remove, null) }
                            Slider(
                                value = current.coerceIn(12f, 100f),
                                onValueChange = setVal,
                                valueRange = 12f..100f,
                                steps = 43,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current + 2f).coerceAtMost(100f)) }) { Icon(Icons.Rounded.Add, null) }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = hapticAction(HapticKind.UI) { setVal(defaultVal) }) { Text(stringResource(R.string.pref_lyrics_reset)) }
                            TextButton(onClick = hapticAction(HapticKind.UI) { showFontSizeDialog = false }) { Text(stringResource(R.string.btn_close)) }
                        }
                    }
                }
            }
        }

        if (showActiveScaleDialog) {
            val current = playerViewModel.activeScaleFor(isFsMode, isSbMode)
            val setVal: (Float) -> Unit = { v ->
                when (selectedMode) {
                    LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenActiveScale(v)
                    LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarActiveScale(v)
                    LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsActiveScale(v)
                }
            }
            Dialog(onDismissRequest = { showActiveScaleDialog = false }) {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(stringResource(R.string.pref_lyrics_active_scale_title), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${(current * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(60.dp))
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current - 0.05f).coerceAtLeast(1.00f)) }) { Icon(Icons.Rounded.Remove, null) }
                            Slider(
                                value = current.coerceIn(1f, 1.3f),
                                onValueChange = setVal,
                                valueRange = 1.00f..1.30f,
                                steps = 5,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current + 0.05f).coerceAtMost(1.30f)) }) { Icon(Icons.Rounded.Add, null) }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = hapticAction(HapticKind.UI) { setVal(1.00f) }) { Text(stringResource(R.string.pref_lyrics_reset)) }
                            TextButton(onClick = hapticAction(HapticKind.UI) { showActiveScaleDialog = false }) { Text(stringResource(R.string.btn_close)) }
                        }
                    }
                }
            }
        }

        if (showHorizontalMarginDialog) {
            val current = playerViewModel.horizontalMarginFor(isFsMode, isSbMode)
            val maxMargin = if (isFsMode) 160f else 64f
            val setVal: (Float) -> Unit = { v ->
                when (selectedMode) {
                    LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenHorizontalMargin(v)
                    LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarHorizontalMargin(v)
                    LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsHorizontalMargin(v)
                }
            }
            Dialog(onDismissRequest = { showHorizontalMarginDialog = false }) {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(stringResource(R.string.pref_lyrics_horizontal_margin_title), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${current.toInt()} dp", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(60.dp))
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current - 8f).coerceAtLeast(0f)) }) { Icon(Icons.Rounded.Remove, null) }
                            Slider(
                                value = current.coerceIn(0f, maxMargin),
                                onValueChange = setVal,
                                valueRange = 0f..maxMargin,
                                steps = (maxMargin / 8f).toInt() - 1,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current + 8f).coerceAtMost(maxMargin)) }) { Icon(Icons.Rounded.Add, null) }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = hapticAction(HapticKind.UI) { setVal(0f) }) { Text(stringResource(R.string.pref_lyrics_reset)) }
                            TextButton(onClick = hapticAction(HapticKind.UI) { showHorizontalMarginDialog = false }) { Text(stringResource(R.string.btn_close)) }
                        }
                    }
                }
            }
        }

        if (showVerticalOffsetDialog) {
            val current = playerViewModel.verticalOffsetFor(isFsMode, isSbMode)
            val defaultVal = if (isSbMode) 0.36f else 0.38f
            val setVal: (Float) -> Unit = { v ->
                when (selectedMode) {
                    LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenVerticalOffset(v)
                    LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarVerticalOffset(v)
                    LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsVerticalOffset(v)
                }
            }
            Dialog(onDismissRequest = { showVerticalOffsetDialog = false }) {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(stringResource(R.string.pref_lyrics_vertical_offset_title), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.height(24.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${(current * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.width(60.dp))
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current - 0.02f).coerceAtLeast(0.20f)) }) { Icon(Icons.Rounded.Remove, null) }
                            Slider(
                                value = current.coerceIn(0.20f, 0.60f),
                                onValueChange = setVal,
                                valueRange = 0.20f..0.60f,
                                steps = 19,
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                            )
                            IconButton(onClick = hapticAction(HapticKind.UI) { setVal((current + 0.02f).coerceAtMost(0.60f)) }) { Icon(Icons.Rounded.Add, null) }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = hapticAction(HapticKind.UI) { setVal(defaultVal) }) { Text(stringResource(R.string.pref_lyrics_reset)) }
                            TextButton(onClick = hapticAction(HapticKind.UI) { showVerticalOffsetDialog = false }) { Text(stringResource(R.string.btn_close)) }
                        }
                    }
                }
            }
        }

        if (showInstrumentalDialog) {
            val currentStyle = playerViewModel.instrumentalIndicatorStyleFor(isFsMode, isSbMode)
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showInstrumentalDialog = false },
                title = {
                    Text(stringResource(R.string.pref_instrumental_indicator), fontWeight = FontWeight.Bold)
                },
                text = {
                    Column {
                        listOf(
                            InstrumentalIndicatorStyle.NOTE_WAVE to R.string.pref_instrumental_note_wave,
                            InstrumentalIndicatorStyle.CIRCLE to R.string.pref_instrumental_circle,
                            InstrumentalIndicatorStyle.DOTS to R.string.pref_instrumental_dots,
                            InstrumentalIndicatorStyle.OFF to R.string.pref_instrumental_off,
                        ).forEach { (option, labelRes) ->
                            val onPick = {
                                when (selectedMode) {
                                    LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenInstrumentalIndicatorStyle(option)
                                    LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarInstrumentalIndicatorStyle(option)
                                    LyricsSurfaceMode.CENTRAL -> playerViewModel.updateInstrumentalIndicatorStyle(option)
                                }
                                showInstrumentalDialog = false
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick() }
                                    .padding(vertical = 8.dp)
                            ) {
                                RadioButton(selected = currentStyle == option, onClick = { onPick() })
                                Text(stringResource(labelRes), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 4.dp))
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showInstrumentalDialog = false }) {
                        Text(stringResource(R.string.btn_cancel))
                    }
                },
            )
        }

        if (showAlignmentDialog) {
            val currentAlign = playerViewModel.alignmentFor(isFsMode, isSbMode)
            val setAlign: (LyricsAlignment) -> Unit = { align ->
                when (selectedMode) {
                    LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenAlignment(align)
                    LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarAlignment(align)
                    LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsAlignment(align)
                }
                showAlignmentDialog = false
            }
            AlertDialog(
                onDismissRequest = { showAlignmentDialog = false },
                title = { Text(stringResource(R.string.pref_lyrics_align)) },
                text = {
                    Column {
                        AlignRadioButton(stringResource(R.string.align_left), LyricsAlignment.LEFT, currentAlign, setAlign)
                        AlignRadioButton(stringResource(R.string.align_center), LyricsAlignment.CENTER, currentAlign, setAlign)
                        AlignRadioButton(stringResource(R.string.align_right), LyricsAlignment.RIGHT, currentAlign, setAlign)
                    }
                },
                confirmButton = { TextButton(onClick = hapticAction(HapticKind.UI) { showAlignmentDialog = false }) { Text(stringResource(R.string.btn_cancel)) } }
            )
        }

        val settingsListState = rememberLazyListState()
        AutoScrollToHighlightedItem(
            listState = settingsListState,
            keyToIndex = remember { lyricsSearchControls.associate { it.key to it.sectionIndex } },
        )

        SettingsScaffold(
            title = stringResource(R.string.pref_lyrics_title),
            onBackClick = onBackClick
        ) { innerPadding ->
            LazyColumn(
                state = settingsListState,
                modifier = Modifier
                    .padding(innerPadding)
                    .fillMaxSize(),
                contentPadding = PaddingValues(bottom = 180.dp)
            ) {
                item {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        ExpressiveConnectedButtonGroup(
                            options = LyricsSurfaceMode.entries,
                            selectedOption = selectedMode,
                            onOptionSelected = { selectedMode = it },
                            labelProvider = { mode ->
                                Text(
                                    text = stringResource(
                                        when (mode) {
                                            LyricsSurfaceMode.FULLSCREEN -> R.string.lyrics_mode_fullscreen
                                            LyricsSurfaceMode.CENTRAL -> R.string.lyrics_mode_central
                                            LyricsSurfaceMode.SIDEBAR -> R.string.lyrics_mode_sidebar
                                        }
                                    ),
                                    maxLines = 1,
                                )
                            },
                        )
                    }
                }

                // PER-MODE TYPOGRAPHY & LOOK
                item {
                    val modeFont = playerViewModel.lyricsFontFor(isFsMode, isSbMode)
                    val modeBlur = playerViewModel.lineBlurFor(isFsMode, isSbMode)
                    val modeAlignment = playerViewModel.alignmentFor(isFsMode, isSbMode)
                    val modeFontSize = playerViewModel.fontSizeFor(isFsMode, isSbMode)
                    val modeLineSpacing = playerViewModel.lineSpacingFor(isFsMode, isSbMode)
                    val modeActiveScale = playerViewModel.activeScaleFor(isFsMode, isSbMode)
                    val modeHorizMargin = playerViewModel.horizontalMarginFor(isFsMode, isSbMode)
                    val modeVertOffset = playerViewModel.verticalOffsetFor(isFsMode, isSbMode)

                    SettingsGroup(
                        title = stringResource(R.string.settings_cat_appearance),
                        items = listOf(
                            { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_font_title),
                                    highlightKey = "pref_lyrics_font_title",
                                    subtitle = when (modeFont) {
                                        LyricsFont.APPLE -> stringResource(R.string.pref_lyrics_font_apple)
                                        LyricsFont.APP_DEFAULT -> stringResource(R.string.pref_lyrics_font_app_default)
                                    },
                                    onClick = hapticAction(HapticKind.UI) { showLyricsFontDialog = true }
                                )
                            },
                            { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_line_blur_title),
                                    highlightKey = "pref_lyrics_line_blur_title",
                                    subtitle = stringResource(R.string.pref_lyrics_line_blur_desc),
                                    hasSwitch = true,
                                    switchState = modeBlur,
                                    onSwitchChange = { enabled ->
                                        when (selectedMode) {
                                            LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenLineBlurEnabled(enabled)
                                            LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarLineBlurEnabled(enabled)
                                            LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsLineBlurEnabled(enabled)
                                        }
                                    }
                                )
                            },
                            { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_align),
                                    highlightKey = "pref_lyrics_align",
                                    subtitle = when (modeAlignment) {
                                        LyricsAlignment.LEFT -> stringResource(R.string.align_left)
                                        LyricsAlignment.CENTER -> stringResource(R.string.align_center_simple)
                                        LyricsAlignment.RIGHT -> stringResource(R.string.align_right)
                                    },
                                    onClick = hapticAction(HapticKind.UI) { showAlignmentDialog = true }
                                )
                            },
                            { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_size),
                                    highlightKey = "pref_lyrics_size",
                                    subtitle = "${modeFontSize.roundToInt()} sp",
                                    onClick = hapticAction(HapticKind.UI) { showFontSizeDialog = true }
                                )
                            },
                            { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_line_spacing_title),
                                    highlightKey = "pref_lyrics_line_spacing_title",
                                    subtitle = "${modeLineSpacing.toInt()} dp",
                                    onClick = hapticAction(HapticKind.UI) { showLineSpacingDialog = true }
                                )
                            },
                            { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_active_scale_title),
                                    highlightKey = "pref_lyrics_active_scale_title",
                                    subtitle = "${(modeActiveScale * 100).toInt()}%",
                                    onClick = hapticAction(HapticKind.UI) { showActiveScaleDialog = true }
                                )
                            },
                            { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_horizontal_margin_title),
                                    highlightKey = "pref_lyrics_horizontal_margin_title",
                                    subtitle = "${modeHorizMargin.toInt()} dp",
                                    onClick = hapticAction(HapticKind.UI) { showHorizontalMarginDialog = true }
                                )
                            },
                            { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_vertical_offset_title),
                                    highlightKey = "pref_lyrics_vertical_offset_title",
                                    subtitle = "${(modeVertOffset * 100).toInt()}%",
                                    onClick = hapticAction(HapticKind.UI) { showVerticalOffsetDialog = true }
                                )
                            },
                            { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_reset_typography),
                                    onClick = hapticAction(HapticKind.UI) {
                                        playerViewModel.resetLyricsTypography(isFullScreen = isFsMode, isSidebar = isSbMode)
                                    }
                                )
                            },
                        )
                    )
                }

                // PER-MODE CONTENT & ANIMATIONS
                item {
                    val modeWordSync = playerViewModel.wordSyncEnabledFor(isFsMode, isSbMode)
                    val modeAppleEffect = playerViewModel.appleMusicEffectEnabledFor(isFsMode, isSbMode)
                    val modeDuet = playerViewModel.duetViewEnabledFor(isFsMode, isSbMode)
                    val modeSplitBacking = playerViewModel.splitBackingVocalsFor(isFsMode, isSbMode)
                    val modeRevealWords = playerViewModel.revealWordsFor(isFsMode, isSbMode)
                    val modeSweep = playerViewModel.sweepEnabledFor(isFsMode, isSbMode)
                    val modeInstrumental = playerViewModel.instrumentalIndicatorStyleFor(isFsMode, isSbMode)
                    val modeRomanization = playerViewModel.romanizationEnabledFor(isFsMode, isSbMode)
                    val modeTranslation = playerViewModel.translationEnabledFor(isFsMode, isSbMode)
                    val modeLrcBounce = playerViewModel.lrcBounceEnabledFor(isFsMode, isSbMode)
                    val modeBounceFactor = playerViewModel.bounceFactorFor(isFsMode, isSbMode)
                    val modeGlowFactor = playerViewModel.glowFactorFor(isFsMode, isSbMode)
                    val modeFillTransition = playerViewModel.fillTransitionWidthFor(isFsMode, isSbMode)

                    SettingsGroup(
                        title = stringResource(R.string.pref_lyrics_effects_category),
                        items = buildList {
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_word_sync),
                                    highlightKey = "pref_lyrics_word_sync",
                                    subtitle = stringResource(R.string.pref_lyrics_word_sync_sub),
                                    hasSwitch = true,
                                    switchState = modeWordSync,
                                    onSwitchChange = { enabled ->
                                        when (selectedMode) {
                                            LyricsSurfaceMode.FULLSCREEN -> playerViewModel.toggleFullScreenWordSync(enabled)
                                            LyricsSurfaceMode.SIDEBAR -> playerViewModel.toggleSidebarWordSync(enabled)
                                            LyricsSurfaceMode.CENTRAL -> playerViewModel.toggleWordSync(enabled)
                                        }
                                    }
                                )
                            }
                            if (modeWordSync) add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_apple_effect),
                                    subtitle = stringResource(R.string.pref_lyrics_apple_effect_sub),
                                    hasSwitch = true,
                                    switchState = modeAppleEffect,
                                    onSwitchChange = { enabled ->
                                        when (selectedMode) {
                                            LyricsSurfaceMode.FULLSCREEN -> playerViewModel.toggleFullScreenAppleMusicEffect(enabled)
                                            LyricsSurfaceMode.SIDEBAR -> playerViewModel.toggleSidebarAppleMusicEffect(enabled)
                                            LyricsSurfaceMode.CENTRAL -> playerViewModel.toggleAppleMusicEffect(enabled)
                                        }
                                    }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_duet_title),
                                    highlightKey = "pref_lyrics_duet_title",
                                    subtitle = stringResource(R.string.pref_lyrics_duet_desc),
                                    hasSwitch = true,
                                    switchState = modeDuet,
                                    onSwitchChange = { enabled ->
                                        when (selectedMode) {
                                            LyricsSurfaceMode.FULLSCREEN -> playerViewModel.toggleFullScreenDuetView(enabled)
                                            LyricsSurfaceMode.SIDEBAR -> playerViewModel.toggleSidebarDuetView(enabled)
                                            LyricsSurfaceMode.CENTRAL -> playerViewModel.toggleDuetView(enabled)
                                        }
                                    }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_backing_title),
                                    highlightKey = "pref_lyrics_backing_title",
                                    subtitle = stringResource(R.string.pref_lyrics_backing_sub),
                                    hasSwitch = true,
                                    switchState = modeSplitBacking,
                                    onSwitchChange = { enabled ->
                                        when (selectedMode) {
                                            LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenSplitBackingVocals(enabled)
                                            LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarSplitBackingVocals(enabled)
                                            LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsSplitBackingVocals(enabled)
                                        }
                                    }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_reveal_words_title),
                                    highlightKey = "pref_lyrics_reveal_words_title",
                                    subtitle = stringResource(R.string.pref_lyrics_reveal_words_sub),
                                    hasSwitch = true,
                                    switchState = modeRevealWords,
                                    onSwitchChange = { enabled ->
                                        when (selectedMode) {
                                            LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenRevealWords(enabled)
                                            LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarRevealWords(enabled)
                                            LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsRevealWords(enabled)
                                        }
                                    }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_line_animation),
                                    subtitle = stringResource(R.string.pref_lyrics_line_animation_sub),
                                    highlightKey = "pref_lyrics_line_animation",
                                    hasSwitch = true,
                                    switchState = modeSweep,
                                    onSwitchChange = { enabled ->
                                        when (selectedMode) {
                                            LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenSweepEnabled(enabled)
                                            LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarSweepEnabled(enabled)
                                            LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsSweepEnabled(enabled)
                                        }
                                    }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_instrumental_indicator),
                                    subtitle = stringResource(R.string.pref_instrumental_indicator_sub),
                                    highlightKey = "pref_instrumental_indicator",
                                    trailingText = when (modeInstrumental) {
                                        InstrumentalIndicatorStyle.CIRCLE -> stringResource(R.string.pref_instrumental_circle)
                                        InstrumentalIndicatorStyle.NOTE_WAVE -> stringResource(R.string.pref_instrumental_note_wave)
                                        InstrumentalIndicatorStyle.OFF -> stringResource(R.string.pref_instrumental_off)
                                        else -> stringResource(R.string.pref_instrumental_dots)
                                    },
                                    onClick = hapticAction(HapticKind.UI) { showInstrumentalDialog = true }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_romanization),
                                    highlightKey = "pref_lyrics_romanization",
                                    subtitle = stringResource(R.string.pref_lyrics_romanization_sub),
                                    hasSwitch = true,
                                    switchState = modeRomanization,
                                    onSwitchChange = { enabled ->
                                        when (selectedMode) {
                                            LyricsSurfaceMode.FULLSCREEN -> playerViewModel.toggleFullScreenRomanization(enabled)
                                            LyricsSurfaceMode.SIDEBAR -> playerViewModel.toggleSidebarRomanization(enabled)
                                            LyricsSurfaceMode.CENTRAL -> playerViewModel.toggleRomanization(enabled)
                                        }
                                    }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_translation_title),
                                    highlightKey = "pref_lyrics_translation_title",
                                    subtitle = stringResource(R.string.pref_lyrics_translation_sub),
                                    hasSwitch = true,
                                    switchState = modeTranslation,
                                    onSwitchChange = { enabled ->
                                        when (selectedMode) {
                                            LyricsSurfaceMode.FULLSCREEN -> playerViewModel.toggleFullScreenLyricsTranslation(enabled)
                                            LyricsSurfaceMode.SIDEBAR -> playerViewModel.toggleSidebarLyricsTranslation(enabled)
                                            LyricsSurfaceMode.CENTRAL -> playerViewModel.toggleLyricsTranslation(enabled)
                                        }
                                    }
                                )
                            }
                            if (modeTranslation) add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_translation_lang),
                                    subtitle = targetLang.uppercase(),
                                    onClick = hapticAction(HapticKind.UI) { showLangDialog = true }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_lrc_bounce_title),
                                    subtitle = stringResource(R.string.pref_lyrics_lrc_bounce_desc),
                                    hasSwitch = true,
                                    switchState = modeLrcBounce,
                                    onSwitchChange = { enabled ->
                                        when (selectedMode) {
                                            LyricsSurfaceMode.FULLSCREEN -> playerViewModel.updateLyricsFullScreenLrcBounceEnabled(enabled)
                                            LyricsSurfaceMode.SIDEBAR -> playerViewModel.updateLyricsSidebarLrcBounceEnabled(enabled)
                                            LyricsSurfaceMode.CENTRAL -> playerViewModel.updateLyricsLrcBounceEnabled(enabled)
                                        }
                                    }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_bounce_factor_title),
                                    subtitle = "${(modeBounceFactor * 100).toInt()}%",
                                    onClick = hapticAction(HapticKind.UI) { showBounceFactorDialog = true }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_glow_factor_title),
                                    subtitle = "${(modeGlowFactor * 100).toInt()}%",
                                    onClick = hapticAction(HapticKind.UI) { showGlowFactorDialog = true }
                                )
                            }
                            add { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_fill_transition_title),
                                    subtitle = "${modeFillTransition.toInt()} dp",
                                    onClick = hapticAction(HapticKind.UI) { showFillTransitionDialog = true }
                                )
                            }
                        }
                    )
                }

                // COLOROS LOCK SCREEN, only where there is one
                if (colorOsAvailable) {
                    item { ColorOSLockscreenSettings() }
                }

                // SOURCE
                item {
                    SettingsGroup(
                        title = stringResource(R.string.settings_cat_source),
                        items = listOf(
                            { shape ->
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_lyrics_local),
                                    subtitle = stringResource(R.string.pref_lyrics_local_sub),
                                    hasSwitch = true,
                                    switchState = preferLocal,
                                    onSwitchChange = {
                                        preferLocal = it
                                        prefs.setLyricsPreferLocal(it)
                                    }
                                )
                            },
                            { shape ->
                                var androidAutoLyrics by remember { mutableStateOf(prefs.getAndroidAutoSyncedLyricsEnabled()) }
                                SettingsItem(
                                    shape = shape,
                                    title = stringResource(R.string.pref_android_auto_synced_lyrics),
                                    subtitle = stringResource(R.string.pref_android_auto_synced_lyrics_desc),
                                    hasSwitch = true,
                                    switchState = androidAutoLyrics,
                                    onSwitchChange = {
                                        androidAutoLyrics = it
                                        prefs.setAndroidAutoSyncedLyricsEnabled(it)
                                    }
                                )
                            }
                        )
                    )
                }

                item {
                    val itemsList = mutableListOf<@Composable (Shape) -> Unit>()
                    itemsList.add { shape ->
                        SettingsItem(
                            shape = shape,
                            title = stringResource(R.string.pref_lyrics_provider_title),
                            subtitle = if (provider == com.alananasss.kittytune.ui.player.LyricsProvider.MAX_QUALITY) stringResource(R.string.pref_lyrics_provider_max_quality) else stringResource(R.string.pref_lyrics_provider_open_source),
                            onClick = hapticAction(HapticKind.UI) { showProviderDialog = true }
                        )
                    }
                    itemsList.add { shape ->
                        SettingsItem(
                            shape = shape,
                            title = stringResource(R.string.pref_lyrics_order),
                            subtitle = stringResource(R.string.pref_lyrics_order_sub),
                            onClick = hapticAction(HapticKind.UI) { showProviderOrderDialog = true }
                        )
                    }
                    itemsList.add { shape ->
                        SettingsItem(
                            shape = shape,
                            title = stringResource(R.string.pref_lyrics_paxsenix_key),
                            subtitle = if (paxsenixKeyInput.isNotBlank()) "••••••••" else stringResource(R.string.pref_lyrics_paxsenix_key_sub),
                            onClick = hapticAction(HapticKind.UI) { showPaxsenixKeyDialog = true }
                        )
                    }

                    SettingsGroup(
                        title = stringResource(R.string.pref_lyrics_providers_category),
                        items = itemsList
                    )
                }

                // INLINE & COVER DISPLAY
                item {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        SettingsGroupTitle(stringResource(R.string.pref_lyrics_title))

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val showButtonIdx = 0
                            val inlineIndex = 1
                            val underCoverIndex = if (showLyricsButton) 2 else 1
                            val multiStateIndex = underCoverIndex + 1
                            val placementIndex = underCoverIndex + 2
                            val alwaysIndex = underCoverIndex + 3
                            val miniLandscapeIndex = underCoverIndex + (if (lyricsUnderCover) 4 else 1)
                            val hideSectionTagsIndex = miniLandscapeIndex + 1
                            val oneLineIndex = hideSectionTagsIndex + 1
                            val oneLineIdleNoteIndex = oneLineIndex + 1
                            val totalVisibleItems = if (playerViewModel.oneLineLyricsEnabled) oneLineIdleNoteIndex + 1 else oneLineIndex + 1

                            SettingsItem(
                                shape = getSettingsShape(totalVisibleItems, showButtonIdx),
                                title = stringResource(R.string.pref_lyrics_show_button),
                                subtitle = stringResource(R.string.pref_lyrics_show_button_sub),
                                hasSwitch = true,
                                switchState = showLyricsButton,
                                onSwitchChange = {
                                    showLyricsButton = it
                                    prefs.setShowLyricsButtonEnabled(it)
                                }
                            )

                            androidx.compose.animation.AnimatedVisibility(
                                visible = showLyricsButton,
                                enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                                exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()
                            ) {
                                SettingsItem(
                                    shape = getSettingsShape(totalVisibleItems, inlineIndex),
                                    title = stringResource(R.string.pref_lyrics_inline),
                                    subtitle = stringResource(R.string.pref_lyrics_inline_sub),
                                    hasSwitch = true,
                                    switchState = inlineLyrics,
                                    onSwitchChange = {
                                        inlineLyrics = it
                                        prefs.setInlineLyricsEnabled(it)
                                    }
                                )
                            }

                            SettingsItem(
                                shape = getSettingsShape(totalVisibleItems, underCoverIndex),
                                title = stringResource(R.string.pref_lyrics_under_cover),
                                subtitle = stringResource(R.string.pref_lyrics_under_cover_sub),
                                hasSwitch = true,
                                switchState = lyricsUnderCover,
                                onSwitchChange = {
                                    lyricsUnderCover = it
                                    prefs.setLyricsUnderCoverEnabled(it)
                                }
                            )

                            androidx.compose.animation.AnimatedVisibility(
                                visible = lyricsUnderCover,
                                enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                                exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    SettingsItem(
                                        shape = getSettingsShape(totalVisibleItems, multiStateIndex),
                                        title = stringResource(R.string.pref_lyrics_multi_state),
                                        subtitle = stringResource(R.string.pref_lyrics_multi_state_sub),
                                        hasSwitch = true,
                                        switchState = lyricsMultiState,
                                        onSwitchChange = {
                                            lyricsMultiState = it
                                            prefs.setLyricsMultiStateToggle(it)
                                        }
                                    )

                                    SettingsItem(
                                        shape = getSettingsShape(totalVisibleItems, placementIndex),
                                        title = stringResource(R.string.pref_lyrics_under_cover_placement),
                                        subtitle = when (lyricsUnderCoverPlacement) {
                                            LyricsUnderCoverPlacement.REPLACE_TITLE_ARTIST -> stringResource(R.string.pref_lyrics_under_cover_replace)
                                            LyricsUnderCoverPlacement.ABOVE_TITLE_ARTIST -> stringResource(R.string.pref_lyrics_under_cover_above)
                                        },
                                        onClick = hapticAction(HapticKind.UI) { showPlacementDialog = true }
                                    )

                                    SettingsItem(
                                        shape = getSettingsShape(totalVisibleItems, alwaysIndex),
                                        title = stringResource(R.string.pref_lyrics_under_cover_always),
                                        subtitle = stringResource(R.string.pref_lyrics_under_cover_always_sub),
                                        hasSwitch = true,
                                        switchState = lyricsUnderCoverAlways,
                                        onSwitchChange = {
                                            lyricsUnderCoverAlways = it
                                            prefs.setLyricsUnderCoverAlwaysVisible(it)
                                        }
                                    )
                                }
                            }

                            SettingsItem(
                                shape = getSettingsShape(totalVisibleItems, miniLandscapeIndex),
                                title = stringResource(R.string.pref_landscape_mini_lyrics),
                                subtitle = stringResource(R.string.pref_landscape_mini_lyrics_sub),
                                hasSwitch = true,
                                switchState = landscapeMiniLyrics,
                                onSwitchChange = {
                                    landscapeMiniLyrics = it
                                    prefs.setLandscapeMiniLyrics(it)
                                },
                                highlightKey = "pref_landscape_mini_lyrics"
                            )

                            SettingsItem(
                                shape = getSettingsShape(totalVisibleItems, hideSectionTagsIndex),
                                title = stringResource(R.string.pref_lyrics_hide_section_tags),
                                subtitle = stringResource(R.string.pref_lyrics_hide_section_tags_sub),
                                hasSwitch = true,
                                switchState = playerViewModel.hidePlainSectionTags,
                                onSwitchChange = { playerViewModel.updateHidePlainSectionTags(it) },
                                highlightKey = "pref_lyrics_hide_section_tags"
                            )

                            SettingsItem(
                                shape = getSettingsShape(totalVisibleItems, oneLineIndex),
                                title = stringResource(R.string.pref_lyrics_one_line_title),
                                subtitle = stringResource(R.string.pref_lyrics_one_line_sub),
                                hasSwitch = true,
                                switchState = playerViewModel.oneLineLyricsEnabled,
                                onSwitchChange = { playerViewModel.updateOneLineLyricsEnabled(it) },
                                highlightKey = "pref_lyrics_one_line"
                            )

                            androidx.compose.animation.AnimatedVisibility(
                                visible = playerViewModel.oneLineLyricsEnabled,
                                enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                                exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()
                            ) {
                                SettingsItem(
                                    shape = getSettingsShape(totalVisibleItems, oneLineIdleNoteIndex),
                                    title = stringResource(R.string.pref_lyrics_one_line_idle_note),
                                    subtitle = stringResource(R.string.pref_lyrics_one_line_idle_note_sub),
                                    hasSwitch = true,
                                    switchState = playerViewModel.oneLineIdleNote,
                                    onSwitchChange = { playerViewModel.updateOneLineIdleNote(it) },
                                    highlightKey = "pref_lyrics_one_line_idle_note"
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun AlignRadioButton(text: String, mode: LyricsAlignment, selected: LyricsAlignment, onSelect: (LyricsAlignment) -> Unit) {
        Row(Modifier.fillMaxWidth().clickable { onSelect(mode) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = (mode == selected), onClick = null)
            Spacer(Modifier.width(8.dp))
            Text(text)
        }
    }

