package com.alananasss.kittytune.data.sync

internal fun syncEditBeats(at: Long, device: String, seq: Long, otherAt: Long, otherDevice: String, otherSeq: Long): Boolean =
    when {
        at != otherAt -> at > otherAt
        device != otherDevice -> device > otherDevice
        else -> seq > otherSeq
    }
