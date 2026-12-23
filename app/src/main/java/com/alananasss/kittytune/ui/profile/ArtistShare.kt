@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.alananasss.kittytune.ui.profile

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import com.alananasss.kittytune.R
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.domain.getHighResAvatarUrl
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.messages.MessageShare
import com.alananasss.kittytune.ui.messages.ShareInMessage
import com.alananasss.kittytune.ui.share.QrCoverRenderer
import com.alananasss.kittytune.ui.share.ShareCardExport
import com.alananasss.kittytune.utils.LocaleUtils
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.rememberDynamicColorScheme
import com.materialkolor.scheme.DynamicScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat

internal class ArtistShareCard(
    val name: String,
    val verified: Boolean,
    val facts: List<String>,
    val avatarUrl: String?,
    val link: String,
    /** Set for SoundCloud profiles: "Copy link" then offers the short link and "show it's me". */
    val shareable: com.alananasss.kittytune.data.sharing.ShareLinks.Shareable? = null,
)

internal object ArtistShare {
    suspend fun fetchAvatar(url: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (url == null) return@withContext null
        runCatching {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0")
            connection.inputStream.use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
}

private enum class CardLook(val labelRes: Int) {
    TONAL(R.string.artist_share_look_tonal),
    DARK(R.string.artist_share_look_dark),
    VIVID(R.string.artist_share_look_vivid),
}

private val CARD_WIDTH = 360.dp
private val CARD_HEIGHT = 480.dp

@Composable
internal fun ArtistShareDialog(
    card: ArtistShareCard,
    onDismiss: () -> Unit,
    canMessage: Boolean = false,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val isTablet = rememberWindowSizeInfo().isTablet
    var avatarBmp by remember(card) { mutableStateOf<Bitmap?>(null) }
    var qrBmp by remember(card) { mutableStateOf<ImageBitmap?>(null) }
    var seed by remember(card) { mutableStateOf<Color?>(null) }
    var look by remember { mutableStateOf(CardLook.TONAL) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cardLayer = rememberGraphicsLayer()

    LaunchedEffect(card) {
        withContext(Dispatchers.IO) {
            val bmp = ArtistShare.fetchAvatar(card.avatarUrl)
            avatarBmp = bmp
            if (bmp != null) {
                val p = Palette.from(bmp).generate()
                val argb = p.getVibrantColor(p.getDominantColor(0))
                if (argb != 0) seed = Color(argb)
            }
            qrBmp = QrCoverRenderer.render(content = card.link, cover = null, sizePx = 720)?.asImageBitmap()
        }
        ShareCardExport.clearOlderThan(context, keep = null)
    }

    val avatarImage = remember(avatarBmp) { avatarBmp?.asImageBitmap() }
    val app = MaterialTheme.colorScheme
    val light = cardScheme(seed ?: app.primary, dark = false, vivid = false)
    val dark = cardScheme(seed ?: app.primary, dark = true, vivid = false)
    val vivid = cardScheme(seed ?: app.primary, dark = true, vivid = true)
    val scheme = when (look) {
        CardLook.TONAL -> light
        CardLook.DARK -> dark
        CardLook.VIVID -> vivid
    }
    val typography = MaterialTheme.typography

    val shareTitle = stringResource(R.string.artist_share_title)
    val savedMsg = stringResource(R.string.artist_share_saved)
    val linkCopiedMsg = stringResource(R.string.artist_link_copied)
    val genericArtistLabel = stringResource(R.string.generic_artist)
    val shareVia = stringResource(R.string.share_via)

    val previewScale = if (isTablet) 0.78f else 0.70f

    val previewBox: @Composable () -> Unit = {
        Box(
            Modifier
                .width(CARD_WIDTH * previewScale)
                .height(CARD_HEIGHT * previewScale)
                .clip(RoundedCornerShape(26.dp)),
        ) {
            Box(
                Modifier
                    .requiredSize(CARD_WIDTH, CARD_HEIGHT)
                    .align(Alignment.Center)
                    .graphicsLayer { scaleX = previewScale; scaleY = previewScale }
                    .drawWithContent {
                        cardLayer.record {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(cardLayer)
                    },
            ) {
                ArtistCard(card, avatarImage, qrBmp, scheme, look == CardLook.VIVID, typography)
            }
            if (avatarBmp == null && card.avatarUrl != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingIndicator()
                }
            }
        }
    }

    val controlsPanel: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.artist_share_look),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = app.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(CardLook.TONAL to light, CardLook.DARK to dark, CardLook.VIVID to vivid).forEach { (l, s) ->
                    val selected = look == l
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) app.secondaryContainer else Color.Transparent)
                            .clickable(onClick = hapticAction(HapticKind.LIGHT) { look = l })
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .clip(MaterialShapes.Cookie9Sided.toShape())
                                .background(if (l == CardLook.VIVID) s.primaryContainer else s.surfaceContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(18.dp).clip(CircleShape).background(s.primary), contentAlignment = Alignment.Center) {
                                if (selected) Icon(Icons.Rounded.Check, null, tint = s.onPrimary, modifier = Modifier.size(12.dp))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(l.labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) app.onSecondaryContainer else app.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = hapticAction(HapticKind.UI) {
                    if (busy) return@hapticAction
                    busy = true
                    scope.launch {
                        val uri = ShareCardExport.writeCard(context, cardLayer, card.link.hashCode().toLong())
                        busy = false
                        if (uri != null) {
                            ShareCardExport.share(context, uri, card.link, shareVia)
                            onDismiss()
                        }
                    }
                },
                enabled = !busy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.share_card_send), maxLines = 1)
            }
            FilledTonalButton(
                onClick = hapticAction(HapticKind.CONFIRM) {
                    if (busy) return@hapticAction
                    busy = true
                    scope.launch {
                        val ok = runCatching {
                            val bmp = cardLayer.toImageBitmap().asAndroidBitmap()
                            val safe = card.name.replace(Regex("""[\\/:*?"<>|]"""), "").trim().ifBlank { "KittyTune" }
                            saveBitmapToPictures(context, bmp, "$safe.png")
                        }.getOrDefault(false)
                        busy = false
                        if (ok) Toaster.show(savedMsg) else Toaster.show(context.getString(R.string.cover_save_error))
                    }
                },
                enabled = !busy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.share_card_save_image), maxLines = 1)
            }
            OutlinedButton(
                onClick = hapticAction(HapticKind.CONFIRM) {
                    val shareable = card.shareable
                    if (shareable != null) {
                        onDismiss()
                        com.alananasss.kittytune.ui.share.ShareLink.request(context, shareable, card.link, copy = true)
                    } else {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("url", card.link)))
                            Toaster.show(linkCopiedMsg)
                        }
                    }
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Icon(Icons.Rounded.Link, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.artist_share_copy_link), maxLines = 1)
            }
            if (canMessage && card.link.contains("soundcloud.com")) {
                OutlinedButton(
                    onClick = hapticAction(HapticKind.UI) {
                        onDismiss()
                        MessageShare.open(
                            ShareInMessage(
                                title = card.name,
                                subtitle = genericArtistLabel,
                                artworkUrl = card.avatarUrl,
                                link = card.link,
                                roundArtwork = true,
                                shareable = card.shareable,
                            )
                        )
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.messages_send_in_message), maxLines = 1)
                }
            }
        }
    }

    if (isTablet) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(shareTitle, fontWeight = FontWeight.Black) },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Top) {
                    previewBox()
                    controlsPanel(Modifier.width(260.dp))
                }
            },
            confirmButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) {
                    Text(stringResource(R.string.btn_close))
                }
            },
        )
    } else {
        KittyModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(shareTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(14.dp))
                previewBox()
                Spacer(Modifier.height(18.dp))
                controlsPanel(Modifier.fillMaxWidth())
            }
        }
    }
}

private suspend fun saveBitmapToPictures(context: Context, bitmap: Bitmap, fileName: String): Boolean =
    withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/KittyTune")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return@withContext false
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            true
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "KittyTune")
            dir.mkdirs()
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        }
    }

internal suspend fun saveCardForSharing(context: Context, bitmap: Bitmap): File? = withContext(Dispatchers.IO) {
    runCatching {
        val dir = File(context.cacheDir, "share_cards").apply { mkdirs() }
        val file = File(dir, "kittytune_card.png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        file
    }.getOrNull()
}

@Composable
private fun cardScheme(seed: Color, dark: Boolean, vivid: Boolean): ColorScheme = rememberDynamicColorScheme(
    seedColor = seed,
    isDark = dark,
    isAmoled = false,
    style = if (vivid) PaletteStyle.Vibrant else PaletteStyle.TonalSpot,
    specVersion = ColorSpec.SpecVersion.SPEC_2025,
    platform = DynamicScheme.Platform.PHONE,
)

@Composable
private fun ArtistCard(
    card: ArtistShareCard,
    avatar: ImageBitmap?,
    qr: ImageBitmap?,
    scheme: ColorScheme,
    vivid: Boolean,
    typography: Typography,
) {
    MaterialTheme(colorScheme = scheme, typography = typography) {
        val bg = if (vivid) scheme.primaryContainer else scheme.surfaceContainer
        val on = if (vivid) scheme.onPrimaryContainer else scheme.onSurface
        val onVariant = if (vivid) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant
        val shapeA = if (vivid) scheme.primary.copy(alpha = 0.35f) else scheme.primaryContainer
        val shapeB = if (vivid) scheme.tertiary.copy(alpha = 0.4f) else scheme.tertiaryContainer
        Box(Modifier.size(CARD_WIDTH, CARD_HEIGHT).background(bg)) {
            Box(Modifier.offset(x = 170.dp, y = (-70).dp).size(280.dp).rotate(14f).clip(MaterialShapes.Sunny.toShape()).background(shapeA))
            Box(Modifier.offset(x = (-90).dp, y = 330.dp).size(200.dp).rotate(-10f).clip(MaterialShapes.Cookie12Sided.toShape()).background(shapeB))
            Column(Modifier.fillMaxSize().padding(26.dp)) {
                val cookie = MaterialShapes.Cookie9Sided.toShape()
                Box(Modifier.size(132.dp).clip(cookie).background(bg), contentAlignment = Alignment.Center) {
                    if (avatar != null) {
                        Image(avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.size(118.dp).clip(cookie))
                    } else {
                        Box(Modifier.size(118.dp).clip(cookie).background(scheme.secondaryContainer))
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.generic_artist).uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                        color = if (vivid) on else scheme.primary,
                    )
                    if (card.verified) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Rounded.Verified, null, tint = if (vivid) on else scheme.primary, modifier = Modifier.size(16.dp))
                    }
                }
                Text(
                    text = card.name,
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp, lineHeight = 34.sp),
                    color = on,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    card.facts.take(2).forEach { fact ->
                        Text(
                            text = fact,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = on,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (vivid) scheme.onPrimaryContainer.copy(alpha = 0.12f) else scheme.surfaceContainerHighest)
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(84.dp).clip(RoundedCornerShape(22.dp)).background(Color.White).padding(6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (qr != null) Image(qr, null, modifier = Modifier.fillMaxSize())
                        if (qr != null && avatar != null) {
                            Image(
                                avatar,
                                null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(12.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(Color.White),
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.artist_share_listen_on), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, color = on)
                        Text(
                            text = card.link.removePrefix("https://").removePrefix("www."),
                            style = MaterialTheme.typography.bodySmall,
                            color = onVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("KittyTune", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = onVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun rememberArtistShareCard(user: User, profileViewModel: ProfileViewModel): ArtistShareCard {
    val profile = rememberCheckedArtistProfile(user, profileViewModel)
    val context = LocalContext.current
    val locale = remember(context) { LocaleUtils.getLocale(context) }
    val facts = listOfNotNull(
        profile?.monthlyListeners?.let { stringResource(R.string.artist_monthly_listeners, it) },
        user.followersCount.takeIf { it > 0 && !profileViewModel.isSpotifyProfile }?.let {
            "${NumberFormat.getIntegerInstance(locale).format(it)} ${stringResource(R.string.profile_followers)}"
        },
        user.trackCount.takeIf { it > 0 && !profileViewModel.isSpotifyProfile }?.let {
            pluralStringResource(R.plurals.playlist_num_tracks, it, it)
        },
        listOfNotNull(user.city, user.countryCode).filter { it.isNotBlank() }.joinToString(", ").takeIf { it.isNotBlank() },
    )
    val portrait = user.avatarUrl?.takeIf { !it.isDefaultAvatar() }?.getHighResAvatarUrl() ?: profile?.avatarUrl
    val link = when {
        profileViewModel.isVkProfile -> profileViewModel.vkPageUrl ?: user.permalinkUrl ?: "https://vk.com/id${user.id}"
        user.permalinkUrl != null -> user.permalinkUrl
        profileViewModel.isSpotifyProfile -> "https://open.spotify.com/artist/${user.permalink}"
        else -> "https://soundcloud.com/${user.permalink ?: user.username?.replace(" ", "")?.lowercase() ?: "user"}"
    }
    return ArtistShareCard(
        name = user.username ?: stringResource(R.string.unknown_artist),
        verified = user.verified || profile?.isVerified == true,
        facts = facts,
        avatarUrl = portrait,
        link = link,
        shareable = if (profileViewModel.isVkProfile || profileViewModel.isSpotifyProfile) null
        else com.alananasss.kittytune.ui.share.ShareLink.shareableOf(user, link),
    )
}
