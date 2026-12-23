package com.google.zxing.common

class BitMatrix internal constructor(val width: Int, val height: Int, private val dark: (Int, Int) -> Boolean) {
    fun get(x: Int, y: Int) = dark(x, y)
}
