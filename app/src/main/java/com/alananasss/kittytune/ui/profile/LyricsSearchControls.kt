package com.alananasss.kittytune.ui.profile

import androidx.annotation.StringRes
import com.alananasss.kittytune.R

internal data class LyricsSearchControl(
    @StringRes val title: Int,
    @StringRes val description: Int?,
    val key: String,
    val sectionIndex: Int,
    val keywords: List<String>,
)

internal val lyricsSearchControls = listOf(
    LyricsSearchControl(R.string.pref_lyrics_font_title, null, "pref_lyrics_font_title", 1, listOf("lyrics font", "typeface", "typography")),
    LyricsSearchControl(R.string.pref_lyrics_size, null, "pref_lyrics_size", 1, listOf("lyrics size", "font size", "text size")),
    LyricsSearchControl(R.string.pref_lyrics_align, null, "pref_lyrics_align", 1, listOf("lyrics alignment", "center", "align")),
    LyricsSearchControl(R.string.pref_lyrics_line_blur_title, R.string.pref_lyrics_line_blur_desc, "pref_lyrics_line_blur_title", 1, listOf("lyrics blur")),
    LyricsSearchControl(R.string.pref_lyrics_line_spacing_title, null, "pref_lyrics_line_spacing_title", 1, listOf("line spacing", "lyrics spacing")),
    LyricsSearchControl(R.string.pref_lyrics_active_scale_title, null, "pref_lyrics_active_scale_title", 1, listOf("active line size", "lyrics scale")),
    LyricsSearchControl(R.string.pref_lyrics_horizontal_margin_title, null, "pref_lyrics_horizontal_margin_title", 1, listOf("lyrics margin", "padding")),
    LyricsSearchControl(R.string.pref_lyrics_vertical_offset_title, null, "pref_lyrics_vertical_offset_title", 1, listOf("lyrics vertical offset", "lyrics position")),
    LyricsSearchControl(R.string.pref_lyrics_word_sync, R.string.pref_lyrics_word_sync_sub, "pref_lyrics_word_sync", 2, listOf("word sync", "karaoke", "word timing")),
    LyricsSearchControl(R.string.pref_lyrics_duet_title, R.string.pref_lyrics_duet_desc, "pref_lyrics_duet_title", 2, listOf("duet", "singers", "voices")),
    LyricsSearchControl(R.string.pref_lyrics_backing_title, R.string.pref_lyrics_backing_sub, "pref_lyrics_backing_title", 2, listOf("backing vocals", "choeurs", "chœurs")),
    LyricsSearchControl(R.string.pref_lyrics_reveal_words_title, R.string.pref_lyrics_reveal_words_sub, "pref_lyrics_reveal_words_title", 2, listOf("reveal words", "karaoke words")),
    LyricsSearchControl(R.string.pref_lyrics_line_animation, R.string.pref_lyrics_line_animation_sub, "pref_lyrics_line_animation", 2, listOf("sweep", "dégradé", "karaoké")),
    LyricsSearchControl(R.string.pref_instrumental_indicator, R.string.pref_instrumental_indicator_sub, "pref_instrumental_indicator", 2, listOf("interlude", "breathing dots", "points", "vague")),
    LyricsSearchControl(R.string.pref_lyrics_romanization, R.string.pref_lyrics_romanization_sub, "pref_lyrics_romanization", 2, listOf("romanization", "transliteration")),
    LyricsSearchControl(R.string.pref_lyrics_translation_title, R.string.pref_lyrics_translation_sub, "pref_lyrics_translation_title", 2, listOf("lyrics translation", "translate", "traduction")),
)
