package com.alananasss.kittytune.data
import java.io.IOException
import java.io.OutputStream

internal fun writeBackupOutput(output: OutputStream?, json: String) {
    (output ?: throw IOException("Cannot open backup destination")).use {
        it.write(json.toByteArray(Charsets.UTF_8))
    }
}
