package android.view

object Gravity { const val BOTTOM = 80; const val TOP = 48; const val CENTER = 17 }
interface ViewParent { val parent: ViewParent? }
object ViewConfiguration { fun getLongPressTimeout() = 500; fun getDoubleTapTimeout() = 300; fun getTapTimeout() = 100 }
