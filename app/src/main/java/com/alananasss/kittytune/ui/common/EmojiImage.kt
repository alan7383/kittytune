package com.alananasss.kittytune.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.alananasss.kittytune.R

/** Twemoji artwork by emoji: the reactions of Together, and the two more SoundCloud offers on a track. */
private val emojiDrawables = mapOf(
    "❤️" to R.drawable.twemoji_heart,
    "🔥" to R.drawable.twemoji_fire,
    "🐾" to R.drawable.twemoji_paws,
    "🎉" to R.drawable.twemoji_party,
    "🐱" to R.drawable.twemoji_cat,
    "🤤" to R.drawable.twemoji_drooling,
    "🤯" to R.drawable.twemoji_mind_blown,
    "😂" to R.drawable.twemoji_laughing,
    "😍" to R.drawable.twemoji_heart_eyes,
    "🫠" to R.drawable.twemoji_melting,
    "💀" to R.drawable.twemoji_skull,
    "✨" to R.drawable.twemoji_sparkles,
    "👏" to R.drawable.twemoji_clap,
    "🥹" to R.drawable.twemoji_holding_tears,
)

/** A reaction, drawn the same on every phone instead of with the phone's own emoji font. */
@Composable
internal fun EmojiImage(emoji: String, size: Dp, modifier: Modifier = Modifier, contentDescription: String? = emoji) {
    val drawable = emojiDrawables[emoji]
    if (drawable != null) {
        Image(painterResource(drawable), contentDescription = contentDescription, modifier = modifier.size(size))
    } else {
        Text(emoji, fontSize = with(LocalDensity.current) { (size * 0.8f).toSp() }, modifier = modifier)
    }
}

/** [text] with [emoji] drawn as in [EmojiImage] wherever it is written. */
@Composable
internal fun EmojiText(text: String, emoji: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    val size = style.fontSize * 1.25f
    Text(
        text = buildAnnotatedString {
            text.split(emoji).forEachIndexed { index, part ->
                if (index > 0) appendInlineContent(emoji, emoji)
                append(part)
            }
        },
        inlineContent = mapOf(
            emoji to InlineTextContent(Placeholder(size, size, PlaceholderVerticalAlign.TextCenter)) { Image(painterResource(emojiDrawables.getValue(emoji)), contentDescription = emoji, modifier = Modifier.fillMaxSize()) },
        ),
        style = style,
        color = color,
        textAlign = textAlign,
        modifier = modifier,
    )
}
