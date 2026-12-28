package com.alananasss.kittytune.data

import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.core.str
import com.google.gson.JsonParser
import retrofit2.Response

/**
 * Why SoundCloud would not let this account follow somebody: they blocked it, or their page has an age limit. The
 * refusal's body says which, as `{"error_key": "blocked" | "age_restricted" | "age_unknown", "age": 18}`.
 */
internal sealed interface FollowRefusal {
    data object Blocked : FollowRefusal
    data class TooYoung(val age: Int?) : FollowRefusal
    data object AgeUnknown : FollowRefusal

    fun message(name: String): String = when (this) {
        Blocked -> str("follow_refused_blocked", name)
        is TooYoung -> if (age != null) str("follow_refused_age", age, name) else str("follow_refused_age_unknown", name)
        AgeUnknown -> str("follow_refused_age_unknown", name)
    }

    companion object {
        fun of(body: String?): FollowRefusal? = runCatching {
            val json = JsonParser.parseString(body.orEmpty()).asJsonObject
            when (json.get("error_key")?.asString) {
                "blocked" -> Blocked
                "age_restricted" -> TooYoung(json.get("age")?.takeIf { it.isJsonPrimitive }?.asInt)
                "age_unknown" -> AgeUnknown
                else -> null
            }
        }.getOrNull()
    }
}

/** True when the follow went through. A refusal SoundCloud explains is explained in turn. */
internal fun Response<Unit>.followed(name: String?): Boolean {
    if (isSuccessful) return true
    val who = name?.takeIf { it.isNotBlank() } ?: str("comment_anonymous")
    FollowRefusal.of(runCatching { errorBody()?.string() }.getOrNull())?.let { Toaster.show(it.message(who)) }
    return false
}
