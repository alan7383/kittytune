package kotlin

object Character {
    fun toChars(code: Int): CharArray = if (code < 0x10000) charArrayOf(code.toChar()) else charArrayOf(((code - 0x10000 shr 10) + 0xD800).toChar(), ((code - 0x10000 and 0x3FF) + 0xDC00).toChar())
    fun codePointAt(text: CharSequence, at: Int): Int {
        val high = text[at]
        return if (high.isHighSurrogate() && at + 1 < text.length && text[at + 1].isLowSurrogate()) ((high.code - 0xD800) shl 10) + (text[at + 1].code - 0xDC00) + 0x10000 else high.code
    }
    fun charCount(code: Int) = if (code < 0x10000) 1 else 2
    fun isDigit(c: Char) = c.isDigit()
    fun isLetter(c: Char) = c.isLetter()
    fun isLetterOrDigit(c: Char) = c.isLetterOrDigit()
    fun isLetterOrDigit(code: Int) = code >= 0x10000 || code.toChar().isLetterOrDigit()
    fun isWhitespace(c: Char) = c.isWhitespace()
    fun isWhitespace(code: Int) = code < 0x10000 && code.toChar().isWhitespace()

    const val NON_SPACING_MARK: Byte = 6
    const val ENCLOSING_MARK: Byte = 7
    const val COMBINING_SPACING_MARK: Byte = 8
    fun getType(code: Int): Int = if (code >= 0x10000) 0 else when (code.toChar().category) {
        CharCategory.NON_SPACING_MARK -> 6; CharCategory.ENCLOSING_MARK -> 7; CharCategory.COMBINING_SPACING_MARK -> 8; else -> 0
    }
    fun isHighSurrogate(c: Char) = c.isHighSurrogate()
    fun isLowSurrogate(c: Char) = c.isLowSurrogate()
    fun isValidCodePoint(code: Int) = code in 0..0x10FFFF

    const val DIRECTIONALITY_LEFT_TO_RIGHT: Byte = 0
    const val DIRECTIONALITY_RIGHT_TO_LEFT: Byte = 1
    const val DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC: Byte = 2
    const val DIRECTIONALITY_OTHER_NEUTRALS: Byte = 13
    const val DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING: Byte = 14
    const val DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE: Byte = 15
    const val DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING: Byte = 16
    const val DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE: Byte = 17
    fun getDirectionality(c: Char): Byte = when (c.code) {
        0x202A -> DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING; 0x202D -> DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE
        0x202B -> DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING; 0x202E -> DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE
        in 0x0590..0x05FF, in 0x07C0..0x085F, in 0xFB1D..0xFB4F, 0x200F -> if (c.isLetter() || c.code == 0x200F) DIRECTIONALITY_RIGHT_TO_LEFT else DIRECTIONALITY_OTHER_NEUTRALS
        in 0x0600..0x07BF, in 0x0860..0x08FF, in 0xFB50..0xFDFF, in 0xFE70..0xFEFE -> if (c.isLetter()) DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC else DIRECTIONALITY_OTHER_NEUTRALS
        else -> if (c.isLetter()) DIRECTIONALITY_LEFT_TO_RIGHT else DIRECTIONALITY_OTHER_NEUTRALS
    }

    enum class UnicodeScript {
        LATIN, GREEK, CYRILLIC, ARMENIAN, HEBREW, ARABIC, DEVANAGARI, BENGALI, TAMIL, THAI, GEORGIAN, HANGUL, HAN, HIRAGANA, KATAKANA, COMMON;
        companion object {
            fun of(code: Int): UnicodeScript {
                var low = 0; var high = scripts.size / 3 - 1
                while (low <= high) {
                    val mid = (low + high) / 2 * 3
                    if (code < scripts[mid]) high = mid / 3 - 1 else if (code > scripts[mid + 1]) low = mid / 3 + 1 else return entries[scripts[mid + 2]]
                }
                return COMMON
            }
        }
    }

    enum class UnicodeBlock {
        HIRAGANA, KATAKANA, CJK_SYMBOLS_AND_PUNCTUATION, OTHER;
        companion object {
            fun of(code: Int): UnicodeBlock = when (code) { in 0x3040..0x309F -> HIRAGANA; in 0x30A0..0x30FF -> KATAKANA; in 0x3000..0x303F -> CJK_SYMBOLS_AND_PUNCTUATION; else -> OTHER }
        }
    }
}

// First and last letter of each run, then its script; generated from the Unicode character names.
private val scripts: IntArray by lazy {
    ("41,5a,0,61,7a,0,aa,aa,0,ba,ba,0,c0,d6,0,d8,f6,0,f8,2af,0,370,374,1,376,377,1,37a,37d,1,37f,37f,1,386,386,1,388,38a,1,38c,38c,1,38e,3a1,1,3a3,3e1,1,3f0,3f5,1,3f7,3ff,1,400,481,2,48a" +
        ",52f,2,531,556,3,559,559,3,560,588,3,5d0,5ea,4,5ef,5f2,4,620,64a,5,66e,66f,5,671,6d3,5,6d5,6d5,5,6e5,6e6,5,6ee,6ef,5,6fa,6fc,5,6ff,6ff,5,750,77f,5,870,887,5,889,88e,5,8a0,8c9,5,904" +
        ",939,6,93d,93d,6,950,950,6,958,961,6,971,97f,6,980,980,7,985,98c,7,98f,990,7,993,9a8,7,9aa,9b0,7,9b2,9b2,7,9b6,9b9,7,9bd,9bd,7,9ce,9ce,7,9dc,9dd,7,9df,9e1,7,9f0,9f1,7,9fc,9fc,7,b83" +
        ",b83,8,b85,b8a,8,b8e,b90,8,b92,b95,8,b99,b9a,8,b9c,b9c,8,b9e,b9f,8,ba3,ba4,8,ba8,baa,8,bae,bb9,8,bd0,bd0,8,e01,e30,9,e32,e33,9,e40,e46,9,10a0,10c5,10,10c7,10c7,10,10cd,10cd,10,10d0" +
        ",10fa,10,10fd,10ff,10,1100,11ff,11,1c80,1c88,2,1c90,1cba,10,1cbd,1cbf,10,1d00,1d25,0,1d26,1d2a,1,1d2b,1d2b,2,1d62,1d65,0,1d66,1d6a,1,1d6b,1d77,0,1d79,1d9a,0,1e00,1eff,0,1f00,1f15,1" +
        ",1f18,1f1d,1,1f20,1f45,1,1f48,1f4d,1,1f50,1f57,1,1f59,1f59,1,1f5b,1f5b,1,1f5d,1f5d,1,1f5f,1f7d,1,1f80,1fb4,1,1fb6,1fbc,1,1fbe,1fbe,1,1fc2,1fc4,1,1fc6,1fcc,1,1fd0,1fd3,1,1fd6,1fdb,1" +
        ",1fe0,1fec,1,1ff2,1ff4,1,1ff6,1ffc,1,2090,209c,0,2184,2184,0,2c60,2c7c,0,2c7e,2c7f,0,2d00,2d25,10,2d27,2d27,10,2d2d,2d2d,10,2f00,2fd5,12,3005,3005,12,3007,3007,12,3041,3096,13,309d" +
        ",309f,13,30a1,30fa,14,30fd,30ff,14,3131,318e,11,31f0,31ff,14,3400,4dbf,12,4e00,9fff,12,a640,a66e,2,a67f,a69b,2,a722,a76f,0,a771,a787,0,a78b,a7ca,0,a7d0,a7d1,0,a7d3,a7d3,0,a7d5,a7d9" +
        ",0,a7f5,a7f7,0,a7fa,a7ff,0,a8f2,a8f7,6,a8fb,a8fb,6,a8fd,a8fe,6,a960,a97c,11,ab30,ab5a,0,ab60,ab64,0,ab65,ab65,1,ab66,ab68,0,ac00,d7a3,11,d7b0,d7c6,11,d7cb,d7fb,11,f900,faff,12,fb00" +
        ",fb06,0,fb13,fb17,3,fb1d,fb1d,4,fb1f,fb28,4,fb2a,fb36,4,fb38,fb3c,4,fb3e,fb3e,4,fb40,fb41,4,fb43,fb44,4,fb46,fb4f,4,fb50,fbb1,5,fbd3,fd3d,5,fd50,fd8f,5,fd92,fdc7,5,fdf0,fdfb,5,fe70" +
        ",fe74,5,fe76,fefc,5,ff21,ff3a,0,ff41,ff5a,0,ff66,ff6f,14,ff71,ff9f,14,ffa0,ffbe,11,ffc2,ffc7,11,ffca,ffcf,11,ffd2,ffd7,11,ffda,ffdc,11,1aff0,1aff3,14,1aff5,1affb,14,1affd,1affe,14," +
        "1b000,1b000,14,1b001,1b001,13,1b11f,1b11f,13,1b120,1b122,14,1b132,1b132,13,1b150,1b152,13,1b155,1b155,14,1b164,1b167,14,1df00,1df1e,0,1df25,1df2a,0,1e051,1e06a,2,1ee00,1ee03,5,1ee0" +
        "5,1ee1f,5,1ee21,1ee22,5,1ee24,1ee24,5,1ee27,1ee27,5,1ee29,1ee32,5,1ee34,1ee37,5,1ee39,1ee39,5,1ee3b,1ee3b,5,1ee42,1ee42,5,1ee47,1ee47,5,1ee49,1ee49,5,1ee4b,1ee4b,5,1ee4d,1ee4f,5,1e" +
        "e51,1ee52,5,1ee54,1ee54,5,1ee57,1ee57,5,1ee59,1ee59,5,1ee5b,1ee5b,5,1ee5d,1ee5d,5,1ee5f,1ee5f,5,1ee61,1ee62,5,1ee64,1ee64,5,1ee67,1ee6a,5,1ee6c,1ee72,5,1ee74,1ee77,5,1ee79,1ee7c,5," +
        "1ee7e,1ee7e,5,1ee80,1ee89,5,1ee8b,1ee9b,5,1eea1,1eea3,5,1eea5,1eea9,5,1eeab,1eebb,5,20000,323af,12").split(',').let { all -> IntArray(all.size) { all[it].toInt(if (it % 3 == 2) 10 else 16) } }
}
