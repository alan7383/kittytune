@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CardMembership
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.StreamResolver
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction

/** One quiet pill beside the numbers of a track, only when its artist can be helped from it. Everything else waits behind it. */
@Composable
internal fun TrackSupportPill(vm: PlayerViewModel, track: Track) {
    val context = LocalContext.current
    val shown = remember { PlayerPreferences(context) }.getPanelSupportShown()
    val id = if (track.hasSoundCloudComments()) track.id else 0L
    val creator = track.user?.id?.takeIf { it > 0L && it != vm.currentUserId }
    LaunchedEffect(id, creator, shown, vm.currentUserId) {
        vm.trackSupport.useAccount(vm.currentUserId)
        if (shown && id > 0L) {
            vm.trackSupport.load(id)
            vm.artistSupport.load(creator)
        }
    }
    if (!shown || id <= 0L) return
    val ways = vm.trackSupport.of(id)
    val gift = vm.artistSupport.offerOf(creator)
    if (ways?.link == null && ways?.sold == null && gift == null) return

    var open by remember(id) { mutableStateOf(false) }
    var giving by remember(id) { mutableStateOf(false) }
    val artist = track.user?.username.orEmpty()
    HonoursPill(str("support_pill"), onClick = { open = true }) { Icon(Icons.Rounded.VolunteerActivism, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(2.dp).size(14.dp)) }
    if (open) {
        val browser = LocalUriHandler.current
        val downloaded by DownloadManager.downloadedIds.collectAsState()
        val progress by DownloadManager.downloadProgress.collectAsState()
        LaunchedEffect(id, ways?.sold?.owned) { vm.trackSupport.loadDetails(id, track.user?.id) }
        TrackSupportDialog(
            artist = artist,
            ways = ways ?: SupportWays(null, null),
            canGive = gift != null,
            files = vm.trackSupport.filesOf(id),
            others = vm.trackSupport.soldBy(track.user?.id).filter { it.id != id },
            // A track SoundCloud keeps from this account is found elsewhere: that is not said to come from there.
            offline = Offline(id in downloaded, progress[id], fromSoundCloud = !StreamResolver.isRestricted(track)),
            opening = vm.trackSupport.opening,
            preparing = vm.trackSupport.preparing,
            onLink = { url -> runCatching { browser.openUri(url) }.onFailure { vm.trackSupportFailed() } },
            onGive = { open = false; giving = true },
            onBuy = { extra -> vm.buyTrack(id, extra) { open = false } },
            onDownload = { vm.trackSupport.download(id, it) },
            onListenOffline = { vm.downloadTrack(track) },
            onTrack = { open = false; vm.navigateToTrackDetails(it.id, 0) },
            onClose = { open = false },
        )
    }
    if (giving && gift != null && creator != null) SupportArtistDialog(
        artist = artist,
        offer = gift,
        opening = vm.artistSupport.opening,
        onPay = { amount -> vm.supportArtist(creator, id, amount) { giving = false } },
        onClose = { giving = false },
    )
}

/** Where KittyTune's own download of the track is. */
internal data class Offline(val done: Boolean = false, val progress: Int? = null, val fromSoundCloud: Boolean = true)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrackSupportDialog(
    artist: String,
    ways: SupportWays,
    canGive: Boolean,
    files: List<SoldFormat>,
    others: List<ListedTrack>,
    offline: Offline,
    opening: Boolean,
    preparing: String?,
    onLink: (String) -> Unit,
    onGive: () -> Unit,
    onBuy: (Int) -> Unit,
    onDownload: (SoldFormat) -> Unit,
    onListenOffline: () -> Unit,
    onTrack: (ListedTrack) -> Unit,
    onClose: () -> Unit,
) {
    HonoursDialog(str("support_title"), onClose) {
        TrackSupportContent(artist, ways, canGive, files, others, offline, opening, preparing, onLink, onGive, onBuy, onDownload, onListenOffline, onTrack)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrackSupportContent(
    artist: String,
    ways: SupportWays,
    canGive: Boolean,
    files: List<SoldFormat>,
    others: List<ListedTrack>,
    offline: Offline,
    opening: Boolean,
    preparing: String?,
    onLink: (String) -> Unit,
    onGive: () -> Unit,
    onBuy: (Int) -> Unit,
    onDownload: (SoldFormat) -> Unit,
    onListenOffline: () -> Unit,
    onTrack: (ListedTrack) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ways.link?.let { LinkCard(it, onLink) }
        ways.sold?.let { if (it.owned) OwnedCard(files, preparing, onDownload) else SoldCard(it, artist, opening, onBuy, onLink) }
        // For those who only want to listen: neither the shop nor the artist's own file is needed for that.
        if (ways.link != null || ways.sold?.owned == false) OfflineCard(offline, onListenOffline)
        if (canGive) WayCard(Icons.Rounded.VolunteerActivism, str("support_gift_title"), str("support_gift_sub", artist)) {
            WayButton(str("support_gift_button"), onGive)
        }
        if (others.isNotEmpty()) {
            Text(str("support_also_sold"), style = MaterialTheme.typography.titleSmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
            ListedTracks(others, onTrack)
        }
        Text(str("support_honest_note"), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
    }
}

/** A card of the dialog: a picture or an icon, what it is, then whatever acts on it. */
@Composable
private fun WayCard(icon: ImageVector, title: String, subtitle: String, image: String? = null, body: String? = null, action: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(24.dp), color = scheme.surfaceContainerHighest, contentColor = scheme.onSurface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                WayPicture(icon, image, 52.dp)
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
            if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis)
            action()
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WayPicture(icon: ImageVector, image: String?, size: Dp) {
    val scheme = MaterialTheme.colorScheme
    val shape = if (image == null) MaterialShapes.Cookie9Sided.toShape() else RoundedCornerShape(16.dp)
    Box(Modifier.size(size).clip(shape).background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(size * 0.46f))
        if (image != null) AsyncImage(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WayButton(text: String, onClick: () -> Unit, icon: ImageVector? = null, busy: Boolean = false, enabled: Boolean = true) {
    val colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
    FilledTonalButton(onClick = hapticAction(HapticKind.UI, onClick), enabled = enabled && !busy, shapes = ButtonDefaults.shapes(), colors = colors, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
        if (busy) LoadingIndicator(Modifier.size(24.dp)) else {
            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.padding(start = 8.dp).size(18.dp))
        }
    }
}

@Composable
private fun LinkCard(link: ArtistLink, onLink: (String) -> Unit) {
    val kind = link.type?.let { typeName(it) }
    val price = if (link.isFree) str("support_free") else link.price
    WayCard(
        icon = typeIcon(link.type),
        title = link.title ?: str("support_link_title"),
        // Where it leads is always said: the artist can link to anything.
        subtitle = listOfNotNull(kind, price, link.host).distinct().joinToString(" · "),
        image = link.image,
        body = link.description,
    ) {
        WayButton(link.button ?: str("support_open_link"), { onLink(link.url) }, Icons.AutoMirrored.Rounded.OpenInNew)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SoldCard(sold: SoldTrack, artist: String, opening: Boolean, onBuy: (Int) -> Unit, onLink: (String) -> Unit) {
    var extra by remember(sold) { mutableStateOf(0) }
    val best = sold.best
    WayCard(
        icon = Icons.Rounded.MusicNote,
        title = str("support_buy_title"),
        subtitle = listOfNotNull(sold.written(sold.price), str("support_buy_kind"), best).joinToString(" · "),
        body = str(if (best != null) "support_buy_original" else "support_buy_sub", artist),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sold.maxExtra >= STEP) Column {
                Row {
                    Text(str("support_extra"), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Text(sold.written(extra), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = extra.toFloat(),
                    onValueChange = { extra = ((it / STEP).toInt() * STEP).coerceIn(0, sold.maxExtra) },
                    valueRange = 0f..sold.maxExtra.toFloat(),
                )
            }
            WayButton(str("support_buy_button", sold.written(sold.price + extra)), { onBuy(extra) }, Icons.AutoMirrored.Rounded.OpenInNew, busy = opening)
            Text(str("support_buy_tax"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow {
                TextButton(onClick = { onLink("https://soundcloud.com/pages/downloads-fan-terms-of-use") }, shapes = ButtonDefaults.shapes(), contentPadding = PaddingValues(horizontal = 8.dp)) { Text(str("support_terms_downloads"), style = MaterialTheme.typography.labelMedium) }
                if (sold.maxExtra >= STEP) TextButton(onClick = { onLink("https://soundcloud.com/pages/paid-supporters-terms-of-use") }, shapes = ButtonDefaults.shapes(), contentPadding = PaddingValues(horizontal = 8.dp)) { Text(str("support_terms_gifts"), style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

/** KittyTune's own download, less loud than the ways to help. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OfflineCard(offline: Offline, onClick: () -> Unit) {
    WayCard(Icons.Rounded.Headphones, str("support_offline_title"), str(if (offline.fromSoundCloud) "support_offline_sub" else "support_offline_elsewhere")) {
        val busy = offline.progress != null && !offline.done
        OutlinedButton(
            onClick = hapticAction(HapticKind.UI, onClick),
            enabled = !offline.done && !busy,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        ) {
            Icon(if (offline.done) Icons.Rounded.Check else Icons.Rounded.Download, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
            Text(if (offline.done) str("btn_downloaded") else if (busy) "${offline.progress} %" else str(if (offline.fromSoundCloud) "support_offline_button" else "btn_download"), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Fifty hundredths at a time. */
private const val STEP = 50

@Composable
private fun OwnedCard(files: List<SoldFormat>, preparing: String?, onDownload: (SoldFormat) -> Unit) {
    WayCard(Icons.Rounded.Verified, str("support_owned_title"), str("support_owned_sub")) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            files.forEach { file ->
                val name = str(if (file.isOriginal) "support_format_original" else "support_format_standard")
                Column {
                    WayButton(
                        listOf(name, file.description, if (file.bytes > 0) "%.1f MB".format(file.bytes / 1_000_000.0) else "").filter { it.isNotBlank() }.joinToString(" · "),
                        { onDownload(file) }, Icons.Rounded.Download, busy = preparing == file.label, enabled = preparing == null,
                    )
                    Text(
                        str(if (file.isOriginal) "support_format_original_sub" else "support_format_standard_sub"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
            if (preparing != null) Text(str("support_preparing"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ListedTracks(tracks: List<ListedTrack>, onTrack: (ListedTrack) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        tracks.forEachIndexed { index, track ->
            Surface(onClick = { onTrack(track) }, shape = rowShape(index, tracks.lastIndex), color = scheme.surfaceContainerHighest, contentColor = scheme.onSurface, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    WayPicture(Icons.Rounded.MusicNote, track.artwork, 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    track.price?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant) }
                }
            }
        }
    }
}

/** Asks for what was bought; gives a way to open the list, or null while there is nothing in it. */
@Composable
internal fun rememberPurchases(vm: PlayerViewModel): Pair<Int, () -> Unit>? {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(vm.currentUserId) {
        vm.trackSupport.useAccount(vm.currentUserId)
        if (vm.currentUserId > 0L) vm.trackSupport.loadPurchases()
    }
    val bought = vm.trackSupport.purchases
    if (bought.isEmpty()) return null
    LaunchedEffect(open) { if (open) vm.trackSupport.loadIdeas() }
    if (open) PurchasesDialog(bought, vm.trackSupport.ideas, onTrack = { open = false; vm.navigateToTrackDetails(it.id, 0) }, onClose = { open = false })
    return bought.size to { open = true }
}

/** The tracks bought on SoundCloud. Each opens its page, where the files are. [ideas] only shows here, to those who already buy. */
@Composable
internal fun PurchasesDialog(tracks: List<ListedTrack>, ideas: List<ListedTrack>, onTrack: (ListedTrack) -> Unit, onClose: () -> Unit) {
    HonoursDialog(str("purchases_title"), onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ListedTracks(tracks, onTrack)
            if (ideas.isNotEmpty()) {
                Text(str("purchases_ideas"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
                ListedTracks(ideas, onTrack)
            }
        }
    }
}

@Composable
internal fun ArtistSalesShelf(name: String, sold: List<ListedTrack>, modifier: Modifier, onTrack: (ListedTrack) -> Unit, onAll: () -> Unit, title: @Composable (String, (() -> Unit)?) -> Unit) {
    Column {
        title(name, if (sold.size > 3) onAll else null)
        Column(modifier) { ListedTracks(sold.take(3), onTrack) }
    }
}

/** What an artist sells, on their page: a few lines, and the rest in a window. Nothing at all for the others. */
@Composable
internal fun ArtistSales(vm: PlayerViewModel, artistId: Long, modifier: Modifier, title: @Composable (String, (() -> Unit)?) -> Unit) {
    val context = LocalContext.current
    val shown = remember { PlayerPreferences(context) }.getPanelSupportShown()
    LaunchedEffect(artistId, shown) { if (shown) vm.trackSupport.loadCatalogue(artistId) }
    val sold = vm.trackSupport.soldBy(artistId)
    if (!shown || sold.isEmpty()) return
    var all by remember(artistId) { mutableStateOf(false) }
    val name = str(if (artistId == vm.currentUserId) "sales_mine" else "sales_title")
    val open = { track: ListedTrack -> all = false; vm.navigateToTrackDetails(track.id, 0) }
    ArtistSalesShelf(name, sold, modifier, open, { all = true }, title)
    if (all) HonoursDialog(name, { all = false }) { Column(Modifier.verticalScroll(rememberScrollState())) { ListedTracks(sold, open) } }
}

@Composable
private fun typeName(type: String): String? = when (type) {
    "DIGITAL", "VINYL", "CD", "CASSETTE", "APPAREL", "SAMPLE_PACK", "SUBSCRIPTION", "LIVE_EVENT", "LIVE_STREAM" -> str("storefront_type_" + type.lowercase())
    else -> null
}

private fun typeIcon(type: String?): ImageVector = when (type) {
    "DIGITAL" -> Icons.Rounded.MusicNote
    "VINYL", "CD", "CASSETTE" -> Icons.Rounded.Album
    "APPAREL" -> Icons.Rounded.Checkroom
    "SAMPLE_PACK" -> Icons.Rounded.GraphicEq
    "SUBSCRIPTION" -> Icons.Rounded.CardMembership
    "LIVE_EVENT" -> Icons.Rounded.ConfirmationNumber
    "LIVE_STREAM" -> Icons.Rounded.Videocam
    else -> Icons.Rounded.Link
}
