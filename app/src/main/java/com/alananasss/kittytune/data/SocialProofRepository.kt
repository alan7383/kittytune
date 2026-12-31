package com.alananasss.kittytune.data

import android.content.Context
import android.util.Log
import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

object SocialProofRepository {
    private const val TAG = "SocialProofRepo"
    private var api: SoundCloudApi? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val _socialLikersMap = MutableStateFlow<Map<Long, List<User>>>(emptyMap())
    val socialLikersMap: StateFlow<Map<Long, List<User>>> = _socialLikersMap.asStateFlow()

    private val requestedTrackIds = ConcurrentHashMap.newKeySet<Long>()
    private val pendingBatchIds = ConcurrentHashMap.newKeySet<Long>()
    private var batchJob: Job? = null

    @Volatile private var myUrn: String? = null

    private fun getApi(): SoundCloudApi {
        if (api == null) {
            val context = try {
                KittyTuneApp.instance.applicationContext
            } catch (e: Exception) {
                null
            }
            if (context != null) {
                api = RetrofitClient.create(context)
            }
        }
        return api ?: throw IllegalStateException("SoundCloudApi not initialized")
    }

    fun init(context: Context) {
        if (api == null) {
            api = RetrofitClient.create(context.applicationContext)
        }
    }

    @Synchronized
    fun clear() {
        myUrn = null
        _socialLikersMap.value = emptyMap()
        requestedTrackIds.clear()
        pendingBatchIds.clear()
        val oldJob = batchJob
        batchJob = null
        oldJob?.cancel()
    }

    fun getLikersForTrack(trackId: Long): List<User>? {
        return _socialLikersMap.value[trackId]
    }

    @Synchronized
    fun putLikersForTrack(trackId: Long, users: List<User>) {
        if (trackId <= 0) return
        requestedTrackIds.add(trackId)
        val current = _socialLikersMap.value.toMutableMap()
        current[trackId] = users
        _socialLikersMap.value = current
    }

    fun requestSocialProof(trackId: Long) {
        if (trackId <= 0) return
        if (requestedTrackIds.contains(trackId)) return
        requestSocialProof(listOf(trackId))
    }

    @Synchronized
    fun requestSocialProof(trackIds: List<Long>) {
        for (id in trackIds) {
            if (id > 0 && requestedTrackIds.add(id)) pendingBatchIds.add(id)
        }
        scheduleBatchFetch()
    }

    // One owner drains the queue. Arrivals during HTTP must not cancel an in-flight batch.
    private fun scheduleBatchFetch() {
        if (batchJob != null || pendingBatchIds.isEmpty()) return
        val owner = scope.launch(start = CoroutineStart.LAZY) {
            delay(60)
            while (isActive) {
                val ids = synchronized(this@SocialProofRepository) {
                    if (batchJob !== coroutineContext[Job]) return@launch
                    pendingBatchIds.take(50).also { pendingBatchIds.removeAll(it.toSet()) }
                }
                if (ids.isEmpty()) return@launch
                processBatch(ids)
            }
        }
        batchJob = owner
        owner.invokeOnCompletion {
            synchronized(this) {
                if (batchJob === owner) {
                    batchJob = null
                    scheduleBatchFetch()
                }
            }
        }
        owner.start()
    }

    private suspend fun processBatch(idsToFetch: List<Long>) {
        val owner = currentCoroutineContext()[Job]
        try {
            val activeApi = try {
                getApi()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to get API instance", e)
                synchronized(this) { if (batchJob === owner) requestedTrackIds.removeAll(idsToFetch.toSet()) }
                return
            }

            if (myUrn == null) {
                val myId = try {
                    activeApi.getMePreferMobile().id
                } catch (e: Exception) {
                    0L
                }
                synchronized(this) {
                    if (batchJob !== owner) return
                    myUrn = if (myId > 0) "soundcloud:users:$myId" else ""
                }
            }

            val query = """
                query RelatedLikersForTracks(${'$'}input: AllTracksInput!) {
                    allTracks(allTracksInput: ${'$'}input) {
                       urn
                       relatedLikers {
                         users {
                           urn
                           username
                           avatarUrl
                           verified
                         }
                       }
                    }
                }
            """.trimIndent()

            val request = RelatedLikersRequest(
                query = query,
                variables = RelatedLikersVariables(
                    input = RelatedLikersInput(
                        trackKeys = idsToFetch.map { RelatedLikersTrackKey(urn = "soundcloud:tracks:$it") }
                    )
                )
            )

            val response: RelatedLikersResponse = activeApi.getRelatedLikersGraphQL(request)
            val currentMap = mutableMapOf<Long, List<User>>()

            val allTracksList = response.data?.allTracks
            if (allTracksList != null) {
                for (trackNode in allTracksList) {
                    val trackUrn = trackNode.urn ?: continue
                    val trackId = trackUrn.substringAfterLast(':').toLongOrNull() ?: continue
                    val rawUsers = trackNode.relatedLikers?.users.orEmpty()
                    val users = rawUsers
                        .filter { !it.urn.isNullOrEmpty() && it.urn != myUrn }
                        .mapNotNull { u ->
                            val userId = u.urn?.substringAfterLast(':')?.toLongOrNull() ?: 0L
                            if (userId > 0 && !u.username.isNullOrEmpty()) {
                                User(
                                    id = userId,
                                    username = u.username,
                                    avatarUrl = u.avatarUrl,
                                    verified = u.verified ?: false,
                                    urn = u.urn
                                )
                            } else null
                        }

                    currentMap[trackId] = users
                }
            } else {
                Log.w(TAG, "No allTracks returned for batch $idsToFetch. Errors: ${response.errors}")
            }

            synchronized(this) {
                if (batchJob !== owner) return
                if (currentMap.isNotEmpty()) _socialLikersMap.value = _socialLikersMap.value + currentMap
                for (id in idsToFetch) if (id !in currentMap) requestedTrackIds.remove(id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching social proof batch $idsToFetch", e)
            synchronized(this) { if (batchJob === owner) requestedTrackIds.removeAll(idsToFetch.toSet()) }
        }

    }
}
