package retrofit2.converter.gson

import com.google.gson.Gson

class GsonConverterFactory private constructor(val gson: Gson) {
    companion object {
        fun create(gson: Gson = Gson()) = GsonConverterFactory(gson)
    }
}
