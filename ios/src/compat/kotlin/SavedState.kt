package kotlin

import androidx.savedstate.SavedState
import androidx.savedstate.read

// A destination's arguments, read the way Android's Bundle is.
fun SavedState.getString(key: String): String? = read { if (contains(key) && !isNull(key)) getString(key) else null }
fun SavedState.getString(key: String, otherwise: String): String = getString(key) ?: otherwise
fun SavedState.getInt(key: String, otherwise: Int = 0): Int = read { if (contains(key)) getInt(key) else otherwise }
fun SavedState.getLong(key: String, otherwise: Long = 0): Long = read { if (contains(key)) getLong(key) else otherwise }
fun SavedState.getBoolean(key: String, otherwise: Boolean = false): Boolean = read { if (contains(key)) getBoolean(key) else otherwise }
