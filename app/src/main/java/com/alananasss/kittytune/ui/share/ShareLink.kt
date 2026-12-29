@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.share

import com.alananasss.kittytune.data.AccountBlocks
import com.alananasss.kittytune.data.followed
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.BlockManager
import com.alananasss.kittytune.data.DownloadManager
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SoundCloudTelemetryTracker
import com.alananasss.kittytune.data.sharing.ShareLinks
import com.alananasss.kittytune.domain.Playlist
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.domain.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sharing a SoundCloud track, playlist or profile. The link is made the way Settings › Sharing says:
 * shortened to on.soundcloud.com, with a sharing id so whoever opens it sees who sent it, and with
 * the "Listen to … on #SoundCloud" text, like the official app. Share goes straight to the system
 * share sheet and Copy straight to the clipboard; "Ask each time" shows those choices first.
 */
object ShareLink {
    /** The item whose choices are being asked for (only with "ask each time"), and whether it is a copy. */
    var pending by mutableStateOf<ShareLinks.Shareable?>(null)
        private set
    internal var pendingIsCopy by mutableStateOf(false)
        private set

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("share_links", Context.MODE_PRIVATE)
    private val reportScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun shorten(context: Context) = prefs(context).getBoolean("shorten", false)
    fun attachName(context: Context) = prefs(context).getBoolean("attach_name", false)
    /** On by default, as the app always puts its text in front of a shared link. */
    fun withText(context: Context) = prefs(context).getBoolean("with_text", true)
    fun askEachTime(context: Context) = prefs(context).getBoolean("ask_each_time", false)
    fun setShorten(context: Context, value: Boolean) = prefs(context).edit().putBoolean("shorten", value).apply()
    fun setAttachName(context: Context, value: Boolean) = prefs(context).edit().putBoolean("attach_name", value).apply()
    fun setWithText(context: Context, value: Boolean) = prefs(context).edit().putBoolean("with_text", value).apply()
    fun setAskEachTime(context: Context, value: Boolean) = prefs(context).edit().putBoolean("ask_each_time", value).apply()

    /**
     * Shares (or with [copy], copies) [item]; anything that is not a SoundCloud item goes out as
     * [fallbackUrl] unchanged.
     */
    fun request(context: Context, item: ShareLinks.Shareable?, fallbackUrl: String?, copy: Boolean = false) {
        val app = context.applicationContext
        if (item == null) {
            val url = fallbackUrl?.takeIf { it.isNotBlank() } ?: return
            if (copy) copyToClipboard(app, url, asAsked = true) else openShareSheet(context, url)
            return
        }
        if (askEachTime(app)) {
            pendingIsCopy = copy
            pending = item
            return
        }
        scope.launch { deliver(context, item, shorten(app), attachName(app), withText(app), copy) }
    }

    fun track(context: Context, track: Track) =
        request(context, shareableOf(track), track.permalinkUrl ?: "https://soundcloud.com/tracks/${track.id}")

    fun playlist(context: Context, playlist: Playlist) =
        request(context, shareableOf(playlist), playlist.permalinkUrl)

    fun dismiss() {
        pending = null
    }

    fun shareableOf(track: Track): ShareLinks.Shareable? {
        val url = track.permalinkUrl?.takeIf { ShareLinks.isSoundCloudLink(it) } ?: return null
        if (track.id <= 0) return null
        return ShareLinks.Shareable(
            ShareLinks.Kind.TRACK, track.id, url, track.user?.numericId, track.secretToken,
            title = track.title, artist = track.user?.username,
        )
    }

    fun shareableOf(playlist: Playlist): ShareLinks.Shareable? {
        val url = playlist.permalinkUrl?.takeIf { ShareLinks.isSoundCloudLink(it) } ?: return null
        if (playlist.id <= 0) return null
        return ShareLinks.Shareable(
            ShareLinks.Kind.PLAYLIST, playlist.id, url, playlist.user?.numericId, playlist.secretToken,
            title = playlist.title, artist = playlist.user?.username, isAlbum = playlist.isAlbum,
        )
    }

    fun shareableOf(user: User, link: String? = user.permalinkUrl): ShareLinks.Shareable? {
        val url = link?.takeIf { ShareLinks.isSoundCloudLink(it) } ?: return null
        val id = user.numericId.takeIf { it > 0 } ?: return null
        return ShareLinks.Shareable(ShareLinks.Kind.USER, id, url, id, title = user.username)
    }

    fun shareableOfPlaylist(
        id: Long, url: String, ownerId: Long?, secretToken: String?, title: String? = null, artist: String? = null,
    ): ShareLinks.Shareable? =
        if (id > 0 && ShareLinks.isSoundCloudLink(url)) {
            ShareLinks.Shareable(ShareLinks.Kind.PLAYLIST, id, url, ownerId, secretToken, title = title, artist = artist)
        } else null

    internal suspend fun deliver(
        context: Context,
        item: ShareLinks.Shareable,
        shorten: Boolean,
        attachName: Boolean,
        withText: Boolean,
        copy: Boolean,
    ) {
        val app = context.applicationContext
        val (link, asAsked) = linkFor(app, item, shorten, attachName, if (copy) "clipboard" else null)
        val text = if (withText) shareText(app, item, link) else link
        if (copy) {
            copyToClipboard(app, text, asAsked)
        } else {
            if (!asAsked) Toast.makeText(app, R.string.share_link_short_failed, Toast.LENGTH_SHORT).show()
            openShareSheet(context, text, subject = item.title)
        }
    }

    private fun copyToClipboard(app: Context, text: String, asAsked: Boolean) {
        val clipboard = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("SoundCloud", text))
        // Android 13+ shows its own clipboard confirmation.
        if (!asAsked || android.os.Build.VERSION.SDK_INT < 33) {
            Toast.makeText(app, if (asAsked) R.string.share_link_copied else R.string.share_link_short_failed, Toast.LENGTH_SHORT).show()
        }
    }

    /** The app's share text (ShareTextBuilder): "Listen to <title> by <artist> on #SoundCloud" and the link. */
    internal fun shareText(context: Context, item: ShareLinks.Shareable, link: String): String {
        val title = item.title?.takeIf { it.isNotBlank() } ?: return link
        val artist = item.artist?.takeIf { it.isNotBlank() }
        val line = when (item.kind) {
            ShareLinks.Kind.TRACK ->
                if (artist != null) context.getString(R.string.share_text_track_by, title, artist)
                else context.getString(R.string.share_text_track, title)
            ShareLinks.Kind.PLAYLIST -> when {
                artist == null -> context.getString(R.string.share_text_track, title)
                item.isAlbum -> context.getString(R.string.share_text_album_by, title, artist)
                else -> context.getString(R.string.share_text_playlist_by, title, artist)
            }
            ShareLinks.Kind.USER -> context.getString(R.string.share_text_profile, title)
        }
        return "$line\n$link"
    }

    internal fun openShareSheet(context: Context, text: String, subject: String? = null) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (!subject.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.share_subject_soundcloud, subject))
        }
        context.startActivity(Intent.createChooser(send, context.getString(R.string.share_via)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    /**
     * The link for [item] with the given choices; the second value is false when the short link
     * could not be made and the long one is returned instead. A sharing id is only added when the
     * share can be reported for the signed-in user; the report runs alongside the shortening.
     */
    internal suspend fun linkFor(
        context: Context,
        item: ShareLinks.Shareable,
        shorten: Boolean,
        attachName: Boolean,
        referrer: String?,
    ): Pair<String, Boolean> {
        val tokens = TokenManager(context)
        val signedIn = !tokens.isGuestMode() && !tokens.getAccessToken().isNullOrBlank()
        val me = PlayerPreferences(context).getCachedUserId().takeIf { it > 0 }
        val withName = attachName && signedIn && me != null
        val built = ShareLinks.build(item, me, withSharingId = withName, referrer = referrer)
        if (withName && built.sharingId != null) {
            val target = referrer ?: "other"
            reportScope.launch { SoundCloudTelemetryTracker.reportShare(context, item.urn, built.sharingId, target) }
        }
        if (!shorten) return (if (withName) built.longUrl else ShareLinks.plain(item)) to true
        return try {
            ShareLinks.shorten(built.longUrl, utmSource = referrer ?: "other", authenticated = withName) to true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            built.longUrl to false
        }
    }
}

/** The choices dialog, shown only when "ask each time" is on. */
@Composable
fun ShareLinkDialogHost() {
    val item = ShareLink.pending ?: return
    ShareLinkDialog(item, ShareLink.pendingIsCopy)
}

@Composable
private fun ShareLinkDialog(item: ShareLinks.Shareable, copyFirst: Boolean) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    var shorten by remember(item) { mutableStateOf(ShareLink.shorten(app)) }
    var attachName by remember(item) { mutableStateOf(ShareLink.attachName(app)) }
    var withText by remember(item) { mutableStateOf(ShareLink.withText(app)) }
    var busy by remember(item) { mutableStateOf(false) }
    val signedIn = remember { !TokenManager(app).isGuestMode() }
    val me = remember { PlayerPreferences(app).getCachedUserId().takeIf { it > 0 } }
    val username = remember { PlayerPreferences(app).getCachedUsername() }
    val preview = when {
        shorten -> "https://on.soundcloud.com/…"
        attachName && signedIn -> ShareLinks.build(item, me, withSharingId = false).longUrl + "&si=…"
        else -> ShareLinks.plain(item)
    }

    fun go(copy: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            ShareLink.deliver(context, item, shorten, attachName, withText, copy)
            busy = false
            ShareLink.dismiss()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) ShareLink.dismiss() },
        icon = { Icon(Icons.Rounded.Link, contentDescription = null) },
        title = {
            Text(
                stringResource(
                    when (item.kind) {
                        ShareLinks.Kind.TRACK -> R.string.share_link_title_track
                        ShareLinks.Kind.PLAYLIST -> R.string.share_link_title_playlist
                        ShareLinks.Kind.USER -> R.string.share_link_title_profile
                    }
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        preview,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                OptionRow(
                    title = stringResource(R.string.share_link_shorten),
                    description = stringResource(R.string.share_link_shorten_desc),
                    checked = shorten,
                    enabled = !busy,
                    onChange = { shorten = it },
                )
                OptionRow(
                    title = stringResource(R.string.share_link_attach_name),
                    description = if (signedIn) {
                        stringResource(R.string.share_link_attach_name_desc, username ?: stringResource(R.string.me_artist))
                    } else {
                        stringResource(R.string.share_link_attach_name_guest)
                    },
                    checked = attachName && signedIn,
                    enabled = signedIn && !busy,
                    onChange = { attachName = it },
                )
                OptionRow(
                    title = stringResource(R.string.share_link_with_text),
                    description = stringResource(R.string.share_link_with_text_desc),
                    checked = withText,
                    enabled = !busy,
                    onChange = { withText = it },
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (busy) LoadingIndicator(Modifier.size(32.dp))
                if (copyFirst) {
                    Button(onClick = { go(copy = true) }, enabled = !busy, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.share_link_copy))
                    }
                } else {
                    OutlinedButton(onClick = { go(copy = true) }, enabled = !busy, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.share_link_copy))
                    }
                    Button(onClick = { go(copy = false) }, enabled = !busy, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.btn_share))
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { ShareLink.dismiss() }, enabled = !busy, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.btn_cancel))
            }
        },
    )
}

@Composable
private fun OptionRow(title: String, description: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/**
 * "<someone> shared this track with you", shown when a link that carries a sharing id (`si`) is
 * opened. The official app looks the id up with `sharer-id/identify-sharer` and shows the sharer,
 * with a Follow button, on the track or playlist page (SharerController, shared_by_item); here it is
 * a card at the top of the screen, since a link can land on the player, a playlist or a profile.
 */
object SharedByNotice {
    data class Notice(
        val sharer: User,
        val kind: ShareLinks.Kind,
        val byOwner: Boolean,
        val alreadyFollowing: Boolean,
    )

    var current by mutableStateOf<Notice?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun announce(url: String, kind: ShareLinks.Kind) {
        val sharingId = ShareLinks.sharingIdOf(url) ?: return
        val byOwner = ShareLinks.sharedByOwner(url)
        scope.launch {
            val sharer = ShareLinks.identifySharer(sharingId) ?: return@launch
            val sharerId = sharer.numericId
            val app = KittyTuneApp.instance
            val me = PlayerPreferences(app).getCachedUserId()
            if (sharerId == me || BlockManager.isArtistBlocked(sharerId) || AccountBlocks.isBlocked(sharerId)) return@launch
            val following = !TokenManager(app).isGuestMode() &&
                withContext(Dispatchers.IO) { runCatching { DownloadManager.isArtistSaved(sharerId) }.getOrDefault(false) }
            current = Notice(sharer, kind, byOwner, following)
        }
    }

    fun dismiss() {
        current = null
    }

    internal fun follow(notice: Notice, onDone: (Boolean) -> Unit) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val response = RetrofitClient.create().followUser(notice.sharer.numericId)
                    val followed = response.followed(notice.sharer.username)
                    if (followed) {
                        DownloadManager.saveArtist(notice.sharer)
                        DownloadManager.refreshFollowings()
                    }
                    followed
                }.getOrDefault(false)
            }
            if (ok && current == notice) current = notice.copy(alreadyFollowing = true)
            onDone(ok)
        }
    }
}

@Composable
fun SharedByNoticeHost(onOpenProfile: (Long) -> Unit, modifier: Modifier = Modifier) {
    val notice = SharedByNotice.current
    var lastShown by remember { mutableStateOf<SharedByNotice.Notice?>(null) }
    if (notice != null) lastShown = notice
    val shown = notice ?: lastShown
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = modifier,
    ) {
        if (shown != null) SharedByCard(shown, onOpenProfile)
    }
}

@Composable
private fun SharedByCard(notice: SharedByNotice.Notice, onOpenProfile: (Long) -> Unit) {
    val context = LocalContext.current
    var following by remember(notice) { mutableStateOf(notice.alreadyFollowing) }
    var busy by remember(notice) { mutableStateOf(false) }
    val signedIn = remember { !TokenManager(context.applicationContext).isGuestMode() }
    val message = stringResource(
        when (notice.kind) {
            ShareLinks.Kind.TRACK -> if (notice.byOwner) R.string.shared_by_creator_track else R.string.shared_by_friend_track
            ShareLinks.Kind.PLAYLIST -> if (notice.byOwner) R.string.shared_by_creator_playlist else R.string.shared_by_friend_playlist
            ShareLinks.Kind.USER -> R.string.shared_by_friend_profile
        }
    )
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        ) {
            AsyncImage(
                model = notice.sharer.avatarUrl,
                contentDescription = notice.sharer.username,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable {
                    SharedByNotice.dismiss()
                    onOpenProfile(notice.sharer.numericId)
                },
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    notice.sharer.username ?: "",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (signedIn) {
                if (following) {
                    FilledTonalButton(onClick = {}, enabled = false, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.shared_by_following))
                    }
                } else {
                    Button(
                        onClick = {
                            busy = true
                            SharedByNotice.follow(notice) { ok ->
                                busy = false
                                if (ok) following = true
                                else Toast.makeText(context, R.string.shared_by_follow_failed, Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = !busy,
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(stringResource(R.string.shared_by_follow)) }
                }
            }
            IconButton(onClick = { SharedByNotice.dismiss() }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.btn_close))
            }
        }
    }
}
