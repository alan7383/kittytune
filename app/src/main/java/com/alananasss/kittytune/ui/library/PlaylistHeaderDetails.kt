@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.alananasss.kittytune.ui.library

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.profile.agoLabel
import com.alananasss.kittytune.ui.profile.decodeHtmlEntities
import com.alananasss.kittytune.ui.profile.nonBlankBio
import com.alananasss.kittytune.utils.LocaleUtils
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale

internal fun formatApiDate(raw: String?, locale: Locale = Locale.getDefault()): String {
    if (raw.isNullOrBlank()) return ""
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy/MM/dd HH:mm:ss Z",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd",
    )
    for (p in patterns) {
        val parsed = runCatching { SimpleDateFormat(p, Locale.US).parse(raw) }.getOrNull()
        if (parsed != null) {
            return SimpleDateFormat("d MMM yyyy", locale).format(parsed)
        }
    }
    return raw.take(10)
}

internal fun parseTagList(raw: String?): List<String> =
    Regex("\"([^\"]+)\"|(\\S+)").findAll(raw.orEmpty())
        .map { (it.groupValues[1].ifBlank { it.groupValues[2] }).trim() }
        .filter { it.isNotBlank() && !it.contains('=') }
        .distinct()
        .toList()

internal fun parsePlaylistHeaderUpdatedMs(raw: String?): Long? =
    com.alananasss.kittytune.data.network.parseSoundCloudTimestampMs(raw).takeIf { it > 0L }

private fun parseReleaseTime(raw: String?): Long? = raw?.let {
    runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
        ?: runCatching { SimpleDateFormat("yyyy/MM/dd HH:mm:ss Z", Locale.US).parse(it)?.time }.getOrNull()
        ?: runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(it)?.time }.getOrNull()
}?.takeIf { it != 0L }

private fun compact(n: Int): String = when {
    n >= 1_000_000 -> String.format(Locale.ROOT, "%.1fM", n / 1_000_000.0).replace(".0M", "M")
    n >= 1_000 -> String.format(Locale.ROOT, "%.1fK", n / 1_000.0).replace(".0K", "K")
    else -> n.toString()
}

@Composable
private fun Fact(icon: ImageVector, text: String) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f))
            .padding(start = 10.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * Playlist header metadata: likes, reposts, updated ago / release date tonal pills,
 * expandable description (2 to 12 lines), and clickable #tag chips.
 */
@Composable
internal fun PlaylistHeaderDetails(
    likes: Int?,
    reposts: Int?,
    updated: String?,
    releaseDate: String?,
    description: String?,
    genre: String?,
    tagList: String?,
    onTag: (String) -> Unit,
) {
    val context = LocalContext.current
    val locale = remember(context) { LocaleUtils.getLocale(context) }
    val updatedMs = remember(updated) { parsePlaylistHeaderUpdatedMs(updated) }
    val releaseMs = remember(releaseDate) { parseReleaseTime(releaseDate) }
    val tags = remember(genre, tagList) {
        (listOfNotNull(genre?.takeIf { it.isNotBlank() }) + parseTagList(tagList))
            .distinctBy { it.lowercase() }
            .take(6)
    }
    val hasFacts = (likes ?: 0) > 0 || (reposts ?: 0) > 0 || updatedMs != null || releaseMs != null
    Column(Modifier.widthIn(max = 640.dp)) {
        if (hasFacts) {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                likes?.takeIf { it > 0 }?.let {
                    Fact(Icons.Rounded.Favorite, pluralStringResource(R.plurals.playlist_likes_count, it, compact(it)))
                }
                reposts?.takeIf { it > 0 }?.let {
                    Fact(Icons.Rounded.Repeat, pluralStringResource(R.plurals.playlist_reposts_count, it, compact(it)))
                }
                if (releaseMs != null) {
                    Fact(Icons.Rounded.CalendarMonth, SimpleDateFormat("d MMM yyyy", locale).format(Date(releaseMs)))
                } else if (updatedMs != null) {
                    agoLabel(updatedMs)?.let { ago ->
                        Fact(Icons.Rounded.Update, stringResource(R.string.playlist_updated, ago))
                    }
                }
            }
        }
        val about = description.nonBlankBio()?.let(::decodeHtmlEntities)
        if (about != null) {
            var expanded by remember(about) { mutableStateOf(false) }
            Spacer(Modifier.height(10.dp))
            Text(
                text = about,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                maxLines = if (expanded) 12 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = hapticAction(HapticKind.LIGHT) { expanded = !expanded })
                    .animateContentSize(),
            )
        }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { tag ->
                    Text(
                        text = "#$tag",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .clickable(onClick = hapticAction(HapticKind.UI) { onTag(tag) })
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}
