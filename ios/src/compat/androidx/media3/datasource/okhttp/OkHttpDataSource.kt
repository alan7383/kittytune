package androidx.media3.datasource.okhttp

import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import okhttp3.OkHttpClient

class OkHttpDataSource private constructor() {
    class Factory(private val client: OkHttpClient) : DataSource.Factory {
        private val headers = LinkedHashMap<String, String>()
        fun setUserAgent(value: String?) = apply { value?.let { headers["User-Agent"] = it } }
        fun setDefaultRequestProperties(value: Map<String, String>) = apply { headers.putAll(value) }
        override fun createDataSource(): DataSource = DefaultHttpDataSource(client, headers.toMap())
    }
}
