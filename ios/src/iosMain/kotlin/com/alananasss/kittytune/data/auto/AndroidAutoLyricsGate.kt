package com.alananasss.kittytune.data.auto

/** Cars show what the lock screen shows on iOS; there is no Android Auto to detect. */
object AndroidAutoLyricsGate { fun isInCar(carConnectionType: Int): Boolean = false }
