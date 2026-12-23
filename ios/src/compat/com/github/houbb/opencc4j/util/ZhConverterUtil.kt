package com.github.houbb.opencc4j.util

import platform.Foundation.NSString
import platform.Foundation.stringByApplyingTransform

/** The system's own (ICU) conversion between the two Chinese scripts. */
object ZhConverterUtil {
    fun toSimple(text: String): String = convert(text, "Hant-Hans")
    fun toTraditional(text: String): String = convert(text, "Hans-Hant")
    @Suppress("CAST_NEVER_SUCCEEDS")
    private fun convert(text: String, how: String) = (text as NSString).stringByApplyingTransform(how, false) ?: text
}
