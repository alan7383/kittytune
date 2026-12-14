package com.alananasss.kittytune.data

/** A whole-file integrated measurement must use one actual decoder format. */
internal class DecodedAudioFormat {
    private var format: Pair<Int, Int>? = null
    fun accept(sampleRate: Int, channels: Int) {
        require(sampleRate > 0 && channels > 0)
        val next = sampleRate to channels
        check(format == null || format == next) { "Decoder format changed during loudness analysis" }
        format = next
    }
}
