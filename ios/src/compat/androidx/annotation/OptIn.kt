package androidx.annotation

import kotlin.reflect.KClass

/** AndroidX's own opt-in, which nothing checks on iOS. */
@Retention(AnnotationRetention.SOURCE)
annotation class OptIn(vararg val markerClass: KClass<*>)
