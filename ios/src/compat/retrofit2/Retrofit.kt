package retrofit2

import android.net.Uri
import com.google.gson.Gson
import com.google.gson.internal.JType
import com.google.gson.internal.apis
import java.io.IOException
import java.lang.Class
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import retrofit2.converter.gson.GsonConverterFactory

class HttpException(private val response: Response<*>) : RuntimeException("HTTP ${response.code()} ${response.message()}") {
    fun code() = response.code()
    fun message() = response.message()
    fun response(): Response<*>? = response
}

class Response<T> internal constructor(private val raw: okhttp3.Response, private val body: T?, private val error: ResponseBody?) {
    val isSuccessful get() = raw.isSuccessful
    fun code() = raw.code
    fun message() = raw.message
    fun headers(): Headers = raw.headers
    fun body(): T? = body
    fun errorBody(): ResponseBody? = error
    fun raw() = raw
}

/** Retrofit's calls, made by the API classes tools/ios/processor generates. */
class Retrofit private constructor(private val base: HttpUrl, private val client: OkHttpClient, private val gson: Gson) {
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> create(api: Class<T>): T = apis.getValue(api.kotlin)(this) as T

    fun call(method: String, path: String, form: Boolean) = ApiCall(method, path, form)

    class Builder {
        private var base: HttpUrl? = null
        private var client = OkHttpClient()
        private var gson = Gson()
        fun baseUrl(url: String) = apply { base = url.toHttpUrl() }
        fun client(client: OkHttpClient) = apply { this.client = client }
        fun addConverterFactory(factory: GsonConverterFactory) = apply { gson = factory.gson }
        fun build() = Retrofit(base!!, client, gson)
    }

    inner class ApiCall(private val method: String, private var path: String, private val form: Boolean) {
        private val request = Request.Builder()
        private val queries = mutableListOf<Triple<String, String, Boolean>>()
        private val fields = FormBody.Builder()
        private var body: RequestBody? = null

        fun url(url: String) { path = url }
        fun path(name: String, value: Any, encoded: Boolean) { path = path.replace("{$name}", if (encoded) value.toString() else Uri.encode(value.toString(), "@:$&+,;=")) }
        fun query(name: String, value: Any?, encoded: Boolean) {
            if (value is Iterable<*>) value.forEach { query(name, it, encoded) } else if (value != null) queries += Triple(name, value.toString(), encoded)
        }
        fun field(name: String, value: Any?) { if (value != null) fields.add(name, value.toString()) }
        fun header(name: String, value: String?) { if (value != null) request.header(name, value) }
        fun body(value: Any?, type: JType) { body = value as? RequestBody ?: gson.toJson(value, type).toRequestBody("application/json; charset=UTF-8".toMediaType()) }

        private suspend fun send(): okhttp3.Response {
            val url = (base.resolve(path) ?: throw IllegalArgumentException("Bad address $path")).newBuilder()
            queries.forEach { (k, v, encoded) -> if (encoded) url.addEncodedQueryParameter(k, v) else url.addQueryParameter(k, v) }
            val content = body ?: if (form) fields.build() else if (method in listOf("POST", "PUT", "PATCH")) ByteArray(0).toRequestBody() else null
            val call = client.newCall(request.url(url.build()).method(method, content).build())
            return suspendCancellableCoroutine { waiting ->
                waiting.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) { if (!waiting.isCompleted) waiting.resumeWithException(e) }
                    override fun onResponse(call: Call, response: okhttp3.Response) { if (!waiting.isCompleted) waiting.resumeWith(Result.success(response)) }
                })
            }
        }

        private fun convert(raw: okhttp3.Response, type: JType): Any? = when (type.kotlin) {
            Unit::class -> Unit
            ResponseBody::class -> raw.body
            String::class -> if (raw.header("Content-Type")?.contains("json") == true) gson.read(com.google.gson.JsonParser.parseString(raw.body.string()), type, null) else raw.body.string()
            else -> if (raw.code == 204 || raw.code == 205) null else gson.read(com.google.gson.JsonParser.parseString(raw.body.string()), type, null)
        }

        suspend fun response(type: JType): Response<Any?> = send().let { if (it.isSuccessful) Response(it, convert(it, type), null) else Response(it, null, it.body) }

        suspend fun body(type: JType): Any = send().let {
            if (!it.isSuccessful) throw HttpException(Response<Any?>(it, null, it.body))
            convert(it, type) ?: throw NullPointerException("Response from ${it.request.url.host}${it.request.url.encodedPath} was null")
        }
    }
}
