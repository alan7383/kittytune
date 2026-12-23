package com.alananasss.kittytune.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.translation.TranslationAsk
import com.alananasss.kittytune.data.translation.TranslationFailure
import com.alananasss.kittytune.data.translation.TranslationLanguages
import com.alananasss.kittytune.data.translation.TranslationProvider
import com.alananasss.kittytune.data.translation.TranslationSettings
import com.alananasss.kittytune.data.translation.TranslationTrigger
import com.alananasss.kittytune.data.translation.Translator
import com.alananasss.kittytune.ui.player.lyrics.LyricsUtils
import com.alananasss.kittytune.util.LanguageDetection
import com.alananasss.kittytune.util.WordGloss
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** One comment's translation, the same wherever comments are shown. */
@Stable
class CommentTranslation internal constructor(private val body: String, val language: String, private val scope: CoroutineScope) {
    private var translated by mutableStateOf<String?>(null)
    private var showsTranslation by mutableStateOf(false)
    internal var offered by mutableStateOf(false)

    var isTranslating by mutableStateOf(false)
        private set
    var failure by mutableStateOf<TranslationFailure?>(null)
        private set
    var provider by mutableStateOf(TranslationProvider.default)
        private set

    /** The foreign words of a comment in the reader's language, each with its meaning. */
    var gloss by mutableStateOf<String?>(null)
        internal set

    /** What to show as the comment: its words, or their translation. */
    val text: String get() = translated?.takeIf { showsTranslation } ?: body
    val isTranslated: Boolean get() = translated != null && showsTranslation
    val canTranslate: Boolean get() = offered && !isTranslating

    fun toggle() {
        if (translated != null) {
            showsTranslation = !showsTranslation
            return
        }
        if (isTranslating) return
        isTranslating = true
        failure = null
        scope.launch {
            val outcome = Translator.translate(listOf(body), language, ask = TranslationAsk.RETRY)
            val answer = outcome.lines[body.trim()]
            isTranslating = false
            provider = outcome.provider
            when {
                answer.isNullOrBlank() -> failure = outcome.failure ?: TranslationFailure.INVALID_RESPONSE
                // The same words again: it was in the reader's language after all.
                LyricsUtils.isDuplicateTranslation(body, answer) -> offered = false
                else -> {
                    translated = answer
                    showsTranslation = true
                }
            }
        }
    }
}

/** Starts over when the translation settings change, so that no comment keeps the old service's words. */
@Composable
fun rememberCommentTranslation(body: String): CommentTranslation {
    val language = Locale.getDefault().toLanguageTag()
    val config by TranslationSettings.config.collectAsState()
    val scope = rememberCoroutineScope()
    val state = remember(body, language, config) { CommentTranslation(body, language, scope) }
    LaunchedEffect(state) {
        withContext(Dispatchers.IO) {
            val mixed = WordGloss.isMixed(body, language)
            val byHand = config.trigger == TranslationTrigger.MANUAL
            // Only offered once the detector has answered, so it never flashes up on a comment in the reader's language.
            state.offered = LanguageDetection.needsTranslation(body, language) || (mixed && byHand)
            if (mixed && !byHand) state.gloss = WordGloss.line(WordGloss.glossFor(body, language)).ifBlank { null }
        }
    }
    return state
}

/** The link under a comment: translate, see the original, or what went wrong with a press to try again. */
@Composable
fun CommentTranslationLink(
    state: CommentTranslation,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelMedium,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    if (state.isTranslating) {
        Text(str("comment_translating"), modifier, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), style = style)
        return
    }
    if (!state.canTranslate) return
    Column {
        state.failure?.let {
            Text(str(it.messageKey, state.provider.label), modifier, MaterialTheme.colorScheme.error, style = style)
        }
        Text(
            text = when {
                state.failure != null -> str("btn_retry")
                state.isTranslated -> str("comment_see_original")
                else -> str("comment_translate", TranslationLanguages.nameOf(TranslationLanguages.base(state.language)))
            },
            style = style,
            color = color,
            fontWeight = if (state.isTranslated) FontWeight.SemiBold else null,
            modifier = Modifier.clip(RoundedCornerShape(4.dp)).hapticClickable { state.toggle() }.then(modifier),
        )
    }
}
