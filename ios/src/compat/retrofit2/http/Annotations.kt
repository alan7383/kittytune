package retrofit2.http

annotation class GET(val value: String = "")
annotation class POST(val value: String = "")
annotation class PUT(val value: String = "")
annotation class PATCH(val value: String = "")
annotation class DELETE(val value: String = "")
annotation class HEAD(val value: String = "")
annotation class Url
annotation class Streaming
annotation class Body
annotation class FormUrlEncoded
annotation class Headers(vararg val value: String)
annotation class Header(val value: String)
annotation class Path(val value: String, val encoded: Boolean = false)
annotation class Query(val value: String, val encoded: Boolean = false)
annotation class QueryMap(val encoded: Boolean = false)
annotation class Field(val value: String, val encoded: Boolean = false)
annotation class FieldMap(val encoded: Boolean = false)
