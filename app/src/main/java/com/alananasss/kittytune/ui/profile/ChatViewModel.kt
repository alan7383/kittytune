    package com.alananasss.kittytune.ui.profile

    import android.app.Application
    import androidx.compose.runtime.getValue
    import androidx.compose.runtime.mutableStateListOf
    import androidx.compose.runtime.mutableStateMapOf
    import androidx.compose.runtime.mutableStateOf
    import androidx.compose.runtime.setValue
    import androidx.lifecycle.AndroidViewModel
    import androidx.lifecycle.viewModelScope
    import com.alananasss.kittytune.data.network.RetrofitClient
    import com.alananasss.kittytune.domain.InboxMessage
    import com.alananasss.kittytune.domain.InboxSender
    import com.alananasss.kittytune.domain.Playlist
    import com.alananasss.kittytune.domain.SendMessageRequest
    import com.alananasss.kittytune.domain.Track
    import com.alananasss.kittytune.domain.User
    import com.google.gson.Gson
    import kotlinx.coroutines.CancellationException
    import kotlinx.coroutines.Job
    import kotlinx.coroutines.delay
    import kotlinx.coroutines.isActive
    import kotlinx.coroutines.launch

    class ChatViewModel(application: Application) : AndroidViewModel(application) {
        private val api = RetrofitClient.create(application)
        private val gson = com.alananasss.kittytune.utils.AppUtils.gson

        val messages = mutableStateListOf<InboxMessage>()
        var isLoading by mutableStateOf(true)
        var isSending by mutableStateOf(false)

        var myUserUrn by mutableStateOf("")
        private var mySender: InboxSender? = null
        var currentConversationId: String? = null

        val linkMetadataCache = mutableStateMapOf<String, Any?>()
        private val metadataRequests = LinkMetadataRequests()

        private var pollingJob: Job? = null

        private val pendingSentUrns = mutableSetOf<String>()

        fun loadMessages(conversationId: String) {
            currentConversationId = conversationId
            stopPolling()

            viewModelScope.launch {
                isLoading = true
                try {
                    val meResponse = api.getMeMobile()
                    val me = meResponse.user
                    myUserUrn = me.urn ?: "soundcloud:users:${me.id}"
                    mySender = InboxSender(urn = myUserUrn, username = me.username.orEmpty(), avatarUrl = me.avatarUrl)

                    val response = api.getConversationMessages(conversationId)
                    messages.clear()
                    pendingSentUrns.clear()
                    messages.addAll(response.collection)

                    startPolling()
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    isLoading = false
                }
            }
        }

        private fun startPolling() {
            if (pollingJob?.isActive == true) return

            pollingJob = viewModelScope.launch {
                val convId = currentConversationId ?: return@launch

                while (isActive) {
                    delay(5000)
                    try {
                        val known = messages.mapTo(hashSetOf()) { it.urn }
                        val incoming = collectMessageUpdates(known - pendingSentUrns, id = { it.urn }) { offset ->
                            api.getConversationMessages(convId, limit = 20, offset = offset).collection
                        }
                        val newMessages = incoming.filter { it.urn !in known }
                        pendingSentUrns.removeAll(incoming.map { it.urn }.toSet())
                        // The API is newest-first; prepend the batch as a whole to retain that order.
                        messages.addAll(0, newMessages)

                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        }

        fun stopPolling() {
            pollingJob?.cancel()
            pollingJob = null
        }

        override fun onCleared() {
            super.onCleared()
            stopPolling()
        }

        fun sendMessage(text: String) {
            val convId = currentConversationId ?: return
            if (text.isBlank()) return

            viewModelScope.launch {
                isSending = true
                stopPolling()

                try {
                    val sentResponse = api.sendMessage(convId, SendMessageRequest(contents = text))

                    val currentTimestamp = java.text.SimpleDateFormat(
                        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US
                    ).apply {
                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                    }.format(java.util.Date())

                    val displayMessage = InboxMessage(
                        urn = sentResponse.urn,
                        content = text,
                        conversationId = convId,
                        sender = mySender,
                        sentAt = currentTimestamp
                    )

                    messages.add(0, displayMessage)
                    pendingSentUrns.add(sentResponse.urn)

                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    isSending = false
                    delay(5500)
                    startPolling()
                }
            }
        }

        fun fetchLinkMetadata(url: String) {
            if (linkMetadataCache.containsKey(url) || !metadataRequests.begin(url)) return
            viewModelScope.launch {
                try {
                    val jsonObject = metadataRequests.retry { api.resolveUrl(url) }
                    val kind = jsonObject.get("kind")?.asString

                    val result: Any? = when (kind) {
                        "track" -> gson.fromJson(jsonObject, Track::class.java)
                        "playlist" -> gson.fromJson(jsonObject, Playlist::class.java)
                        "user" -> gson.fromJson(jsonObject, User::class.java)
                        else -> null
                    }

                    linkMetadataCache[url] = result
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    metadataRequests.finish(url)
                }
            }
        }
    }

