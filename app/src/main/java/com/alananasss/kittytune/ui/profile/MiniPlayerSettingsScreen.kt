package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.MiniPlayerBackgroundStyle
import com.alananasss.kittytune.data.local.MiniPlayerStyle
import com.alananasss.kittytune.data.local.MiniPlayerSwipeAction
import com.alananasss.kittytune.data.local.MiniPlayerVerticalGesture
import com.alananasss.kittytune.data.local.MiniPlayerWidth
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.ui.common.AutoScrollToHighlightedItem
import com.alananasss.kittytune.ui.common.SettingsGroupTitle
import com.alananasss.kittytune.ui.common.SettingsItem
import com.alananasss.kittytune.ui.common.SettingsScaffold
import com.alananasss.kittytune.ui.common.getSettingsShape
import com.alananasss.kittytune.ui.player.PlayerViewModel

/** Everything about the mini player: its style, gestures, buttons and background. */
@Composable
fun MiniPlayerSettingsScreen(
    isTablet: Boolean,
    playerViewModel: PlayerViewModel,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { PlayerPreferences(context) }

    val miniPlayerStyle by prefs.miniPlayerStyleFlow().collectAsState(initial = prefs.getMiniPlayerStyle())
    val miniPlayerBackground by prefs.miniPlayerBackgroundStyleFlow().collectAsState(initial = prefs.getMiniPlayerBackgroundStyle())
    var showMiniPlayerBackgroundDialog by remember { mutableStateOf(false) }
    val miniPlayerSwipeTrack by prefs.miniPlayerSwipeTrackFlow().collectAsState(initial = prefs.getMiniPlayerSwipeTrack())
    val miniPlayerVerticalGesture by prefs.miniPlayerVerticalGestureFlow().collectAsState(initial = prefs.getMiniPlayerVerticalGesture())
    val miniPlayerShowTrackButtons by prefs.miniPlayerShowTrackButtonsFlow().collectAsState(initial = prefs.getMiniPlayerShowTrackButtons())
    val miniPlayerWidth by prefs.miniPlayerWidthFlow().collectAsState(initial = prefs.getMiniPlayerWidth())
    var showMiniPlayerWidthDialog by remember { mutableStateOf(false) }
    var showMiniPlayerStyleDialog by remember { mutableStateOf(false) }
    val miniPlayerClassicShowCover by prefs.miniPlayerClassicShowCoverFlow().collectAsState(initial = prefs.getMiniPlayerClassicShowCover())
    val miniPlayerClassicCoverAsBackground by prefs.miniPlayerClassicCoverAsBackgroundFlow().collectAsState(initial = prefs.getMiniPlayerClassicCoverAsBackground())
    val miniPlayerClassicProgressFill by prefs.miniPlayerClassicProgressFillFlow().collectAsState(initial = prefs.getMiniPlayerClassicProgressFill())
    val wavyPlayPause by prefs.wavyPlayPauseFlow().collectAsState(initial = prefs.getWavyPlayPauseButton())
    val miniPlayerSwipeAction by prefs.miniPlayerSwipeActionFlow().collectAsState(initial = prefs.getMiniPlayerSwipeAction())
    var showSwipeActionDialog by remember { mutableStateOf(false) }

    if (showSwipeActionDialog) {
        AlertDialog(
            onDismissRequest = { showSwipeActionDialog = false },
            title = { Text(stringResource(R.string.pref_mini_player_swipe_action_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                prefs.setMiniPlayerSwipeAction(MiniPlayerSwipeAction.CHANGE_TRACK)
                                showSwipeActionDialog = false
                            }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = miniPlayerSwipeAction == MiniPlayerSwipeAction.CHANGE_TRACK,
                            onClick = null
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.pref_mini_player_swipe_action_change_track),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.pref_mini_player_swipe_action_change_track_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                prefs.setMiniPlayerSwipeAction(MiniPlayerSwipeAction.DISMISS)
                                showSwipeActionDialog = false
                            }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = miniPlayerSwipeAction == MiniPlayerSwipeAction.DISMISS,
                            onClick = null
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.pref_mini_player_swipe_action_dismiss),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.pref_mini_player_swipe_action_dismiss_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSwipeActionDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    if (showMiniPlayerBackgroundDialog) {
        AlertDialog(
            onDismissRequest = { showMiniPlayerBackgroundDialog = false },
            title = { Text(stringResource(R.string.pref_mini_player_background), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        MiniPlayerBackgroundStyle.SOLID to R.string.pref_mini_player_bg_solid,
                        MiniPlayerBackgroundStyle.GRADIENT to R.string.pref_mini_player_bg_gradient,
                        MiniPlayerBackgroundStyle.BLUR to R.string.pref_mini_player_bg_blur,
                        MiniPlayerBackgroundStyle.GLOW to R.string.pref_mini_player_bg_glow,
                        MiniPlayerBackgroundStyle.LIVE_MESH to R.string.pref_mini_player_bg_live_mesh
                    ).forEach { (option, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    prefs.setMiniPlayerBackgroundStyle(option)
                                    showMiniPlayerBackgroundDialog = false
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = miniPlayerBackground == option, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(text = stringResource(label), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMiniPlayerBackgroundDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    if (showMiniPlayerWidthDialog) {
        AlertDialog(
            onDismissRequest = { showMiniPlayerWidthDialog = false },
            title = { Text(stringResource(R.string.pref_mini_player_width), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                prefs.setMiniPlayerWidth(MiniPlayerWidth.WIDE)
                                showMiniPlayerWidthDialog = false
                            }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = miniPlayerWidth == MiniPlayerWidth.WIDE,
                            onClick = null
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.pref_mini_player_width_wide),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.pref_mini_player_width_wide_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                prefs.setMiniPlayerWidth(MiniPlayerWidth.NARROW)
                                showMiniPlayerWidthDialog = false
                            }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = miniPlayerWidth == MiniPlayerWidth.NARROW,
                            onClick = null
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.pref_mini_player_width_narrow),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.pref_mini_player_width_narrow_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMiniPlayerWidthDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    if (showMiniPlayerStyleDialog) {
        AlertDialog(
            onDismissRequest = { showMiniPlayerStyleDialog = false },
            title = { Text(stringResource(R.string.pref_mini_player_style), fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                prefs.setMiniPlayerStyle(MiniPlayerStyle.CLASSIC)
                                showMiniPlayerStyleDialog = false
                            }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = miniPlayerStyle == MiniPlayerStyle.CLASSIC,
                            onClick = null
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.pref_mini_player_style_classic),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                prefs.setMiniPlayerStyle(MiniPlayerStyle.MODERN)
                                showMiniPlayerStyleDialog = false
                            }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = miniPlayerStyle == MiniPlayerStyle.MODERN,
                            onClick = null
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.pref_mini_player_style_modern),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMiniPlayerStyleDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    val listState = rememberLazyListState()

    AutoScrollToHighlightedItem(
        listState = listState,
        keyToIndex = mapOf(
            "pref_mini_player_style" to 0,
            "pref_mini_player_swipe_track" to 0,
            "pref_mini_player_vertical_gesture" to 0,
            "pref_mini_player_show_track_buttons" to 0,
            "pref_mini_player_width" to 0,
            "pref_mini_player_background" to 0,
            "pref_wavy_play_pause" to 0,
            "pref_mini_player_classic_cover" to 0,
            "pref_mini_player_classic_background" to 0,
            "pref_mini_player_classic_progress" to 0,
            "mini_player_swipe_action" to 0,
        )
    )

    SettingsScaffold(
        title = stringResource(R.string.pref_mini_player_title),
        onBackClick = onBackClick
    ) { padding ->
        val miniPlayerHeight = if (playerViewModel.uiCurrentTrack != null) 64.dp else 0.dp
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(
                bottom = padding.calculateBottomPadding() + miniPlayerHeight + 150.dp,
                top = 8.dp
            )
        ) {
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    SettingsGroupTitle(stringResource(R.string.pref_mini_player_style))
                    Column(
                        modifier = Modifier.clip(RoundedCornerShape(24.dp)),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        // The width switch only exists where a WIDE pill makes sense - on a
                        // tablet. Phones always run the compact pill, so the row is hidden there.
                        val modernGroupCount = if (isTablet) 7 else 6
                        val classicGroupCount = 5
                        SettingsItem(
                            shape = if (miniPlayerStyle == MiniPlayerStyle.MODERN) getSettingsShape(modernGroupCount, 0) else getSettingsShape(classicGroupCount, 0),
                            title = stringResource(R.string.pref_mini_player_style),
                            subtitle = if (miniPlayerStyle == MiniPlayerStyle.MODERN) {
                                stringResource(R.string.pref_mini_player_style_modern)
                            } else {
                                stringResource(R.string.pref_mini_player_style_classic)
                            },
                            onClick = { showMiniPlayerStyleDialog = true },
                            highlightKey = "pref_mini_player_style"
                        )

                        if (miniPlayerStyle == MiniPlayerStyle.MODERN) {
                            // ── Modern (Mini) pill ──
                            SettingsItem(
                                shape = getSettingsShape(modernGroupCount, 1),
                                title = stringResource(R.string.pref_mini_player_swipe_track),
                                subtitle = stringResource(R.string.pref_mini_player_swipe_track_desc),
                                hasSwitch = true,
                                switchState = miniPlayerSwipeTrack,
                                onSwitchChange = { prefs.setMiniPlayerSwipeTrack(it) },
                                highlightKey = "pref_mini_player_swipe_track"
                            )
                            SettingsItem(
                                shape = getSettingsShape(modernGroupCount, 2),
                                title = stringResource(R.string.pref_mini_player_vertical_gesture),
                                subtitle = stringResource(R.string.pref_mini_player_vertical_gesture_sub),
                                hasSwitch = true,
                                switchState = miniPlayerVerticalGesture == MiniPlayerVerticalGesture.CLOSE,
                                onSwitchChange = { on ->
                                    prefs.setMiniPlayerVerticalGesture(
                                        if (on) MiniPlayerVerticalGesture.CLOSE
                                        else MiniPlayerVerticalGesture.OFF
                                    )
                                },
                                highlightKey = "pref_mini_player_vertical_gesture"
                            )
                            SettingsItem(
                                shape = getSettingsShape(modernGroupCount, 3),
                                title = stringResource(R.string.pref_mini_player_show_track_buttons),
                                subtitle = stringResource(R.string.pref_mini_player_show_track_buttons_desc),
                                hasSwitch = true,
                                switchState = miniPlayerShowTrackButtons,
                                onSwitchChange = { prefs.setMiniPlayerShowTrackButtons(it) },
                                highlightKey = "pref_mini_player_show_track_buttons"
                            )
                            if (isTablet) {
                                SettingsItem(
                                    shape = getSettingsShape(modernGroupCount, 4),
                                    title = stringResource(R.string.pref_mini_player_width),
                                    subtitle = when (miniPlayerWidth) {
                                        MiniPlayerWidth.NARROW -> stringResource(R.string.pref_mini_player_width_narrow)
                                        else -> stringResource(R.string.pref_mini_player_width_wide)
                                    },
                                    onClick = { showMiniPlayerWidthDialog = true },
                                    highlightKey = "pref_mini_player_width"
                                )
                            }
                            SettingsItem(
                                shape = getSettingsShape(modernGroupCount, if (isTablet) 5 else 4),
                                title = stringResource(R.string.pref_mini_player_background),
                                subtitle = when (miniPlayerBackground) {
                                    MiniPlayerBackgroundStyle.GRADIENT -> stringResource(R.string.pref_mini_player_bg_gradient)
                                    MiniPlayerBackgroundStyle.BLUR -> stringResource(R.string.pref_mini_player_bg_blur)
                                    MiniPlayerBackgroundStyle.GLOW -> stringResource(R.string.pref_mini_player_bg_glow)
                                    MiniPlayerBackgroundStyle.LIVE_MESH -> stringResource(R.string.pref_mini_player_bg_live_mesh)
                                    else -> stringResource(R.string.pref_mini_player_bg_solid)
                                },
                                onClick = { showMiniPlayerBackgroundDialog = true },
                                highlightKey = "pref_mini_player_background"
                            )
                            SettingsItem(
                                shape = getSettingsShape(modernGroupCount, if (isTablet) 6 else 5),
                                title = stringResource(R.string.pref_wavy_play_pause),
                                subtitle = stringResource(R.string.pref_wavy_play_pause_sub),
                                hasSwitch = true,
                                switchState = wavyPlayPause,
                                onSwitchChange = { prefs.setWavyPlayPauseButton(it) },
                                highlightKey = "pref_wavy_play_pause"
                            )
                        } else {
                            // ── Classic strip: three INDEPENDENT on/off toggles the user mixes
                            //    freely, plus the swipe gesture. ──
                            SettingsItem(
                                shape = getSettingsShape(classicGroupCount, 1),
                                title = stringResource(R.string.pref_mini_player_classic_cover),
                                subtitle = stringResource(R.string.pref_mini_player_classic_cover_left_desc),
                                hasSwitch = true,
                                switchState = miniPlayerClassicShowCover,
                                onSwitchChange = { prefs.setMiniPlayerClassicShowCover(it) },
                                highlightKey = "pref_mini_player_classic_cover"
                            )
                            SettingsItem(
                                shape = getSettingsShape(classicGroupCount, 2),
                                title = stringResource(R.string.pref_mini_player_classic_background),
                                subtitle = stringResource(R.string.pref_mini_player_classic_cover_bg_desc),
                                hasSwitch = true,
                                switchState = miniPlayerClassicCoverAsBackground,
                                onSwitchChange = { prefs.setMiniPlayerClassicCoverAsBackground(it) },
                                highlightKey = "pref_mini_player_classic_background"
                            )
                            SettingsItem(
                                shape = getSettingsShape(classicGroupCount, 3),
                                title = stringResource(R.string.pref_mini_player_classic_progress),
                                subtitle = stringResource(R.string.pref_mini_player_classic_progress_fill_desc),
                                hasSwitch = true,
                                switchState = miniPlayerClassicProgressFill,
                                onSwitchChange = { prefs.setMiniPlayerClassicProgressFill(it) },
                                highlightKey = "pref_mini_player_classic_progress"
                            )
                            SettingsItem(
                                shape = getSettingsShape(classicGroupCount, 4),
                                title = stringResource(R.string.pref_mini_player_swipe_action_title),
                                subtitle = when (miniPlayerSwipeAction) {
                                    MiniPlayerSwipeAction.CHANGE_TRACK ->
                                        stringResource(R.string.pref_mini_player_swipe_action_change_track)
                                    MiniPlayerSwipeAction.DISMISS ->
                                        stringResource(R.string.pref_mini_player_swipe_action_dismiss)
                                },
                                onClick = { showSwipeActionDialog = true },
                                highlightKey = "mini_player_swipe_action"
                            )
                        }
                    }
                }
            }
        }
    }
}
