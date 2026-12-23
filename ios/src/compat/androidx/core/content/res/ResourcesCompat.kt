package androidx.core.content.res

import android.content.Context
import android.graphics.Typeface

object ResourcesCompat { fun getFont(context: Context, id: Int): Typeface? = Typeface.createFromFile(java.io.File("${platform.Foundation.NSBundle.mainBundle.resourcePath}/font/${com.alananasss.kittytune.fontResourceNames[id - 0x40000]}")) }
