package com.alananasss.kittytune.data

import java.io.File

internal fun safeMusicSubdirectory(name: String?): String {
    val clean = name.orEmpty().replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(80)
    return if (clean.isBlank() || clean == "." || clean == "..") "" else "$clean/"
}

internal fun legacyDownloadFile(path: String, ownedRoots: List<File>): File? {
    if (path.isBlank() || path.contains("://")) return null
    val file = File(path).canonicalFile
    return file.takeIf { candidate -> ownedRoots.any { root ->
        candidate.toPath().startsWith(root.canonicalFile.toPath()) && candidate != root.canonicalFile
    } }
}

internal fun audioMimeForExtension(extension: String): String = when (extension.lowercase()) {
    "flac" -> "audio/flac"
    "m4a", "mp4" -> "audio/mp4"
    "ogg", "opus" -> "audio/ogg"
    "wav" -> "audio/wav"
    "aac" -> "audio/aac"
    else -> "audio/mpeg"
}
