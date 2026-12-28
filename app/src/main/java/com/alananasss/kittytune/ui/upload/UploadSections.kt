@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.alananasss.kittytune.ui.upload

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Copyright
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explicit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RssFeed
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.studio.StudioPlan
import com.alananasss.kittytune.data.upload.CommerceOption
import com.alananasss.kittytune.data.upload.GeoBlockingMode
import com.alananasss.kittytune.data.upload.MAX_CAPTION
import com.alananasss.kittytune.data.upload.MAX_DESCRIPTION
import com.alananasss.kittytune.data.upload.MAX_TAGS
import com.alananasss.kittytune.data.upload.TrackLicense
import com.alananasss.kittytune.data.upload.TrackPrivacy
import com.alananasss.kittytune.data.upload.getGenreStringKey
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.studio.StudioBadge
import com.alananasss.kittytune.ui.studio.StudioBlock
import com.alananasss.kittytune.ui.studio.StudioChip
import com.alananasss.kittytune.ui.studio.StudioGroup
import com.alananasss.kittytune.ui.studio.StudioSectionTitle
import com.alananasss.kittytune.ui.studio.StudioSwitch
import com.alananasss.kittytune.ui.studio.creditsLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The dialogs the sections open; one at a time. */
internal enum class UploadDialog { GENRE, STOREFRONT, COUNTRIES, DATE, TIME, RELEASE_DATE, AMPLIFY, DISCARD }

@Composable
internal fun genreLabel(genre: String): String = getGenreStringKey(genre)?.let { str(it) } ?: genre

/** Says why an option cannot be touched. */
private fun proBadge(locked: Boolean): (@Composable () -> Unit)? = if (locked) { { StudioBadge("ARTIST PRO", Modifier.padding(top = 8.dp)) } } else null

// ── What the track is ────────────────────────────────────────────────────────────────────────────

@Composable
internal fun InfoSection(viewModel: UploadViewModel, open: (UploadDialog) -> Unit) {
    val prefix = "soundcloud.com/${viewModel.userPermalink.ifBlank { "you" }}/"
    StudioGroup(
        listOf(
            { shape -> UploadField(shape, viewModel.title, viewModel::onTitleChanged, str("upload_field_title"), error = if (viewModel.title.isBlank()) str("upload_field_required") else null) },
            { shape -> UploadField(shape, viewModel.artist, { viewModel.artist = it }, str("upload_field_artist"), helper = str("upload_field_hint_artist"), error = if (viewModel.artist.isBlank()) str("upload_field_required") else null) },
            { shape ->
                UploadField(
                    shape, viewModel.permalink, viewModel::onPermalinkChanged, str("upload_field_permalink"),
                    error = when {
                        !viewModel.isPermalinkValid -> str("upload_field_permalink_invalid")
                        viewModel.account.linkTaken -> str("upload_field_permalink_taken")
                        else -> null
                    },
                    transformation = PermaLinkVisualTransformation(prefix, MaterialTheme.colorScheme.onSurfaceVariant),
                )
            },
        ),
    )

    StudioSectionTitle(str("upload_section_discovery"), Icons.Rounded.Tag, 1, str("upload_section_discovery_desc"))
    StudioGroup(
        listOf(
            { shape -> GenreBlock(shape, viewModel) { open(UploadDialog.GENRE) } },
            { shape -> TagsField(shape, viewModel) },
            { shape -> UploadField(shape, viewModel.description, { viewModel.description = it }, str("upload_field_description"), placeholder = str("upload_field_description_hint"), limit = MAX_DESCRIPTION, minLines = 4, maxLines = 12) },
            { shape -> UploadField(shape, viewModel.caption, { viewModel.caption = it }, str("upload_field_caption"), placeholder = str("upload_field_caption_hint"), helper = str("upload_field_caption_helper"), limit = MAX_CAPTION, maxLines = 3) },
        ),
    )

    StudioSectionTitle(str("upload_visibility_title"), Icons.Rounded.Visibility, 2)
    Visibility(viewModel)

    StudioSectionTitle(str("upload_schedule_section_title"), Icons.Rounded.Schedule, 3)
    ScheduleBlocks(viewModel, open)

    // A track that is up already is amplified from the Artist Studio.
    if (!viewModel.isEditMode) {
        StudioSectionTitle(str("amplify_what_title"), Icons.Rounded.Campaign, 0)
        AmplifyBlock(viewModel) { open(UploadDialog.AMPLIFY) }
    }
}

@Composable
private fun GenreBlock(shape: Shape, viewModel: UploadViewModel, onMore: () -> Unit) {
    StudioBlock(shape, onClick = hapticAction(HapticKind.UI, onMore)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(str("upload_field_genre"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(viewModel.genre.ifBlank { null }?.let { genreLabel(it) } ?: str("upload_field_genre_pick"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            }
            if (viewModel.genre.isNotBlank()) {
                IconButton(onClick = hapticAction(HapticKind.UI) { viewModel.genre = "" }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Close, str("upload_genre_clear")) }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QUICK_GENRES.forEach { genre -> StudioChip(viewModel.genre == genre, genreLabel(genre)) { viewModel.genre = if (viewModel.genre == genre) "" else genre } }
        }
    }
}

private val QUICK_GENRES = listOf("Hip-hop & Rap", "Electronic", "Pop", "R&B & Soul", "House", "Rock", "Trap", "Ambient")

@Composable
private fun TagsField(shape: Shape, viewModel: UploadViewModel) {
    val full = viewModel.tags.size >= MAX_TAGS
    UploadField(
        shape, viewModel.tagInput,
        // A comma ends a tag, like the return key.
        { typed -> if (typed.endsWith(",")) viewModel.addTag(typed.dropLast(1)) else viewModel.tagInput = typed },
        str("upload_field_tags"),
        placeholder = str("upload_add_tag_hint"),
        helper = "${viewModel.tags.size}/$MAX_TAGS",
        error = if (full && viewModel.tagInput.isNotBlank()) str("upload_tags_full") else null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { viewModel.addTag(viewModel.tagInput) }),
        below = if (viewModel.tags.isEmpty()) null else {
            {
                FlowRow(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    viewModel.tags.forEach { tag ->
                        InputChip(selected = true, onClick = hapticAction(HapticKind.UI) { viewModel.removeTag(tag) }, label = { Text("#$tag") }, trailingIcon = { Icon(Icons.Rounded.Close, null, modifier = Modifier.size(16.dp)) }, shape = CircleShape)
                    }
                }
            }
        },
    )
}

@Composable
private fun Visibility(viewModel: UploadViewModel) {
    StudioGroup(
        TrackPrivacy.entries.map { choice ->
            { shape ->
                UploadChoice(
                    shape, selected = viewModel.privacy == choice && !viewModel.isSchedulingEnabled,
                    title = when (choice) {
                        TrackPrivacy.PUBLIC -> str("upload_visibility_public")
                        TrackPrivacy.PRIVATE_FOLLOWS -> str("upload_visibility_followers")
                        TrackPrivacy.PRIVATE -> str("upload_visibility_private")
                    },
                    description = when (choice) {
                        TrackPrivacy.PUBLIC -> str("upload_visibility_public_desc")
                        TrackPrivacy.PRIVATE_FOLLOWS -> str("upload_visibility_followers_desc")
                        TrackPrivacy.PRIVATE -> str("upload_visibility_private_desc")
                    },
                    icon = when (choice) {
                        TrackPrivacy.PUBLIC -> Icons.Rounded.Public
                        TrackPrivacy.PRIVATE_FOLLOWS -> Icons.Rounded.Star
                        TrackPrivacy.PRIVATE -> Icons.Rounded.Lock
                    },
                ) {
                    viewModel.privacy = choice
                    if (viewModel.isSchedulingEnabled) viewModel.toggleScheduling(false)
                }
            }
        },
    )
}

@Composable
private fun ScheduleBlocks(viewModel: UploadViewModel, open: (UploadDialog) -> Unit) {
    val on = viewModel.isSchedulingEnabled
    val at = Instant.ofEpochMilli(viewModel.scheduledEpochMs ?: 0L).atZone(ZoneId.systemDefault())
    val blocks = listOfNotNull<@Composable (Shape) -> Unit>(
        { shape -> StudioSwitch(shape, str("upload_schedule_toggle_title"), str("upload_schedule_toggle_subtitle"), on, viewModel::toggleScheduling, Icons.Rounded.Schedule, enabled = on || !viewModel.isScheduleLocked, below = proBadge(viewModel.isScheduleLocked)) },
        if (!on) null else { shape ->
            StudioBlock(shape) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = hapticAction(HapticKind.UI) { open(UploadDialog.DATE) }, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.CalendarToday, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(Locale.getDefault()).format(at), fontWeight = FontWeight.SemiBold)
                    }
                    FilledTonalButton(onClick = hapticAction(HapticKind.UI) { open(UploadDialog.TIME) }, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.AccessTime, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()).format(at), fontWeight = FontWeight.SemiBold)
                    }
                }
                if (viewModel.isScheduleInPast) {
                    Text(str("upload_schedule_past"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
    )
    StudioGroup(blocks)
}

/** Amplify asked for along with the upload: SoundCloud starts it by itself once the track is ready. */
@Composable
private fun AmplifyBlock(viewModel: UploadViewModel, onInfo: () -> Unit) {
    val account = viewModel.account
    val why = viewModel.amplifyProblem
    StudioGroup(
        listOf { shape ->
            StudioSwitch(
                shape, str("amplify_upload_toggle"), why?.let { str(it) } ?: str("amplify_upload_toggle_desc"),
                checked = viewModel.amplify && why == null, onChange = { viewModel.amplify = it }, icon = Icons.Rounded.Campaign,
                enabled = why == null,
                trailing = { IconButton(onClick = hapticAction(HapticKind.UI, onInfo), shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Info, str("amplify_what_title")) } },
                below = {
                    val credits = account.credits
                    if (account.plan == StudioPlan.FREE) StudioBadge("ARTIST PRO", Modifier.padding(top = 8.dp))
                    else if (credits != null) StudioBadge(creditsLabel(credits), Modifier.padding(top = 8.dp))
                },
            )
        },
    )
}

// ── Who made it, and under what terms ────────────────────────────────────────────────────────────

@Composable
internal fun DetailsSection(viewModel: UploadViewModel, open: (UploadDialog) -> Unit) {
    StudioGroup(
        listOf(
            { shape -> StudioSwitch(shape, str("upload_field_contains_music"), str("upload_field_contains_music_desc"), viewModel.containsMusic, { viewModel.containsMusic = it }, Icons.Rounded.MusicNote) },
            { shape -> StudioSwitch(shape, str("upload_toggle_explicit"), str("upload_field_explicit_desc"), viewModel.explicitContent, { viewModel.explicitContent = it }, Icons.Rounded.Explicit) },
            { shape -> UploadField(shape, viewModel.albumTitle, { viewModel.albumTitle = it }, str("upload_field_album_title"), placeholder = str("upload_field_album_title_hint")) },
            { shape -> UploadField(shape, viewModel.releaseTitle, { viewModel.releaseTitle = it }, str("upload_field_release_title"), placeholder = str("upload_field_release_title_hint")) },
            { shape ->
                UploadField(
                    shape, viewModel.releaseDate, { viewModel.releaseDate = it }, str("upload_field_release_date"), placeholder = str("upload_field_release_date_hint"),
                    error = if (viewModel.isReleaseDateValid) null else str("upload_field_date_invalid"),
                    trailing = { IconButton(onClick = hapticAction(HapticKind.UI) { open(UploadDialog.RELEASE_DATE) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.CalendarToday, str("upload_field_release_date")) } },
                )
            },
            { shape -> UploadField(shape, viewModel.labelName, { viewModel.labelName = it }, str("upload_field_record_label")) },
        ),
    )

    StudioSectionTitle(str("upload_section_copyright"), Icons.Rounded.Copyright, 1)
    StudioGroup(
        listOf(
            { shape -> UploadField(shape, viewModel.publisher, { viewModel.publisher = it }, str("upload_field_publisher_meta")) },
            { shape -> UploadField(shape, viewModel.composer, { viewModel.composer = it }, str("upload_field_composer_meta")) },
            { shape -> UploadField(shape, viewModel.pLine, { viewModel.pLine = it }, str("upload_field_p_line"), placeholder = str("upload_field_p_line_hint"), helper = str("upload_field_p_line_info")) },
            { shape -> UploadField(shape, viewModel.cLine, { viewModel.cLine = it }, str("upload_field_c_line"), placeholder = str("upload_field_c_line_hint"), helper = str("upload_field_c_line_info")) },
        ),
    )

    StudioSectionTitle(str("upload_section_codes_ids"), Icons.Rounded.Numbers, 2)
    StudioGroup(
        listOf(
            { shape -> UploadField(shape, viewModel.isrc, { viewModel.isrc = it }, str("upload_field_isrc"), placeholder = str("upload_field_isrc_hint"), helper = str(if (viewModel.isIsrcKept) "upload_isrc_kept" else "upload_field_isrc_info")) },
            { shape -> UploadField(shape, viewModel.iswc, { viewModel.iswc = it }, str("upload_field_iswc"), placeholder = str("upload_field_iswc_hint"), helper = str("upload_field_iswc_info")) },
            { shape -> UploadField(shape, viewModel.upcOrEan, { viewModel.upcOrEan = it }, str("upload_field_upc_or_ean"), placeholder = str("upload_field_upc_or_ean_hint")) },
        ),
    )

    StudioSectionTitle(str("upload_license_group_title"), Icons.Rounded.Lock, 3, str("upload_license_info"))
    LicenseBlocks(viewModel)

    StudioSectionTitle(str("upload_section_commerce_title"), Icons.Rounded.ShoppingBag, 4)
    CommerceBlocks(viewModel) { open(UploadDialog.STOREFRONT) }
}

@Composable
private fun LicenseBlocks(viewModel: UploadViewModel) {
    val license = viewModel.license
    fun creative(by: Boolean = license.isBy, nc: Boolean = license.isNc, nd: Boolean = license.isNd, sa: Boolean = license.isSa) {
        viewModel.license = TrackLicense.fromCreativeCommons(by, nc, nd, sa)
    }
    val choices = listOf<@Composable (Shape) -> Unit>(
        { shape -> UploadChoice(shape, !license.isCreativeCommons, str("upload_license_all_rights"), "©", null) { viewModel.license = TrackLicense.ALL_RIGHTS_RESERVED } },
        { shape -> UploadChoice(shape, license.isCreativeCommons, str("upload_license_cc"), if (license.isCreativeCommons) license.displayName else str("upload_license_cc_some_rights"), null) { if (!license.isCreativeCommons) viewModel.license = TrackLicense.CC_BY } },
    )
    val terms = if (!license.isCreativeCommons) emptyList() else listOf<@Composable (Shape) -> Unit>(
        // Taking the credit away takes the other terms with it: none of them exists without it.
        { shape -> StudioSwitch(shape, str("upload_license_attribution"), str("upload_license_attribution_desc"), license.isBy, { if (it) creative(by = true) else viewModel.license = TrackLicense.NO_RIGHTS_RESERVED }) },
        { shape -> StudioSwitch(shape, str("upload_license_noncommercial"), str("upload_license_noncommercial_desc"), license.isNc, { creative(by = true, nc = it) }) },
        { shape -> StudioSwitch(shape, str("upload_license_no_derivatives"), str("upload_license_no_derivatives_desc"), license.isNd, { creative(by = true, nd = it, sa = false) }) },
        { shape -> StudioSwitch(shape, str("upload_license_share_alike"), str("upload_license_share_alike_desc"), license.isSa, { creative(by = true, sa = it, nd = false) }) },
    )
    StudioGroup(choices + terms)
}

@Composable
private fun CommerceBlocks(viewModel: UploadViewModel, onStorefront: () -> Unit) {
    ExpressiveConnectedButtonGroup(
        options = CommerceOption.entries,
        selectedOption = viewModel.selectedCommerceOption,
        onOptionSelected = { viewModel.selectedCommerceOption = it },
        fillMaxWidth = true,
        labelProvider = { Text(if (it == CommerceOption.BUY_LINK) str("upload_commerce_choice_buy_link") else str("upload_commerce_choice_storefront"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
    UploadGap()
    if (viewModel.selectedCommerceOption == CommerceOption.BUY_LINK) {
        StudioGroup(
            listOf(
                { shape -> UploadField(shape, viewModel.purchaseUrl, { viewModel.purchaseUrl = it }, str("upload_field_purchase_url"), placeholder = str("upload_field_url_hint"), error = if (viewModel.isPurchaseUrlValid) null else str("upload_field_url_invalid")) },
                { shape -> UploadField(shape, viewModel.purchaseTitle, { viewModel.purchaseTitle = it }, str("upload_field_purchase_title"), enabled = !viewModel.account.lacksPlan, below = viewModel.account.lacksPlan.let { locked -> if (locked) { { StudioBadge("ARTIST PRO", Modifier.padding(start = 16.dp, bottom = 12.dp)) } } else null }, placeholder = str("upload_field_purchase_title_hint")) },
            ),
        )
    } else {
        StudioGroup(
            listOf { shape ->
                StudioBlock(shape, onClick = onStorefront.takeUnless { viewModel.isStorefrontLocked }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ShoppingBag, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (viewModel.hasStorefront) viewModel.storefrontTitle.ifBlank { str("upload_storefront_btn_edit") } else str("upload_storefront_btn_add"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (viewModel.hasStorefront) listOf(viewModel.storefrontPrice, viewModel.storefrontLink).filter { it.isNotBlank() }.joinToString(" · ") else str("upload_storefront_banner_subtitle"),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            proBadge(viewModel.isStorefrontLocked)?.invoke()
                        }
                        Icon(if (viewModel.hasStorefront) Icons.Rounded.Edit else Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
        )
    }
}

// ── What others may do with it ───────────────────────────────────────────────────────────────────

@Composable
private fun Permission(shape: Shape, title: String, on: String, off: String, checked: Boolean, icon: ImageVector, locked: Boolean = false, onChange: (Boolean) -> Unit) =
    StudioSwitch(shape, title, if (checked) on else off, checked, onChange, icon, enabled = !locked, below = proBadge(locked))

@Composable
internal fun PermissionsSection(viewModel: UploadViewModel, open: (UploadDialog) -> Unit) {
    StudioGroup(
        listOf(
            { shape -> Permission(shape, str("upload_perm_direct_downloads"), str("upload_perm_direct_downloads_desc_on"), str("upload_perm_direct_downloads_desc_off"), viewModel.downloadable, Icons.Rounded.Download) { viewModel.downloadable = it } },
            { shape -> Permission(shape, str("upload_perm_rss_feed"), str("upload_perm_rss_feed_desc_on"), str("upload_perm_rss_feed_desc_off"), viewModel.feedable, Icons.Rounded.RssFeed) { viewModel.feedable = it } },
            { shape -> Permission(shape, str("upload_perm_embed_code"), str("upload_perm_embed_code_desc_on"), str("upload_perm_embed_code_desc_off"), viewModel.embeddable, Icons.Rounded.Code) { viewModel.embeddable = it } },
            { shape -> Permission(shape, str("upload_perm_app_playback"), str("upload_perm_app_playback_desc_on"), str("upload_perm_app_playback_desc_off"), viewModel.apiStreamable, Icons.Rounded.PlayCircle) { viewModel.apiStreamable = it } },
        ),
    )

    StudioSectionTitle(str("upload_perm_section_quiet_mode"), Icons.Rounded.VisibilityOff, 1)
    StudioGroup(
        listOf(
            { shape -> Permission(shape, str("upload_perm_enable_comments"), str("upload_perm_enable_comments_desc_on"), str("upload_perm_enable_comments_desc_off"), viewModel.commentable, Icons.AutoMirrored.Rounded.Comment, viewModel.account.lacksPlan) { viewModel.commentable = it } },
            { shape -> Permission(shape, str("upload_perm_reveal_comments"), str("upload_perm_reveal_comments_desc_on"), str("upload_perm_reveal_comments_desc_off"), viewModel.revealComments, Icons.Rounded.Forum, viewModel.account.lacksPlan) { viewModel.revealComments = it } },
            { shape -> Permission(shape, str("upload_perm_display_stats"), str("upload_perm_display_stats_desc_on"), str("upload_perm_display_stats_desc_off"), viewModel.revealStats, Icons.Rounded.BarChart, viewModel.account.lacksPlan) { viewModel.revealStats = it } },
        ),
    )

    StudioSectionTitle(str("upload_perm_geo_title"), Icons.Rounded.Public, 3, str("upload_perm_geo_subtitle"))
    if (viewModel.account.lacksPlan) {
        StudioGroup(
            listOf { shape ->
                StudioBlock(shape) {
                    Text(str("upload_perm_geo_mode_everywhere"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    proBadge(true)?.invoke()
                }
            },
        )
        return
    }
    ExpressiveConnectedButtonGroup(
        options = GeoBlockingMode.entries,
        selectedOption = viewModel.geoBlockingMode,
        onOptionSelected = { viewModel.geoBlockingMode = it },
        fillMaxWidth = true,
        labelProvider = {
            Text(
                when (it) {
                    GeoBlockingMode.EVERYWHERE -> str("upload_perm_geo_mode_everywhere")
                    GeoBlockingMode.EXCLUSIVE -> str("upload_perm_geo_mode_exclusive")
                    GeoBlockingMode.BLOCKED -> str("upload_perm_geo_mode_blocked")
                }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
    )
    if (viewModel.isEditMode) {
        Text(str("upload_perm_geo_unknown"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    }
    if (viewModel.geoBlockingMode != GeoBlockingMode.EVERYWHERE) {
        UploadGap()
        StudioGroup(
            listOf { shape ->
                StudioBlock(shape, onClick = hapticAction(HapticKind.UI) { open(UploadDialog.COUNTRIES) }) {
                    val codes = viewModel.countryCodes
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (codes.isEmpty()) str("upload_perm_geo_pick") else str("upload_perm_geo_count", codes.size),
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (codes.isNotEmpty()) {
                        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            codes.forEach { code ->
                                InputChip(selected = true, onClick = hapticAction(HapticKind.UI) { viewModel.toggleCountryCode(code) }, label = { Text(countryName(code)) }, trailingIcon = { Icon(Icons.Rounded.Close, null, modifier = Modifier.size(16.dp)) }, shape = RoundedCornerShape(12.dp))
                            }
                        }
                    }
                }
            },
        )
    }
    Spacer(Modifier.height(4.dp))
}

internal fun countryName(code: String): String = Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.getDefault())
