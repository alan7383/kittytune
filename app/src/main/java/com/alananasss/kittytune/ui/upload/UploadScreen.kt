@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.alananasss.kittytune.ui.upload

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import com.alananasss.kittytune.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import androidx.activity.compose.BackHandler
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.studio.Amplify
import com.alananasss.kittytune.data.studio.StudioPlan
import com.alananasss.kittytune.data.upload.UploadState
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.Tip
import com.alananasss.kittytune.ui.profile.artistGutter
import com.alananasss.kittytune.ui.studio.AMPLIFY_PLANS_URL
import com.alananasss.kittytune.ui.studio.AmplifyDialog
import com.alananasss.kittytune.ui.studio.StudioBlock
import com.alananasss.kittytune.ui.studio.StudioGroup
import com.alananasss.kittytune.ui.studio.StudioQuota
import com.alananasss.kittytune.ui.studio.StudioSwitch
import com.alananasss.kittytune.ui.studio.StudioNotice
import com.alananasss.kittytune.ui.studio.StudioBadge
import com.alananasss.kittytune.ui.studio.StudioPageHeader
import java.util.Locale

/** From here the cover and the file sit beside the form instead of above it. */
private val TWO_COLUMNS = 860.dp

/**
 * Uploads a track, or edits one: the file and its cover, then what the track is, who made it, what others may do with
 * it and the part they hear first. An upload under way takes the page, and goes on when the page is left.
 */
@Composable
fun UploadScreen(viewModel: UploadViewModel, trackIdToEdit: String? = null, links: UploadLinks, showBack: Boolean = false) {
    LaunchedEffect(viewModel, trackIdToEdit) { if (trackIdToEdit != null && !viewModel.isEditMode) viewModel.loadTrackForEditing(trackIdToEdit) }
    DisposableEffect(viewModel) {
        viewModel.opened()
        onDispose { viewModel.isPageOpen = false }
    }
    val state by viewModel.uploadState.collectAsState()
    var dialog by remember { mutableStateOf<UploadDialog?>(null) }
    var over by remember { mutableStateOf(false) }
    val pickers = rememberUploadPickers(viewModel)
    val busy = state is UploadState.Uploading || state is UploadState.Success || state is UploadState.Error

    fun leave() {
        when {
            state is UploadState.Uploading -> links.back()
            // The files that wait are still there on the way back.
            state is UploadState.Success && viewModel.waiting.isNotEmpty() -> links.back()
            state is UploadState.Success -> { viewModel.reset(); links.back() }
            viewModel.hasUnsavedChanges -> dialog = UploadDialog.DISCARD
            else -> { viewModel.reset(); links.back() }
        }
    }
    BackHandler(enabled = viewModel.hasUnsavedChanges || state is UploadState.Success) { leave() }

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding().then(if (busy) Modifier else Modifier.dropsUploads(viewModel) { over = it }),
    ) {
        Column(Modifier.fillMaxSize()) {
            StudioPageHeader(
                title = if (viewModel.isEditMode) str("edit_track_title") else str("upload_screen_title"),
                subtitle = if (viewModel.isEditMode) viewModel.title else viewModel.selectedFileName.ifBlank { str("upload_picker_hero_title") },
                icon = if (viewModel.isEditMode) Icons.Rounded.Edit else Icons.Rounded.CloudUpload,
                onBack = if (showBack) ::leave else null,
                modifier = Modifier.padding(horizontal = if (showBack) 8.dp else artistGutter(), vertical = 12.dp),
            ) { if (!busy && viewModel.isLoggedIn) HeaderActions(viewModel, links) }
            when {
                !viewModel.isLoggedIn -> Centered { StudioNotice(Icons.Rounded.Lock, str("upload_login_required_title"), str("upload_login_required_subtitle"), str("upload_login_btn"), links.login) }
                busy -> UploadOutcome(viewModel, state, links)
                viewModel.isLoadingEdit -> Centered { LoadingIndicator(Modifier.size(96.dp)) }
                viewModel.editLoadFailed -> Centered {
                    StudioNotice(Icons.Rounded.CloudOff, str("upload_edit_load_failed"), str("upload_edit_load_failed_desc"), str("studio_retry")) { trackIdToEdit?.let(viewModel::loadTrackForEditing) }
                }
                !viewModel.isEditMode && viewModel.selectedFile == null -> FilePicker(viewModel, over, pickers.audio)
                else -> Editor(viewModel, pickers) { dialog = it }
            }
        }
    }

    val close = { dialog = null }
    when (dialog) {
        null -> Unit
        UploadDialog.GENRE -> GenreDialog(viewModel, close)
        UploadDialog.STOREFRONT -> StorefrontDialog(viewModel, pickers.storefront, close)
        UploadDialog.COUNTRIES -> CountriesDialog(viewModel, close)
        UploadDialog.DATE -> {
            val at = viewModel.scheduledEpochMs ?: System.currentTimeMillis()
            DayDialog(utcDay(java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()), { viewModel.scheduledEpochMs = withDay(at, it) }, close)
        }
        UploadDialog.TIME -> PublishTimeDialog(viewModel, close)
        UploadDialog.RELEASE_DATE -> DayDialog(utcDay(viewModel.releaseDate), { viewModel.releaseDate = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString() }, close)
        UploadDialog.AMPLIFY -> AmplifyDialog(
            state = if (viewModel.account.plan == StudioPlan.FREE) Amplify.AVAILABLE else Amplify.NONE, leftMs = 0, plan = viewModel.account.plan, credits = viewModel.account.credits, busy = false,
            onAmplify = null, onPlans = { links.web(AMPLIFY_PLANS_URL); close() }, onClose = close,
        )
        UploadDialog.DISCARD -> ConfirmDialog(str("upload_discard_title"), str("upload_discard_message"), str("btn_discard"), false, { close(); viewModel.reset(); links.back() }, close)
    }
    if (viewModel.showDeleteConfirmationDialog) {
        ConfirmDialog(
            str("edit_track_delete_dialog_title"), str("edit_track_delete_dialog_message"), str("btn_delete"), viewModel.isDeletingTrack,
            { viewModel.deleteTrack { viewModel.reset(); links.back() } },
        ) { viewModel.showDeleteConfirmationDialog = false }
    }
    viewModel.tempArtworkBitmap?.let { picture ->
        TrackArtworkCropDialog(bitmap = picture, onDismiss = { viewModel.tempArtworkBitmap = null }, onSave = { viewModel.setArtwork(it); viewModel.tempArtworkBitmap = null })
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Box(Modifier.widthIn(max = 520.dp), contentAlignment = Alignment.Center) { content() } }
}

@Composable
private fun HeaderActions(viewModel: UploadViewModel, links: UploadLinks) {
    if (viewModel.isEditMode) {
        Tip(str("edit_track_delete_button")) {
            FilledTonalIconButton(
                onClick = hapticAction(HapticKind.UI) { viewModel.showDeleteConfirmationDialog = true }, enabled = !viewModel.isSavingEdit, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(56.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
            ) { Icon(Icons.Rounded.Delete, str("edit_track_delete_button")) }
        }
        Spacer(Modifier.width(8.dp))
        Button(onClick = hapticAction(HapticKind.UI) { viewModel.saveTrackEdits { viewModel.reset(); links.back() } }, enabled = viewModel.canSubmit && viewModel.hasUnsavedChanges, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) {
            if (viewModel.isSavingEdit) LoadingIndicator(Modifier.size(24.dp)) else ButtonLabel(Icons.Rounded.Save, str("btn_save"))
        }
    } else if (viewModel.selectedFile != null) {
        Button(onClick = hapticAction(HapticKind.UI, viewModel::startUpload), enabled = viewModel.canSubmit, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(56.dp)) {
            ButtonLabel(Icons.Rounded.CloudUpload, if (viewModel.isSeries) str("upload_series_send", viewModel.waiting.size + 1) else str("upload_btn_submit"))
        }
    }
}

/** What stops the upload, and how much of the plan is used. */
@Composable
private fun AccountLimits(viewModel: UploadViewModel) {
    val problem = viewModel.account.block?.let { str(it.messageKey) } ?: if (viewModel.isOverQuota) str("upload_over_quota") else null
    val quota = viewModel.account.quota
    val blocks = buildList<@Composable (androidx.compose.ui.graphics.Shape) -> Unit> {
        if (problem != null) add { shape ->
            StudioBlock(shape, color = MaterialTheme.colorScheme.errorContainer) {
                Row {
                    Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                    Spacer(Modifier.width(12.dp))
                    Text(problem, color = MaterialTheme.colorScheme.onErrorContainer, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (quota != null && !viewModel.isEditMode) add { shape -> StudioBlock(shape) { StudioQuota(quota, viewModel.trackDurationSeconds) } }
    }
    if (blocks.isNotEmpty()) StudioGroup(blocks)
}

@Composable
internal fun FilePicker(viewModel: UploadViewModel, over: Boolean, pick: () -> Unit) {
    val container by animateColorAsState(if (over) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer, label = "uploadDrop")
    UploadPage(Modifier.fillMaxSize(), padding = PaddingValues(horizontal = artistGutter(), vertical = 8.dp), horizontal = Alignment.CenterHorizontally) {
        if (viewModel.title.isNotBlank()) {
            StudioBlock(RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                Text(str("upload_reuse_ready", viewModel.title), color = MaterialTheme.colorScheme.onTertiaryContainer, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(36.dp)).background(container).clickable(onClick = hapticAction(HapticKind.UI, pick)).padding(horizontal = 24.dp, vertical = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(148.dp).clip(MaterialShapes.Cookie12Sided.toShape()).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                Icon(if (over) Icons.Rounded.Download else Icons.Rounded.AudioFile, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(68.dp))
            }
            Spacer(Modifier.height(28.dp))
            Text(if (over) str("upload_drop_file") else str("upload_picker_hero_title"), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(if (over) str("upload_drop_hint") else str("upload_picker_hero_subtitle"), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Button(onClick = hapticAction(HapticKind.UI, pick), enabled = viewModel.account.block == null, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(64.dp)) { ButtonLabel(Icons.Rounded.FileUpload, str("upload_picker_btn")) }
            Spacer(Modifier.height(14.dp))
            Text(str("upload_picker_max_size"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        AccountLimits(viewModel)
    }
}

@Composable
internal fun Editor(viewModel: UploadViewModel, pickers: UploadPickers, open: (UploadDialog) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= TWO_COLUMNS) {
            Row(Modifier.fillMaxSize().padding(horizontal = artistGutter()), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                UploadPage(Modifier.width(320.dp).fillMaxHeight(), vertical = Arrangement.spacedBy(12.dp)) { Summary(viewModel, pickers, wide = true) }
                Column(Modifier.weight(1f)) {
                    Tabs(viewModel)
                    Spacer(Modifier.height(12.dp))
                    // Each tab is read from its own top.
                    val scroll = remember(viewModel.selectedCategoryTab) { ScrollState(0) }
                    UploadPage(Modifier.fillMaxSize(), scroll) { Section(viewModel, open) }
                }
            }
        } else {
            UploadPage(Modifier.fillMaxSize(), padding = PaddingValues(start = artistGutter(), end = artistGutter(), bottom = 32.dp), vertical = Arrangement.spacedBy(12.dp)) {
                Summary(viewModel, pickers, wide = false)
                Tabs(viewModel)
                Column { Section(viewModel, open) }
                // On a phone the form comes first.
                if (!viewModel.isEditMode) {
                    if (viewModel.waiting.isEmpty()) Series(viewModel, pickers.more)
                    TemplateBlock(viewModel)
                }
            }
        }
    }
}

@Composable
private fun Tabs(viewModel: UploadViewModel) {
    ExpressiveConnectedButtonGroup(
        options = listOf(0, 1, 2, 3),
        selectedOption = viewModel.selectedCategoryTab,
        onOptionSelected = { viewModel.selectedCategoryTab = it },
        fillMaxWidth = true,
        contentPadding = PaddingValues(horizontal = 4.dp),
        labelProvider = {
            Text(
                when (it) {
                    0 -> str("upload_tab_basic_info")
                    1 -> str("upload_tab_metadata")
                    2 -> str("upload_tab_permissions")
                    else -> str("upload_tab_advanced")
                }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@Composable
private fun Section(viewModel: UploadViewModel, open: (UploadDialog) -> Unit) {
    when (viewModel.selectedCategoryTab) {
        0 -> InfoSection(viewModel, open)
        1 -> DetailsSection(viewModel, open)
        2 -> PermissionsSection(viewModel, open)
        else -> SnippetSection(viewModel)
    }
}

/** The cover, the file, and what is still worth filling in. */
@Composable
private fun Summary(viewModel: UploadViewModel, pickers: UploadPickers, wide: Boolean) {
    val file: @Composable (androidx.compose.ui.graphics.Shape) -> Unit = { shape ->
        StudioBlock(shape) {
            Text(viewModel.selectedFileName.ifBlank { viewModel.title }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(viewModel.trackDurationSeconds.takeIf { it > 0 }?.let(::clock), viewModel.selectedFileSizeBytes.takeIf { it > 0 }?.let(::fileSize)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(onClick = hapticAction(HapticKind.UI, pickers.audio), enabled = !viewModel.isFileLocked, shapes = ButtonDefaults.shapes()) { ButtonLabel(Icons.Rounded.SwapHoriz, str("upload_file_change")) }
            if (viewModel.isFileLocked) StudioBadge("ARTIST PRO", Modifier.padding(top = 8.dp))
        }
    }
    if (wide) {
        Cover(viewModel, pickers.artwork, Modifier.fillMaxWidth())
        StudioGroup(listOf(file, { shape -> Checklist(viewModel, shape) }))
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(viewModel, pickers.artwork, Modifier.width(132.dp))
            Box(Modifier.weight(1f)) { file(RoundedCornerShape(24.dp)) }
        }
    }
    AccountLimits(viewModel)
    if (!viewModel.isEditMode && (wide || viewModel.waiting.isNotEmpty())) Series(viewModel, pickers.more)
    if (!viewModel.isEditMode && wide) TemplateBlock(viewModel)
}

/** The files that come after this one. */
@Composable
private fun Series(viewModel: UploadViewModel, add: () -> Unit) {
    val waiting = viewModel.waiting
    val blocks = buildList<@Composable (androidx.compose.ui.graphics.Shape) -> Unit> {
        add { shape ->
            StudioBlock(shape, onClick = hapticAction(HapticKind.UI, add)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LibraryAdd, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (waiting.isEmpty()) str("upload_series_add") else str("upload_series_waiting", waiting.size), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(str("upload_series_hint"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (waiting.isNotEmpty()) add { shape -> StudioSwitch(shape, str("upload_series_all"), str("upload_series_all_desc"), viewModel.sendsAll, { viewModel.sendsAll = it }) }
        waiting.forEach { file ->
            add { shape ->
                StudioBlock(shape, padding = 8.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp))
                        IconButton(onClick = hapticAction(HapticKind.UI) { viewModel.removeWaiting(file) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Close, str("btn_delete")) }
                    }
                }
            }
        }
    }
    StudioGroup(blocks)
}

/** What the artist fills in the same way each time. */
@Composable
private fun TemplateBlock(viewModel: UploadViewModel) {
    StudioBlock(RoundedCornerShape(24.dp)) {
        Text(str("upload_template"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(str("upload_template_hint"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (viewModel.template != null) FilledTonalButton(onClick = hapticAction(HapticKind.UI, viewModel::useTemplate), shapes = ButtonDefaults.shapes()) { Text(str("upload_template_use"), fontWeight = FontWeight.Bold) }
            TextButton(onClick = hapticAction(HapticKind.UI, viewModel::saveTemplate), shapes = ButtonDefaults.shapes()) { Text(str(if (viewModel.template == null) "upload_template_save" else "upload_template_update")) }
        }
    }
}

@Composable
private fun Cover(viewModel: UploadViewModel, pick: () -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.secondaryContainer).clickable(onClickLabel = str("upload_artwork_change"), onClick = hapticAction(HapticKind.UI, pick)),
            contentAlignment = Alignment.Center,
        ) {
            val picture = viewModel.artworkBitmap
            when {
                picture != null -> PictureImage(picture, Modifier.fillMaxSize())
                !viewModel.existingArtworkUrl.isNullOrBlank() -> AsyncImage(viewModel.existingArtworkUrl, str("upload_artwork_label"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(str("upload_artwork_add"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer, textAlign = TextAlign.Center)
                }
            }
        }
        if (viewModel.artworkBitmap != null) TextButton(onClick = hapticAction(HapticKind.UI, viewModel::removeArtwork), shapes = ButtonDefaults.shapes()) { Text(str("upload_artwork_remove")) }
    }
}

@Composable
private fun Checklist(viewModel: UploadViewModel, shape: androidx.compose.ui.graphics.Shape) {
    val items = listOf(
        str("upload_storefront_field_title") to viewModel.isTitleDone,
        str("upload_artwork_label") to viewModel.isArtworkDone,
        str("upload_field_genre") to viewModel.isGenreDone,
        str("upload_field_description") to viewModel.isDescriptionDone,
        str("upload_section_tags") to viewModel.isTagsDone,
    )
    StudioBlock(shape) {
        Text(str("upload_checklist_title"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        items.forEach { (label, done) ->
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(label, style = MaterialTheme.typography.bodyMedium, color = if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

internal fun fileSize(bytes: Long): String = if (bytes >= 1_000_000) String.format(Locale.getDefault(), "%.1f MB", bytes / 1_000_000.0) else "${bytes / 1000} KB"
