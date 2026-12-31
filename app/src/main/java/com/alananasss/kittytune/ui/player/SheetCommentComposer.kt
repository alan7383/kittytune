package com.alananasss.kittytune.ui.player

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.domain.Comment

internal class SheetCommentComposer(
    private val topLevelState: MutableState<String> = mutableStateOf(""),
) {
    private var draft by mutableStateOf("")
    var reply by mutableStateOf<Comment?>(null)
        private set

    var text: String
        get() = if (reply == null) topLevelState.value else draft
        set(value) {
            if (reply == null) topLevelState.value = value else draft = value
        }

    fun start(comment: Comment) {
        if (reply?.id == comment.id) return
        reply = comment
        draft = comment.user?.username?.trim()?.takeIf { it.isNotEmpty() }?.let { "@$it " }.orEmpty()
    }

    fun cancel() {
        reply = null
        draft = ""
    }

    fun sent(target: Comment?) {
        if (target == null) topLevelState.value = ""
        else if (reply?.id == target.id) cancel()
    }
}
