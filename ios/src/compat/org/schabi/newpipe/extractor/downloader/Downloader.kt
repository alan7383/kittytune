package org.schabi.newpipe.extractor.downloader

class Request(private val method: String, private val url: String, private val headers: Map<String, List<String>>, private val data: ByteArray?) {
    fun httpMethod() = method
    fun url() = url
    fun headers() = headers
    fun dataToSend() = data
}
class Response(private val code: Int, private val message: String?, private val headers: Map<String, List<String>>, private val body: String?, private val latestUrl: String?) {
    fun responseCode() = code
    fun responseMessage() = message
    fun responseHeaders() = headers
    fun responseBody() = body.orEmpty()
    fun latestUrl() = latestUrl
}
abstract class Downloader { abstract fun execute(request: Request): Response }
