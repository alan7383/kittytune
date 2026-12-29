@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.alananasss.kittytune.ui.upload

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.data.upload.BuyModuleType
import com.alananasss.kittytune.ui.common.AppSearchField
import com.alananasss.kittytune.ui.profile.GROUP_GAP
import com.alananasss.kittytune.ui.profile.artistGroupShape
import com.alananasss.kittytune.ui.studio.StudioChip
import com.alananasss.kittytune.ui.studio.StudioGroup
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** A line of a list one or several are chosen from. */
@Composable
private fun PickRow(label: String, selected: Boolean, index: Int, count: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(artistGroupShape(index, count))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = hapticAction(HapticKind.UI, onClick)).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun PickHeader(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp, top = 14.dp, bottom = 6.dp))

@Composable
internal fun GenreDialog(viewModel: UploadViewModel, onClose: () -> Unit) = GenreDialog(viewModel.account, viewModel.genre, { viewModel.genre = it }, onClose)

@Composable
internal fun GenreDialog(account: UploadAccount, chosen: String, onChoose: (String) -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    // Searched by the names shown, and by SoundCloud's own.
    val names = (account.musicGenres + account.audioGenres).associateWith { genreLabel(it) }
    fun matching(list: List<String>) = list.filter { it.contains(query.trim(), ignoreCase = true) || names[it].orEmpty().contains(query.trim(), ignoreCase = true) }
    val music = matching(account.musicGenres)
    val audio = matching(account.audioGenres)
    fun choose(genre: String) { onChoose(genre); onClose() }
    UploadPanel(str("upload_field_genre_pick"), onClose) {
        AppSearchField(query, { query = it }, str("upload_genre_search_placeholder"), Modifier.fillMaxWidth())
        LazyColumn(Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
            if (music.isNotEmpty()) item { PickHeader(str("upload_genre_category_music")) }
            itemsIndexed(music, key = { _, it -> "m$it" }) { index, genre -> PickRow(names[genre] ?: genre, chosen == genre, index, music.size) { choose(genre) } }
            if (audio.isNotEmpty()) item { PickHeader(str("upload_genre_category_audio")) }
            itemsIndexed(audio, key = { _, it -> "a$it" }) { index, genre -> PickRow(names[genre] ?: genre, chosen == genre, index, audio.size) { choose(genre) } }
        }
    }
}

/** Every country there is, those chosen first when the list opens. */
@Composable
internal fun CountriesDialog(viewModel: UploadViewModel, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val countries = remember {
        val chosen = viewModel.countryCodes.toSet()
        Locale.getISOCountries().map { it to countryName(it) }.sortedWith(compareBy({ it.first !in chosen }, { it.second }))
    }
    val shown = countries.filter { it.second.contains(query.trim(), ignoreCase = true) || it.first.equals(query.trim(), ignoreCase = true) }
    val chosen = viewModel.countryCodes
    UploadPanel(str("upload_perm_geo_pick"), onClose) {
        AppSearchField(query, { query = it }, str("upload_country_search"), Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
            itemsIndexed(shown, key = { _, it -> it.first }) { index, (code, name) -> PickRow(name, code in chosen, index, shown.size) { viewModel.toggleCountryCode(code) } }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = hapticAction(HapticKind.UI, onClose), shapes = ButtonDefaults.shapes(), modifier = Modifier.align(Alignment.End)) { Text(str("btn_ok"), fontWeight = FontWeight.Bold) }
    }
}

/** The day alone changes: the picker counts in UTC, the hour stays the one chosen here. */
internal fun withDay(epochMs: Long, pickedUtcMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    val day = Instant.ofEpochMilli(pickedUtcMs).atZone(ZoneOffset.UTC).toLocalDate()
    return Instant.ofEpochMilli(epochMs).atZone(zone).toLocalTime().atDate(day).atZone(zone).toInstant().toEpochMilli()
}

internal fun withTime(epochMs: Long, hour: Int, minute: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(epochMs).atZone(zone).withHour(hour).withMinute(minute).withSecond(0).withNano(0).toInstant().toEpochMilli()

@Composable
internal fun DayDialog(startUtcMs: Long?, onPicked: (Long) -> Unit, onClose: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = startUtcMs)
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = hapticAction(HapticKind.UI) { state.selectedDateMillis?.let(onPicked); onClose() }, shapes = ButtonDefaults.shapes()) { Text(str("btn_ok"), fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = hapticAction(HapticKind.UI, onClose), shapes = ButtonDefaults.shapes()) { Text(str("btn_cancel")) } },
    ) { DatePicker(state) }
}

@Composable
internal fun PublishTimeDialog(viewModel: UploadViewModel, onClose: () -> Unit) {
    val now = viewModel.scheduledEpochMs ?: System.currentTimeMillis()
    val at = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val state = rememberTimePickerState(at.hour, at.minute)
    UploadPanel(str("upload_publish_time"), onClose, width = 380.dp) {
        // Upright: side by side, the clock is wider than the panel.
        Column(Modifier.align(Alignment.CenterHorizontally).weight(1f, fill = false).verticalScroll(rememberScrollState())) { TimePicker(state, layoutType = TimePickerLayoutType.Vertical) }
        Row(Modifier.align(Alignment.End)) {
            TextButton(onClick = hapticAction(HapticKind.UI, onClose), shapes = ButtonDefaults.shapes()) { Text(str("btn_cancel")) }
            TextButton(onClick = hapticAction(HapticKind.UI) { viewModel.scheduledEpochMs = withTime(now, state.hour, state.minute); onClose() }, shapes = ButtonDefaults.shapes()) { Text(str("btn_ok"), fontWeight = FontWeight.Bold) }
        }
    }
}

internal fun utcDay(date: String): Long? = runCatching { LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()

@Composable
private fun BuyModuleType.label(): String = when (this) {
    BuyModuleType.DIGITAL -> str("storefront_type_digital")
    BuyModuleType.VINYL -> str("storefront_type_vinyl")
    BuyModuleType.CD -> str("storefront_type_cd")
    BuyModuleType.CASSETTE -> str("storefront_type_cassette")
    BuyModuleType.APPAREL -> str("storefront_type_apparel")
    BuyModuleType.SAMPLE_PACK -> str("storefront_type_sample_pack")
    BuyModuleType.SUBSCRIPTION -> str("storefront_type_subscription")
    BuyModuleType.LIVE_EVENT -> str("storefront_type_live_event")
    BuyModuleType.LIVE_STREAM -> str("storefront_type_live_stream")
}

/** What the artist sells, shown next to the track. */
@Composable
internal fun StorefrontDialog(viewModel: UploadViewModel, pickImage: () -> Unit, onClose: () -> Unit) {
    val busy = viewModel.isSavingStorefront || viewModel.isDeletingStorefront
    var deleting by remember { mutableStateOf(false) }
    val linkValid = viewModel.storefrontLink.isBlank() || UploadViewModel.isValidUrl(viewModel.storefrontLink)
    UploadPanel(str("upload_storefront_sheet_title"), { if (!busy) onClose() }) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(88.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = hapticAction(HapticKind.UI, pickImage)),
                    contentAlignment = Alignment.Center,
                ) {
                    val picture = viewModel.storefrontBitmap
                    when {
                        picture != null -> PictureImage(picture, Modifier.fillMaxWidth().aspectRatio(1f))
                        !viewModel.storefrontImageUrl.isNullOrBlank() -> AsyncImage(viewModel.storefrontImageUrl, null, Modifier.fillMaxWidth().aspectRatio(1f))
                        else -> Icon(Icons.Rounded.AddPhotoAlternate, str("upload_storefront_image"))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(viewModel.storefrontType.label(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(viewModel.storefrontTitle.ifBlank { str("upload_storefront_field_title") }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(viewModel.storefrontPrice.ifBlank { str("upload_storefront_field_price") }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    if (viewModel.storefrontBitmap != null || !viewModel.storefrontImageUrl.isNullOrBlank()) {
                        TextButton(onClick = hapticAction(HapticKind.UI, viewModel::removeStorefrontImage), shapes = ButtonDefaults.shapes()) { Text(str("upload_artwork_remove")) }
                    }
                }
            }
            FlowRow(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BuyModuleType.entries.forEach { type -> StudioChip(viewModel.storefrontType == type, type.label()) { viewModel.storefrontType = type } }
            }
            StudioGroup(
                listOf(
                    { shape -> UploadField(shape, viewModel.storefrontTitle, { viewModel.storefrontTitle = it }, str("upload_storefront_field_title"), limit = 25) },
                    { shape -> UploadField(shape, viewModel.storefrontPrice, { viewModel.storefrontPrice = it }, str("upload_storefront_field_price"), limit = 15) },
                    { shape -> UploadField(shape, viewModel.storefrontLink, { viewModel.storefrontLink = it }, str("upload_storefront_field_link"), placeholder = str("upload_field_url_hint"), error = if (linkValid) null else str("upload_field_url_invalid")) },
                    { shape -> UploadField(shape, viewModel.storefrontLinkTitle, { viewModel.storefrontLinkTitle = it }, str("upload_storefront_field_button_title"), placeholder = str("upload_storefront_field_button_title_hint"), limit = 25) },
                    { shape -> UploadField(shape, viewModel.storefrontDescription, { viewModel.storefrontDescription = it }, str("upload_storefront_field_description"), limit = 140, minLines = 2, maxLines = 4) },
                ),
            )
            viewModel.storefrontErrorMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp)) }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (viewModel.hasStorefront) {
                TextButton(onClick = hapticAction(HapticKind.UI) { deleting = true }, enabled = !busy, shapes = ButtonDefaults.shapes(), colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(str("btn_delete"))
                }
                Spacer(Modifier.weight(1f))
            }
            Button(
                onClick = hapticAction(HapticKind.UI) { viewModel.saveStorefront(onClose) },
                enabled = !busy && linkValid && viewModel.storefrontLink.isNotBlank() && viewModel.storefrontTitle.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
            ) { if (busy) LoadingIndicator(Modifier.size(24.dp)) else Text(str("upload_storefront_btn_save"), fontWeight = FontWeight.Bold) }
        }
    }
    if (deleting) ConfirmDialog(str("upload_storefront_btn_delete"), str("upload_storefront_delete_confirmation"), str("btn_delete"), false, { deleting = false; viewModel.deleteStorefront(onClose) }) { deleting = false }
}

@Composable
internal fun ConfirmDialog(title: String, body: String, action: String, busy: Boolean, onConfirm: () -> Unit, onClose: () -> Unit) {
    UploadPanel(title, { if (!busy) onClose() }, width = 440.dp) {
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(18.dp))
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = hapticAction(HapticKind.UI, onClose), enabled = !busy, shapes = ButtonDefaults.shapes()) { Text(str("btn_cancel")) }
            Button(
                onClick = hapticAction(HapticKind.UI, onConfirm), enabled = !busy, shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { if (busy) LoadingIndicator(Modifier.size(24.dp)) else Text(action, fontWeight = FontWeight.Bold) }
        }
    }
}
