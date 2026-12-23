package android.util

import kotlin.io.encoding.Base64 as Codec

object Base64 {
    const val DEFAULT = 0
    const val NO_PADDING = 1
    const val NO_WRAP = 2
    const val URL_SAFE = 8

    fun encodeToString(bytes: ByteArray, flags: Int): String {
        val text = (if (flags and URL_SAFE != 0) Codec.UrlSafe else Codec.Default)
            .withPadding(if (flags and NO_PADDING != 0) Codec.PaddingOption.ABSENT else Codec.PaddingOption.PRESENT).encode(bytes)
        return if (flags and NO_WRAP != 0) text else text.chunked(76).joinToString("") { it + "\n" }
    }

    fun encode(bytes: ByteArray, flags: Int) = encodeToString(bytes, flags).encodeToByteArray()

    fun decode(text: String, flags: Int): ByteArray =
        (if (flags and URL_SAFE != 0) Codec.UrlSafe else Codec.Default).withPadding(Codec.PaddingOption.PRESENT_OPTIONAL).decode(text.filterNot { it.isWhitespace() })

    fun decode(bytes: ByteArray, flags: Int) = decode(bytes.decodeToString(), flags)
}
