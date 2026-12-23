package android.database

import android.os.Bundle

/** Rows of a content provider: iOS has none, so nothing ever hands one out. */
interface Cursor : AutoCloseable {
    val extras: Bundle
    val count: Int
    fun getColumnIndex(name: String): Int
    fun moveToFirst(): Boolean
    fun moveToNext(): Boolean
    fun getString(column: Int): String?
    fun getLong(column: Int): Long
    fun getInt(column: Int): Int
    fun isNull(column: Int): Boolean
}
