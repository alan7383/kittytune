package android.content

class ContentValues { internal val map = HashMap<String, Any?>(); fun put(name: String, value: Any?) { map[name] = value }; fun clear() = map.clear() }
