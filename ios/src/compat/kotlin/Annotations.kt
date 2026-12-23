package kotlin

@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER)
annotation class JvmStatic
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CONSTRUCTOR)
annotation class JvmOverloads
@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY)
annotation class JvmField
@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY)
annotation class Transient
typealias Volatile = kotlin.concurrent.Volatile
