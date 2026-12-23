package java.text

import platform.Foundation.NSString
import platform.Foundation.create
import platform.Foundation.decomposedStringWithCanonicalMapping
import platform.Foundation.decomposedStringWithCompatibilityMapping
import platform.Foundation.precomposedStringWithCanonicalMapping
import platform.Foundation.precomposedStringWithCompatibilityMapping

object Normalizer {
    enum class Form { NFD, NFC, NFKD, NFKC }

    fun normalize(text: CharSequence, form: Form): String = NSString.create(string = text.toString()).run {
        when (form) {
            Form.NFD -> decomposedStringWithCanonicalMapping
            Form.NFC -> precomposedStringWithCanonicalMapping
            Form.NFKD -> decomposedStringWithCompatibilityMapping
            Form.NFKC -> precomposedStringWithCompatibilityMapping
        }
    }
}
