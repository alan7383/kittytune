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

internal class OneRow(private val values: Map<String, Any?>) : Cursor {
    private val names = values.keys.toList()
    private var at = -1
    override val extras = Bundle()
    override val count = 1
    override fun getColumnIndex(name: String) = names.indexOf(name)
    override fun moveToFirst(): Boolean { at = 0; return true }
    override fun moveToNext() = ++at == 0
    override fun getString(column: Int) = values[names[column]]?.toString()
    override fun getLong(column: Int) = (values[names[column]] as? Number)?.toLong() ?: 0
    override fun getInt(column: Int) = getLong(column).toInt()
    override fun isNull(column: Int) = values[names[column]] == null
    override fun close() = Unit
}
