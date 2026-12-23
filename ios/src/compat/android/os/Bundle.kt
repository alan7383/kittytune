package android.os

class Bundle() {
    private val values = LinkedHashMap<String, Any?>()
    constructor(other: Bundle) : this() { values.putAll(other.values) }
    fun containsKey(key: String) = key in values
    fun keySet(): Set<String> = values.keys
    val isEmpty get() = values.isEmpty()
    fun remove(key: String) { values.remove(key) }
    fun putAll(other: Bundle) { values.putAll(other.values) }
    fun putString(key: String, value: String?) { values[key] = value }
    fun putInt(key: String, value: Int) { values[key] = value }
    fun putLong(key: String, value: Long) { values[key] = value }
    fun putFloat(key: String, value: Float) { values[key] = value }
    fun putDouble(key: String, value: Double) { values[key] = value }
    fun putBoolean(key: String, value: Boolean) { values[key] = value }
    fun putBundle(key: String, value: Bundle?) { values[key] = value }
    fun getString(key: String): String? = values[key] as? String
    fun getString(key: String, fallback: String): String = getString(key) ?: fallback
    fun getInt(key: String, fallback: Int = 0) = values[key] as? Int ?: fallback
    fun getLong(key: String, fallback: Long = 0) = values[key] as? Long ?: fallback
    fun getFloat(key: String, fallback: Float = 0f) = values[key] as? Float ?: fallback
    fun getDouble(key: String, fallback: Double = 0.0) = values[key] as? Double ?: fallback
    fun getBoolean(key: String, fallback: Boolean = false) = values[key] as? Boolean ?: fallback
    fun getBundle(key: String): Bundle? = values[key] as? Bundle
    companion object { val EMPTY = Bundle() }
}
