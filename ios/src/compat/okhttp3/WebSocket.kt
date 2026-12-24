package okhttp3

import kotlin.concurrent.Volatile
import okio.ByteString
import okio.ByteString.Companion.toByteString
import platform.Foundation.*

interface WebSocket {
    fun request(): Request
    fun queueSize(): Long = 0
    fun send(text: String): Boolean
    fun send(bytes: ByteString): Boolean
    fun close(code: Int, reason: String?): Boolean
    fun cancel()
}

abstract class WebSocketListener {
    open fun onOpen(webSocket: WebSocket, response: Response) = Unit
    open fun onMessage(webSocket: WebSocket, text: String) = Unit
    open fun onMessage(webSocket: WebSocket, bytes: ByteString) = Unit
    open fun onClosing(webSocket: WebSocket, code: Int, reason: String) = Unit
    open fun onClosed(webSocket: WebSocket, code: Int, reason: String) = Unit
    open fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = Unit
}

internal class AppleWebSocket(session: NSURLSession, private val request: Request, private val listener: WebSocketListener) : WebSocket {
    val task: NSURLSessionWebSocketTask = session.webSocketTaskWithRequest(request.toNative())
    @Volatile private var over = false
    /** The listener takes locks its caller may hold: like OkHttp, it is never called from inside a call to this. */
    private val telling = platform.darwin.dispatch_queue_create("kittytune.websocket.listener", null)
    init { task.maximumMessageSize = 16L * 1024 * 1024 }

    fun start() { task.resume(); receive() }
    fun opened() = listener.onOpen(this, Response(request, 101, "Switching Protocols", Headers(emptyList()), ResponseBody(null, ByteArray(0)), null))
    fun closed(code: Int, reason: String) {
        if (over) return
        over = true
        platform.darwin.dispatch_async(telling) { listener.onClosing(this, code, reason); listener.onClosed(this, code, reason) }
    }

    private fun receive(): Unit = task.receiveMessageWithCompletionHandler { message, error ->
        if (over) return@receiveMessageWithCompletionHandler
        if (message == null) {
            // A close from the other side also ends here; its code is then known.
            if (task.closeCode != NSURLSessionWebSocketCloseCodeInvalid) return@receiveMessageWithCompletionHandler closed(task.closeCode.toInt(), "")
            over = true
            return@receiveMessageWithCompletionHandler listener.onFailure(this, okio.IOException(error?.localizedDescription ?: "Closed"), null)
        }
        message.string?.let { listener.onMessage(this, it) } ?: message.data?.let { listener.onMessage(this, it.toByteArray().toByteString()) }
        receive()
    }

    private fun send(message: NSURLSessionWebSocketMessage): Boolean {
        if (over) return false
        task.sendMessage(message) { error -> if (error != null && !over) { over = true; listener.onFailure(this, okio.IOException(error.localizedDescription), null) } }
        return true
    }

    override fun request() = request
    override fun send(text: String) = send(NSURLSessionWebSocketMessage(text))
    override fun send(bytes: ByteString) = send(NSURLSessionWebSocketMessage(bytes.toByteArray().toNSData()))
    override fun close(code: Int, reason: String?): Boolean {
        if (over) return false
        task.cancelWithCloseCode(code.toLong(), reason?.encodeToByteArray()?.toNSData())
        closed(code, reason.orEmpty())
        return true
    }
    override fun cancel() { over = true; task.cancel() }
}
