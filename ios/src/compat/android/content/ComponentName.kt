package android.content

class ComponentName(val packageName: String, val className: String) { constructor(context: Context, type: java.lang.Class<*>) : this(context.packageName, type.name) }
