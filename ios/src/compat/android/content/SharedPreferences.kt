package android.content

import platform.Foundation.NSNumber
import platform.Foundation.NSUserDefaults
import platform.Foundation.numberWithBool
import platform.Foundation.numberWithDouble
import platform.Foundation.numberWithInt
import platform.Foundation.numberWithLongLong

interface SharedPreferences {
    val all: Map<String, *>
    fun getString(key: String, defValue: String?): String?
    fun getStringSet(key: String, defValues: Set<String>?): Set<String>?
    fun getInt(key: String, defValue: Int): Int
    fun getLong(key: String, defValue: Long): Long
    fun getFloat(key: String, defValue: Float): Float
    fun getBoolean(key: String, defValue: Boolean): Boolean
    fun contains(key: String): Boolean
    fun edit(): Editor
    fun registerOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener)
    fun unregisterOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener)

    fun interface OnSharedPreferenceChangeListener {
        fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?)
    }

    interface Editor {
        fun putString(key: String, value: String?): Editor
        fun putStringSet(key: String, values: Set<String>?): Editor
        fun putInt(key: String, value: Int): Editor
        fun putLong(key: String, value: Long): Editor
        fun putFloat(key: String, value: Float): Editor
        fun putBoolean(key: String, value: Boolean): Editor
        fun remove(key: String): Editor
        fun clear(): Editor
        fun commit(): Boolean
        fun apply()
    }
}

/** One Android preference file, kept as one NSUserDefaults suite. */
internal class DefaultsPreferences(private val suite: String) : SharedPreferences {
    private val defaults = NSUserDefaults(suiteName = suite)
    private val listeners = mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    // The suite alone: dictionaryRepresentation() would mix in the system's own keys.
    @Suppress("UNCHECKED_CAST")
    override val all: Map<String, *>
        get() = (defaults.persistentDomainForName(suite) as Map<String, *>?).orEmpty().mapValues { (_, v) -> if (v is List<*>) v.toSet() else v }

    override fun getString(key: String, defValue: String?) = defaults.objectForKey(key) as? String ?: defValue
    override fun getStringSet(key: String, defValues: Set<String>?) =
        (defaults.objectForKey(key) as? List<*>)?.filterIsInstance<String>()?.toSet() ?: defValues
    override fun getInt(key: String, defValue: Int) = number(key)?.toInt() ?: defValue
    override fun getLong(key: String, defValue: Long) = number(key)?.toLong() ?: defValue
    override fun getFloat(key: String, defValue: Float) = number(key)?.toFloat() ?: defValue
    override fun getBoolean(key: String, defValue: Boolean) = if (contains(key)) defaults.boolForKey(key) else defValue
    override fun contains(key: String) = defaults.objectForKey(key) != null
    override fun edit(): SharedPreferences.Editor = Edit()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        if (listener !in listeners) listeners += listener
    }
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners -= listener
    }

    private fun number(key: String): Number? = defaults.objectForKey(key) as? Number

    private inner class Edit : SharedPreferences.Editor {
        private val changes = LinkedHashMap<String, Any?>()
        private var clearFirst = false

        private fun put(key: String, value: Any?) = apply { changes[key] = value }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, values: Set<String>?) = put(key, values?.toList())
        override fun putInt(key: String, value: Int) = put(key, NSNumber.numberWithInt(value))
        override fun putLong(key: String, value: Long) = put(key, NSNumber.numberWithLongLong(value))
        override fun putFloat(key: String, value: Float) = put(key, NSNumber.numberWithDouble(value.toDouble()))
        override fun putBoolean(key: String, value: Boolean) = put(key, NSNumber.numberWithBool(value))
        override fun remove(key: String) = put(key, null)
        override fun clear() = apply { clearFirst = true }
        override fun commit(): Boolean { apply(); return true }

        override fun apply() {
            if (clearFirst) defaults.removePersistentDomainForName(suite)
            changes.forEach { (key, value) ->
                if (value == null) defaults.removeObjectForKey(key) else defaults.setObject(value, key)
            }
            changes.keys.forEach { key -> listeners.toList().forEach { it.onSharedPreferenceChanged(this@DefaultsPreferences, key) } }
        }
    }
}
