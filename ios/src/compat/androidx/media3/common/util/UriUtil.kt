package androidx.media3.common.util

object UriUtil { fun resolve(base: String, reference: String): String = platform.Foundation.NSURL.URLWithString(reference, platform.Foundation.NSURL.URLWithString(base))?.absoluteString ?: reference }
