@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.alananasss.kittytune.ui.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.upload.EditableTrackItemData
import com.alananasss.kittytune.data.upload.TrackInputData
import com.alananasss.kittytune.data.upload.TrackLicense
import com.alananasss.kittytune.data.upload.editedTags
import com.alananasss.kittytune.data.upload.typedTags
import com.alananasss.kittytune.ui.upload.ButtonLabel
import com.alananasss.kittytune.ui.upload.GenreDialog
import com.alananasss.kittytune.ui.upload.Picture
import com.alananasss.kittytune.ui.upload.PictureImage
import com.alananasss.kittytune.ui.upload.TrackArtworkCropDialog
import com.alananasss.kittytune.ui.upload.UploadAccount
import com.alananasss.kittytune.ui.upload.UploadField
import com.alananasss.kittytune.ui.upload.UploadPanel
import com.alananasss.kittytune.ui.upload.decodePicture
import com.alananasss.kittytune.ui.upload.genreLabel
import com.alananasss.kittytune.ui.upload.rememberPicturePicker
import com.alananasss.kittytune.ui.upload.toJpegBase64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The same change to several tracks. What is left empty stays as each of them has it. */
data class BatchEdit(
    val find: String = "", val replace: String = "", val genre: String? = null,
    val addTags: List<String> = emptyList(), val removeTags: List<String> = emptyList(),
    val label: String = "", val license: TrackLicense? = null, val artwork: Picture? = null,
) {
    /** Made once for all the tracks. */
    val artworkJpeg: String? by lazy { artwork?.toJpegBase64() }

    val isEmpty: Boolean get() = this == BatchEdit() || (find.isEmpty() && this == BatchEdit(replace = replace))

    /** A title cannot be empty: one that would be is left alone. */
    fun titleOf(title: String): String = if (find.isEmpty()) title else title.replace(find, replace, ignoreCase = true).trim().ifEmpty { title }

    fun inputFor(track: EditableTrackItemData): TrackInputData {
        val tags = track.userTags.orEmpty()
        return TrackInputData(
            title = track.title?.let { now -> titleOf(now).takeIf { it != now } },
            genre = genre,
            tagList = editedTags(tags, addTags, removeTags).takeIf { it != tags },
            labelName = label.trim().takeIf { it.isNotEmpty() },
            license = license?.apiValue,
        )
    }
}

@Composable
internal fun BatchEditPanel(count: Int, account: UploadAccount, onApply: (BatchEdit) -> Unit, onClose: () -> Unit) {
    var edit by remember { mutableStateOf(BatchEdit()) }
    var add by remember { mutableStateOf("") }
    var remove by remember { mutableStateOf("") }
    var pickingGenre by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf<Picture?>(null) }
    val scope = rememberCoroutineScope()
    val pickCover = rememberPicturePicker { file ->
        scope.launch { withContext(Dispatchers.IO) { decodePicture(file) }?.let { cropping = it } ?: Toaster.show(str("upload_error_image")) }
    }
    val whole = edit.copy(addTags = typedTags(add), removeTags = typedTags(remove))

    UploadPanel(str("studio_edit_title", count), onClose) {
        Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState())) {
            Text(str("studio_edit_hint"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            StudioGroup(listOf(
                { shape -> UploadField(shape, edit.find, { edit = edit.copy(find = it) }, str("studio_edit_find")) },
                { shape -> UploadField(shape, edit.replace, { edit = edit.copy(replace = it) }, str("studio_edit_replace")) },
            ))
            Spacer(Modifier.height(12.dp))
            StudioGroup(listOf(
                { shape ->
                    StudioBlock(shape, onClick = hapticAction(HapticKind.UI) { pickingGenre = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(str("upload_field_genre"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(edit.genre?.let { genreLabel(it) } ?: str("studio_edit_unchanged"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            }
                            if (edit.genre != null) Undo { edit = edit.copy(genre = null) }
                        }
                    }
                },
                { shape -> UploadField(shape, add, { add = it }, str("studio_edit_add_tags"), helper = str("studio_edit_tags_hint")) },
                { shape -> UploadField(shape, remove, { remove = it }, str("studio_edit_remove_tags")) },
                { shape -> UploadField(shape, edit.label, { edit = edit.copy(label = it) }, str("upload_field_record_label")) },
            ))
            Spacer(Modifier.height(12.dp))
            StudioGroup(listOf(
                { shape ->
                    StudioBlock(shape, onClick = hapticAction(HapticKind.UI, pickCover)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val picture = edit.artwork
                            if (picture != null) PictureImage(picture, Modifier.size(48.dp).clip(MaterialTheme.shapes.medium)) else Icon(Icons.Rounded.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(str("upload_artwork_label"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(str(if (picture != null) "studio_edit_cover_all" else "studio_edit_unchanged"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (picture != null) Undo { edit = edit.copy(artwork = null) }
                        }
                    }
                },
                { shape ->
                    StudioBlock(shape) {
                        Text(str("upload_license_group_title"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StudioChip(edit.license == null, str("studio_edit_unchanged")) { edit = edit.copy(license = null) }
                            TrackLicense.entries.forEach { license ->
                                StudioChip(edit.license == license, if (license == TrackLicense.ALL_RIGHTS_RESERVED) str("upload_license_all_rights") else license.displayName) { edit = edit.copy(license = license) }
                            }
                        }
                    }
                },
            ))
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = hapticAction(HapticKind.UI) { onApply(whole) }, enabled = !whole.isEmpty, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(56.dp)) { ButtonLabel(Icons.Rounded.Check, str("studio_edit_apply", count)) }
    }
    if (pickingGenre) GenreDialog(account, edit.genre.orEmpty(), { edit = edit.copy(genre = it) }) { pickingGenre = false }
    cropping?.let { picture -> TrackArtworkCropDialog(bitmap = picture, onDismiss = { cropping = null }, onSave = { edit = edit.copy(artwork = it); cropping = null }) }
}

@Composable
private fun Undo(onClick: () -> Unit) {
    IconButton(onClick = hapticAction(HapticKind.UI, onClick), shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Close, str("studio_edit_unchanged")) }
}
