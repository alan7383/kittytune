@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.studio.UploadQuota
import com.alananasss.kittytune.ui.common.SettingsSwitch
import com.alananasss.kittytune.ui.common.pressScale
import com.alananasss.kittytune.ui.home.shelfAccent
import com.alananasss.kittytune.ui.profile.GROUP_GAP
import com.alananasss.kittytune.ui.profile.artistGroupShape

/*
 * The pieces the Artist Studio, its statistics and the upload page are made of, in the language of Home and of the
 * artist page: a large title with a shaped badge, and groups of blocks with wide outer corners and tight joins.
 */

/** Below this the page is a phone's, or a narrow window's: things go under one another. */
internal val STUDIO_WIDE = 720.dp

@Composable
internal fun StudioPageHeader(title: String, subtitle: String?, icon: ImageVector, onBack: (() -> Unit)?, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wide = maxWidth >= STUDIO_WIDE
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = hapticAction(HapticKind.UI, onBack), shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = str("btn_back"))
                }
                Spacer(Modifier.width(4.dp))
            }
            if (wide || onBack == null) {
                Box(
                    Modifier.size(56.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(28.dp)) }
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = if (wide) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    maxLines = if (wide) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = if (wide) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            actions()
        }
    }
}

/** A section's title with its shaped badge, and where the rest of it is. */
@Composable
internal fun StudioSectionTitle(title: String, icon: ImageVector, accent: Int, subtitle: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    val look = shelfAccent(accent)
    Row(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(look.shape).background(look.container), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = look.onContainer, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (action != null && onAction != null) {
            TextButton(onClick = hapticAction(HapticKind.UI, onAction), shapes = ButtonDefaults.shapes()) {
                Text(action, fontWeight = FontWeight.Bold)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Blocks one under the other, joined. Each of [blocks] is given the shape of its place in the group. */
@Composable
internal fun StudioGroup(blocks: List<@Composable (Shape) -> Unit>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
        blocks.forEachIndexed { index, block -> block(artistGroupShape(index, blocks.size, outer = 24.dp)) }
    }
}

/** One block of a group. */
@Composable
internal fun StudioBlock(
    shape: Shape, modifier: Modifier = Modifier, padding: Dp = 16.dp, color: Color = MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(shape).background(color)
            .then(if (onClick != null) Modifier.combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = hapticAction(HapticKind.UI, onClick)) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Something to turn on or off, as a block of a group: the whole of it is the switch. */
@Composable
internal fun StudioSwitch(
    shape: Shape, title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit,
    icon: ImageVector? = null, enabled: Boolean = true, trailing: (@Composable () -> Unit)? = null, below: (@Composable () -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            trailing?.invoke()
            Spacer(Modifier.width(12.dp))
            SettingsSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
        below?.invoke()
    }
}

/** Side by side when there is room, two by two when there is not; the corners follow the place in the group. */
@Composable
internal fun StudioTiles(count: Int, modifier: Modifier = Modifier, tile: @Composable (index: Int, modifier: Modifier, shape: Shape) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val perRow = if (maxWidth >= STUDIO_WIDE || count < 3) count else 2
        val rows = (count + perRow - 1) / perRow
        Column(verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
            for (row in 0 until rows) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
                    val last = minOf(count, (row + 1) * perRow) - 1
                    for (index in row * perRow..last) {
                        fun corner(rowEnd: Boolean, columnEnd: Boolean) = if (rowEnd && columnEnd) 24.dp else 8.dp
                        val start = index == row * perRow
                        val shape = RoundedCornerShape(
                            topStart = corner(row == 0, start), topEnd = corner(row == 0, index == last),
                            bottomStart = corner(row == rows - 1, start), bottomEnd = corner(row == rows - 1, index == last),
                        )
                        tile(index, Modifier.weight(1f).fillMaxHeight(), shape)
                    }
                }
            }
        }
    }
}

/** A way to somewhere else: its shaped icon and its name. */
@Composable
internal fun StudioLinkTile(icon: ImageVector, title: String, index: Int, shape: Shape, modifier: Modifier, badge: String? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val look = shelfAccent(index)
    Row(
        modifier.pressScale(interaction).clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(interactionSource = interaction, indication = ripple(), role = Role.Button, onClick = hapticAction(HapticKind.UI, onClick))
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(look.shape).background(look.container), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = look.onContainer, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (badge != null) StudioBadge(badge)
        }
    }
}

@Composable
internal fun StudioBadge(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onTertiaryContainer,
        maxLines = 1,
        modifier = modifier.clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
internal fun StudioCover(url: String?, size: Dp, shape: Shape = RoundedCornerShape(14.dp)) {
    Box(Modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(size / 2.4f))
        if (!url.isNullOrBlank()) AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
    }
}

/** What stands where there is nothing to show, or where SoundCloud did not answer. */
@Composable
internal fun StudioNotice(icon: ImageVector, title: String, body: String?, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).clip(MaterialShapes.SoftBurst.toShape()).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (!body.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = hapticAction(HapticKind.UI, onAction), shapes = ButtonDefaults.shapes()) { Text(action, fontWeight = FontWeight.Bold) }
        }
    }
}

/** The upload minutes of the plan that are used, with [coming] seconds about to be. */
@Composable
internal fun StudioQuota(quota: UploadQuota, coming: Int = 0) {
    val limit = quota.limitSeconds
    Text(
        if (limit == null) str("upload_quota_unlimited") else str("upload_quota", quota.usedSeconds / 60, limit / 60),
        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
    )
    if (limit != null) {
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(progress = { ((quota.usedSeconds + coming).toFloat() / limit).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    }
}
