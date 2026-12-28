package com.alananasss.kittytune.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.ui.common.EmojiImage
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.hapticAction

/** How much to give an artist. Paying happens in the browser, on SoundCloud's page: see [ArtistSupport]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SupportArtistDialog(
    artist: String,
    offer: SupportOffer,
    opening: Boolean,
    onPay: (Int) -> Unit,
    onClose: () -> Unit,
    /** Leaves the emoji and pays nothing, for those who switched that on. */
    onEmojiOnly: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    var picked by remember { mutableStateOf(offer.presets.firstOrNull()) }
    var typed by remember { mutableStateOf("") }
    val amount = if (typed.isBlank()) picked else offer.amountOf(typed)
    AlertDialog(
        onDismissRequest = onClose,
        icon = {
            Box(Modifier.size(72.dp).background(scheme.primaryContainer, MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
                EmojiImage(SUPPORT_REACTION, 36.dp)
            }
        },
        title = { Text(stringResource(R.string.support_artist, artist), style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (offer.presets.isNotEmpty()) Column {
                    offer.presets.chunked(3).forEach { row ->
                        ExpressiveConnectedButtonGroup(
                            options = row,
                            selectedOption = picked.takeIf { typed.isBlank() },
                            onOptionSelected = { picked = it; typed = "" },
                            fillMaxWidth = true,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 14.dp),
                            uncheckedContainerColor = scheme.surfaceContainerHighest,
                            labelProvider = { Text(offer.written(it), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                TextField(
                    value = typed,
                    onValueChange = { typed = it.take(9) },
                    label = { Text(stringResource(R.string.support_other_amount)) },
                    suffix = { Text(offer.currency) },
                    isError = typed.isNotBlank() && amount == null,
                    supportingText = { Text(stringResource(R.string.support_between, offer.written(offer.min), offer.written(offer.max))) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = scheme.surfaceContainerHighest,
                        unfocusedContainerColor = scheme.surfaceContainerHighest,
                        errorContainerColor = scheme.errorContainer,
                        errorTextColor = scheme.onErrorContainer,
                        errorLabelColor = scheme.onErrorContainer,
                        errorSuffixColor = scheme.onErrorContainer,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        errorIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.support_page_note), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            val height = ButtonDefaults.MediumContainerHeight
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = hapticAction(HapticKind.UI) { amount?.let(onPay) },
                    enabled = amount != null && !opening,
                    shapes = ButtonDefaults.shapesFor(height),
                    contentPadding = ButtonDefaults.contentPaddingFor(height),
                    modifier = Modifier.fillMaxWidth().heightIn(min = height),
                ) {
                    if (opening) LoadingIndicator(Modifier.size(28.dp)) else Text(stringResource(R.string.support_pay), style = ButtonDefaults.textStyleFor(height), textAlign = TextAlign.Center)
                }
                FilledTonalButton(
                    onClick = hapticAction(HapticKind.UI, onEmojiOnly ?: onClose),
                    shapes = ButtonDefaults.shapesFor(height),
                    contentPadding = ButtonDefaults.contentPaddingFor(height),
                    modifier = Modifier.fillMaxWidth().heightIn(min = height),
                ) {
                    Text(if (onEmojiOnly != null) stringResource(R.string.support_emoji_only) else stringResource(R.string.btn_cancel), style = ButtonDefaults.textStyleFor(height), textAlign = TextAlign.Center)
                }
            }
        },
    )
}
