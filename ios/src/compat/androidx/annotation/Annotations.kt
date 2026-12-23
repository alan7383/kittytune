package androidx.annotation

annotation class StringRes
annotation class DrawableRes
annotation class RawRes
annotation class ColorInt
annotation class VisibleForTesting
annotation class MainThread
annotation class WorkerThread
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
annotation class RequiresApi(val value: Int)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
annotation class Keep
