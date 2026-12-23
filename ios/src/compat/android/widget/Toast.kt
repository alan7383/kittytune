package android.widget

import android.content.Context
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow

/** iOS has no toast: the root view shows [messages] itself. */
class Toast private constructor(val text: String, val duration: Int) {
    fun show() { messages.tryEmit(this) }

    companion object {
        const val LENGTH_SHORT = 0
        const val LENGTH_LONG = 1
        val messages = MutableSharedFlow<Toast>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        fun makeText(context: Context, text: CharSequence?, duration: Int) = Toast(text.toString(), duration)
        fun makeText(context: Context, id: Int, duration: Int) = Toast(context.getString(id), duration)
    }
}
