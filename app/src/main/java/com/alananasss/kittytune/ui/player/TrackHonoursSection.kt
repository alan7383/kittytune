@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Who plays the track the most and what it has earned, as two more pills in the row of its numbers. Each shows the
 * pictures of what it opens, and is there only when its setting is on and SoundCloud has something for the track.
 */
@Composable
internal fun TrackHonoursPills(vm: PlayerViewModel, track: Track) {
    val prefs = LocalContext.current.let { context -> remember { PlayerPreferences(context) } }
    val fansShown = prefs.getPanelTopFansShown()
    val badgesShown = prefs.getPanelBadgesShown()
    val id = if (track.hasSoundCloudComments()) track.id else 0L
    // Of its own, as two tracks can be on screen at once.
    val honours = remember(id) { vm.newTrackHonours() }
    LaunchedEffect(id, fansShown, badgesShown) { honours.load(id, fansShown, badgesShown) }

    var fansOpen by remember(id) { mutableStateOf(false) }
    var badgesOpen by remember(id) { mutableStateOf(false) }
    if (fansShown && honours.hasFans) {
        val top = honours.fans[FanPeriod.ALL_TIME].orEmpty().ifEmpty { honours.fans[FanPeriod.FIRST_WEEK].orEmpty() }
        HonoursPill(stringResource(R.string.top_fans_title), onClick = { fansOpen = true }) {
            top.take(3).forEach { PillPicture { FanPicture(it.avatarUrl, 18.dp) } }
        }
    }
    if (badgesShown && honours.hasBadges) {
        val earned = honours.badges.filter { it.earnedAt != null }
        HonoursPill(stringResource(R.string.badges_title), onClick = { badgesOpen = true }) {
            earned.take(3).forEach { PillPicture { BadgePicture(it, 18.dp) } }
        }
    }
    if (fansOpen) TopFansDialog(
        fans = honours.fans,
        onFan = { fansOpen = false; vm.navigateToArtist(it.userId) },
        onHide = honours::hide,
        onClose = { fansOpen = false },
        steps = { TopFanStepsRow(vm, track) },
    )
    if (badgesOpen) BadgesDialog(honours.badges) { badgesOpen = false }
}

/** Sized like the pills of numbers it sits with. */
@Composable
internal fun HonoursPill(label: String, onClick: () -> Unit, pictures: @Composable () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.clip(CircleShape).hapticClickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(start = 4.dp, end = 9.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) { pictures() }
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun PillPicture(picture: @Composable () -> Unit) {
    Box(Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(1.dp)) { picture() }
}

@Composable
private fun FanPicture(url: String?, size: Dp) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(size).clip(CircleShape).background(scheme.secondaryContainer), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Person, contentDescription = null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(size * 0.6f))
        if (url != null) AsyncImage(url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** Drawn here: SoundCloud's own pictures are SVG files, which the image loader does not read. */
@Composable
private fun BadgePicture(badge: TrackBadge, size: Dp) {
    val scheme = MaterialTheme.colorScheme
    val earned = badge.earnedAt != null
    val icon: ImageVector = when (badge.wording()?.first) {
        BadgeTexts.FIRST_FANS -> Icons.Rounded.Headphones
        BadgeTexts.ON_REPEAT -> Icons.Rounded.Repeat
        BadgeTexts.TALKED_ABOUT -> Icons.Rounded.ChatBubble
        BadgeTexts.TAKING_OFF -> Icons.Rounded.RocketLaunch
        BadgeTexts.BUZZING -> Icons.Rounded.Bolt
        BadgeTexts.CHARTED -> Icons.Rounded.Leaderboard
        BadgeTexts.GOATED, null -> Icons.Rounded.EmojiEvents
    }
    Box(
        Modifier.size(size).background(if (earned) scheme.primary else scheme.surfaceContainerHighest, MaterialShapes.Cookie9Sided.toShape()),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (earned) scheme.onPrimary else scheme.onSurfaceVariant, modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
internal fun HonoursDialog(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.8f).dp),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    FilledTonalIconButton(shapes = IconButtonDefaults.shapes(), onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.btn_close))
                    }
                }
                content()
            }
        }
    }
}

internal fun rowShape(index: Int, last: Int): Shape {
    val top = if (index == 0) 20.dp else 4.dp
    val bottom = if (index == last) 20.dp else 4.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
internal fun TopFansDialog(
    fans: Map<FanPeriod, List<TopFan>>,
    onFan: (TopFan) -> Unit,
    onHide: (FanPeriod, TopFan) -> Unit,
    onClose: () -> Unit,
    steps: @Composable () -> Unit = {},
) {
    var period by remember { mutableStateOf(if (fans[FanPeriod.ALL_TIME].isNullOrEmpty()) FanPeriod.FIRST_WEEK else FanPeriod.ALL_TIME) }
    var hiding by remember { mutableStateOf<TopFan?>(null) }
    HonoursDialog(stringResource(R.string.top_fans_title), onClose) {
        ExpressiveConnectedButtonGroup(
            options = FanPeriod.entries,
            selectedOption = period,
            onOptionSelected = { period = it },
            fillMaxWidth = true,
            uncheckedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            labelProvider = { Text(stringResource(if (it == FanPeriod.ALL_TIME) R.string.top_fans_all_time else R.string.top_fans_first_week), maxLines = 1) },
        )
        Text(
            stringResource(if (period == FanPeriod.ALL_TIME) R.string.top_fans_all_time_sub else R.string.top_fans_first_week_sub),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        steps()
        val shown = fans[period].orEmpty()
        if (shown.isEmpty()) Column(
            Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.size(96.dp).background(MaterialTheme.colorScheme.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(44.dp))
            }
            Text(stringResource(R.string.top_fans_none), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        } else LazyColumn(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(shown, key = { _, fan -> "$period${fan.userId}" }) { index, fan ->
                FanRow(index, fan, rowShape(index, shown.lastIndex), onClick = { onFan(fan) }, onHide = { hiding = fan })
            }
        }
    }
    hiding?.let { fan ->
        AlertDialog(
            onDismissRequest = { hiding = null },
            icon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
            title = { Text(stringResource(R.string.top_fans_hide_title, fan.name), textAlign = TextAlign.Center) },
            text = { Text(stringResource(R.string.top_fans_hide_text)) },
            confirmButton = {
                Button(
                    onClick = { hiding = null; onHide(period, fan) },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError),
                ) { Text(stringResource(R.string.top_fans_hide)) }
            },
            dismissButton = { TextButton(onClick = { hiding = null }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.btn_cancel)) } },
        )
    }
}

@Composable
private fun FanRow(index: Int, fan: TopFan, shape: Shape, onClick: () -> Unit, onHide: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = shape, color = scheme.surfaceContainerHighest) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val first = index == 0
            Box(
                Modifier.size(32.dp).background(
                    if (first) scheme.primary else scheme.surfaceContainerHigh,
                    if (first) MaterialShapes.Cookie9Sided.toShape() else CircleShape,
                ),
                contentAlignment = Alignment.Center,
            ) {
                Text("${index + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (first) scheme.onPrimary else scheme.onSurfaceVariant)
            }
            FanPicture(fan.avatarUrl, 40.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(fan.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (fan.verified) Icon(Icons.Rounded.Verified, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(16.dp))
                }
                Text(pluralStringResource(R.plurals.top_fans_plays, fan.plays, fan.plays), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            if (fan.canHide) FilledTonalIconButton(onClick = hapticAction(HapticKind.UI, onHide), shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.VisibilityOff, contentDescription = stringResource(R.string.top_fans_hide), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun BadgesDialog(badges: List<TrackBadge>, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    HonoursDialog(stringResource(R.string.badges_title), onClose) {
        LazyColumn(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(badges) { index, badge ->
                val earned = badge.earnedAt != null
                val (texts, count) = badge.wording() ?: (null to null)
                @Composable fun written(text: Int) = if (count != null) stringResource(text, count) else stringResource(text)
                Surface(shape = rowShape(index, badges.lastIndex), color = if (earned) scheme.surfaceContainerHighest else scheme.surfaceContainer) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        BadgePicture(badge, 48.dp)
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (texts != null) written(texts.title) else badge.kind.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (earned) scheme.onSurface else scheme.onSurfaceVariant,
                            )
                            if (texts != null) Text(written(if (earned) texts.earned else texts.locked), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            badge.earnedAt?.let { Text(stringResource(R.string.badge_earned_on, dayOf(it)), style = MaterialTheme.typography.labelSmall, color = scheme.primary) }
                        }
                    }
                }
            }
        }
    }
}

private fun dayOf(epochSeconds: Long): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()))
