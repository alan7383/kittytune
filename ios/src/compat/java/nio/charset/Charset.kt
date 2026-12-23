package java.nio.charset

import platform.CoreFoundation.CFStringConvertEncodingToNSStringEncoding
import platform.CoreFoundation.CFStringConvertIANACharSetNameToEncoding

typealias Charset = kotlin.text.Charset

object StandardCharsets { val UTF_8 get() = Charsets.UTF_8; val US_ASCII get() = Charsets.US_ASCII; val ISO_8859_1 get() = Charsets.ISO_8859_1 }
