package androidx.compose.ui.platform

fun ClipEntry(data: android.content.ClipData): ClipEntry = ClipEntry.withPlainText(data.text)
