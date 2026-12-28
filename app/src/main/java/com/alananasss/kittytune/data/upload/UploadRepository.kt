package com.alananasss.kittytune.data.upload

import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.fetchTrackByIdMobile
import com.alananasss.kittytune.domain.Track
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.File
import java.util.concurrent.TimeUnit

class UploadRepository {

    private val api = RetrofitClient.create(KittyTuneApp.instance)
    private val s3HttpClient = com.alananasss.kittytune.data.network.ProxyManager.configureOkHttpClient(
        OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.MINUTES)
            .writeTimeout(10, TimeUnit.MINUTES)
            .retryOnConnectionFailure(true),
        KittyTuneApp.instance
    ).build()

    suspend fun checkEligibility(): Result<UploadEligibilityResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                api.getUploadEligibility()
            }
        }

    suspend fun fetchUploadPolicy(fileName: String, fileSize: Long): Result<UploadPolicyResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                api.fetchUploadPolicy(UploadPolicyRequest(filename = fileName, filesize = fileSize))
            }
        }

    suspend fun uploadFileToS3(
        file: File,
        policy: UploadPolicyResponse,
        onProgress: (Float) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val contentType = policy.headers["Content-Type"]
                ?: policy.headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
                ?: "audio/mpeg"

            val mediaType = contentType.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()

            val progressBody = ProgressRequestBody(
                file = file,
                mediaType = mediaType,
                onProgress = onProgress
            )

            val requestBuilder = Request.Builder().url(policy.url)
            policy.headers.forEach { (key, value) -> requestBuilder.header(key, value) }

            val method = when (policy.method.uppercase()) {
                "POST" -> "POST"
                else -> "PUT"
            }
            val request = requestBuilder.method(method, progressBody).build()

            val response = suspendCancellableCoroutine<okhttp3.Response> { continuation ->
                val call = s3HttpClient.newCall(request)
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }

                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                        continuation.resume(response) { _, value, _ -> value.close() }
                    }
                })
            }
            if (!response.isSuccessful) {
                val body = response.body.string()
                response.close()
                throw Exception("HTTP ${response.code}: $body")
            }
            response.close()
            Result.success(policy.uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createTrack(
        uid: String,
        metadata: UploadMetadata,
        originalFilename: String
    ): Result<CreatedTrackResult> = withContext(Dispatchers.IO) {
        runCatching {
            val trackInputData = metadata.toTrackInput(originalFilename)
            val payload = CreateTrackInputPayload(uid = uid, trackInput = trackInputData)
            val request = CreateTrackGraphQlRequest(
                variables = CreateTrackVariables(createTrackInput = payload)
            )

            val response = api.createTrackGraphQl(request)

            val errors = response.errors
            if (!errors.isNullOrEmpty()) {
                throw Exception(errors.joinToString { it.message })
            }

            response.data?.createTrack
                ?: throw Exception("Empty track creation response")
        }
    }

    suspend fun createTranscoding(uid: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = api.createTranscodingGraphQl(
                    CreateTranscodingGraphQlRequest(
                        variables = TranscodingInputVariables(input = TranscodingUidInput(uid = uid))
                    )
                )
                val errors = response.errors
                if (!errors.isNullOrEmpty()) {
                    throw Exception(errors.joinToString { it.message })
                }
                Unit
            }
        }

    /** The state, and how far it is in percent when SoundCloud says. */
    fun pollTranscodingStatus(uid: String): Flow<Pair<TranscodingStatus, Int?>> = flow {
        var attempts = 0
        val maxAttempts = 120
        while (attempts < maxAttempts) {
            val response = runCatching {
                api.getTranscodingStatusGraphQl(
                    TranscodingStatusGraphQlRequest(
                        variables = TranscodingInputVariables(input = TranscodingUidInput(uid = uid))
                    )
                )
            }.getOrNull()

            val status = TranscodingStatus.from(
                response?.data?.transcodingStatus?.status
            )
            emit(status to response?.data?.transcodingStatus?.percentage)

            when (status) {
                TranscodingStatus.FINISHED, TranscodingStatus.FAILURE -> return@flow
                else -> {
                    delay(3_000L)
                    attempts++
                }
            }
        }
        emit(TranscodingStatus.FAILURE to null)
    }.flowOn(Dispatchers.IO)

    suspend fun uploadArtwork(trackUrnOrId: String, jpegBase64: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = ArtworkUploadRequest(imageData = jpegBase64)
                val cleanId = trackUrnOrId.substringAfterLast(":")
                val trackUrn = "soundcloud:tracks:$cleanId"
                val response = api.uploadTrackArtwork(trackUrn, body)
                if (!response.isSuccessful) {
                    val errorBody = response.errorBody()?.string()
                    throw Exception("Artwork upload failed: ${response.code()} - $errorBody")
                }
                Unit
            }
        }

    suspend fun getEditableTrack(trackUrn: String): Result<EditableTrackItemData?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fullUrn = if (trackUrn.startsWith("soundcloud:tracks:")) trackUrn else "soundcloud:tracks:$trackUrn"
                val request = FetchEditableTrackGraphQlRequest(
                    variables = FetchEditableTrackVariables(
                        allTracksInput = FetchEditableTrackInputWrapper(
                            trackKeys = FetchEditableTrackKeys(urn = fullUrn)
                        )
                    )
                )
                val response = api.fetchEditableTrackGraphQl(request)
                val errors = response.errors
                if (!errors.isNullOrEmpty()) {
                    throw Exception(errors.joinToString { it.message })
                }
                response.data?.allTracks?.firstOrNull()
            }
        }

    /** The track as the web site has it, with the rights and caption the editor's query does not know. */
    suspend fun getWebTrack(trackId: Long): com.google.gson.JsonObject? = withContext(Dispatchers.IO) {
        try {
            api.getJson("https://api-v2.soundcloud.com/tracks/$trackId?representation=owner")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getTrackById(trackIdOrUrn: String): Result<Track?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanId = trackIdOrUrn.substringAfterLast(":")
                cleanId.toLongOrNull()?.let { api.fetchTrackByIdMobile(it) }
            }
        }

    suspend fun editTrack(
        trackUrn: String,
        metadata: UploadMetadata,
        before: UploadMetadata,
        replacingUid: String? = null,
        replacingFilename: String? = null
    ): Result<CreatedTrackResult> = withContext(Dispatchers.IO) {
        runCatching {
            val trackInputData = metadata.toTrackInput(replacingFilename, before)
            val fullUrn = if (trackUrn.startsWith("soundcloud:tracks:")) trackUrn else "soundcloud:tracks:$trackUrn"
            val payload = EditTrackInputPayload(
                urn = fullUrn,
                trackInput = trackInputData,
                replacingUid = replacingUid?.takeIf { it.isNotBlank() },
                replacingOriginalFilename = replacingFilename?.takeIf { it.isNotBlank() }
            )
            val request = EditTrackGraphQlRequest(
                variables = EditTrackVariables(trackEditInput = payload)
            )

            val response = api.editTrackGraphQl(request)

            val errors = response.errors
            if (!errors.isNullOrEmpty()) {
                throw Exception(errors.joinToString { it.message })
            }

            response.data?.editTrack
                ?: CreatedTrackResult(urn = fullUrn)
        }
    }

    /** Changes who can listen to a track, and nothing else: SoundCloud keeps every field it is not sent. */
    suspend fun changeAccess(trackId: Long, access: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = EditTrackInputPayload(urn = "soundcloud:tracks:$trackId", trackInput = TrackInputData(shareAccess = access))
            val errors = api.editTrackGraphQl(EditTrackGraphQlRequest(variables = EditTrackVariables(trackEditInput = payload))).errors
            if (!errors.isNullOrEmpty()) throw Exception(errors.joinToString { it.message })
        }
    }

    /** Changes only what is given. [change] is told what the track says now, and answers what it should say. */
    suspend fun changeDetails(trackId: Long, change: (EditableTrackItemData) -> TrackInputData, artworkJpeg: String?): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val urn = "soundcloud:tracks:$trackId"
            val now = getEditableTrack(urn).getOrThrow() ?: error("no such track")
            val input = change(now)
            if (input != TrackInputData()) {
                val errors = api.editTrackGraphQl(EditTrackGraphQlRequest(variables = EditTrackVariables(trackEditInput = EditTrackInputPayload(urn, input)))).errors
                if (!errors.isNullOrEmpty()) throw Exception(errors.joinToString { it.message })
            }
            artworkJpeg?.let { uploadArtwork(urn, it).getOrThrow() }
            Unit
        }
    }

    /** Keeps on this device what a track about to be deleted says, when SoundCloud can still tell it. */
    private suspend fun keepDetails(trackId: Long): Boolean = try {
        val now = getEditableTrack("soundcloud:tracks:$trackId").getOrNull()
        val web = getWebTrack(trackId)
        if (now == null) false else {
            val artwork = now.artworkUrlTemplate?.replace("{size}", "t500x500")?.let { url ->
                runCatching { s3HttpClient.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body?.bytes() else null } }.getOrNull()
            }
            TrackNotes.here.keep(SavedTrack(trackId, System.currentTimeMillis(), now.toMetadata(web)), artwork)
            true
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    suspend fun deleteTrack(trackUrnOrId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val kept = trackUrnOrId.substringAfterLast(":").toLongOrNull()?.takeIf { keepDetails(it) }
        // A track that stays on SoundCloud is not one of the deleted ones.
        deleteOnSoundCloud(trackUrnOrId).onFailure { kept?.let(TrackNotes.here::forget) }
    }

    private suspend fun deleteOnSoundCloud(trackUrnOrId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanId = trackUrnOrId.substringAfterLast(":")
            val fullUrn = if (trackUrnOrId.startsWith("soundcloud:tracks:")) trackUrnOrId else "soundcloud:tracks:$trackUrnOrId"

            val graphQlResult = runCatching {
                val request = DeleteTrackGraphQlRequest(variables = DeleteTrackVariables(urn = fullUrn))
                val response = api.deleteTrackGraphQl(request)
                if (!response.errors.isNullOrEmpty()) {
                    throw Exception(response.errors.joinToString { it.message })
                }
                Unit
            }

            val longId = cleanId.toLongOrNull()
            if (longId != null && graphQlResult.isFailure) {
                val restResponse = api.deleteTrackRest(longId)
                if (!restResponse.isSuccessful && restResponse.code() != 404) {
                    throw Exception("Failed to delete track (HTTP ${restResponse.code()})")
                }
            } else if (graphQlResult.isFailure) {
                graphQlResult.getOrThrow()
            }
            Unit
        }
    }

    suspend fun getBuyModule(trackUrn: String): Result<BuyModuleItemData?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fullUrn = if (trackUrn.startsWith("soundcloud:tracks:")) trackUrn else "soundcloud:tracks:$trackUrn"
                val request = FetchBuyModuleGraphQlRequest(
                    variables = FetchBuyModuleVariables(urn = fullUrn)
                )
                val response = api.fetchBuyModuleGraphQl(request)
                response.data?.buyModule
            }
        }

    suspend fun createOrUpdateBuyModule(
        trackUrn: String,
        type: String,
        title: String,
        price: String,
        link: String,
        description: String?,
        linkTitle: String?,
        imageData: String?,
        imageUrl: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val fullUrn = if (trackUrn.startsWith("soundcloud:tracks:")) trackUrn else "soundcloud:tracks:$trackUrn"
            val request = CreateBuyModuleGraphQlRequest(
                variables = CreateBuyModuleVariables(
                    input = CreateBuyModuleInput(
                        trackUrn = fullUrn,
                        type = type,
                        title = title,
                        price = price,
                        link = link,
                        description = description?.takeIf { it.isNotBlank() },
                        linkTitle = linkTitle?.takeIf { it.isNotBlank() },
                        imageData = imageData?.takeIf { it.isNotBlank() },
                        imageUrl = imageUrl?.takeIf { it.isNotBlank() }
                    )
                )
            )
            val response = api.createBuyModuleGraphQl(request)
            val errors = response.errors
            if (!errors.isNullOrEmpty()) {
                throw Exception(errors.joinToString { it.message })
            }
            val resultTypename = response.data?.createBuyModule?.get("__typename")?.asString
            if (resultTypename != null && (resultTypename.endsWith("Error") || resultTypename.contains("Error"))) {
                throw Exception("SoundCloud error: $resultTypename")
            }
            Unit
        }
    }

    suspend fun deleteBuyModule(trackUrn: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val fullUrn = if (trackUrn.startsWith("soundcloud:tracks:")) trackUrn else "soundcloud:tracks:$trackUrn"
            val request = DeleteBuyModuleGraphQlRequest(
                variables = DeleteBuyModuleVariables(
                    input = DeleteBuyModuleInput(urn = fullUrn)
                )
            )
            val response = api.deleteBuyModuleGraphQl(request)
            val errors = response.errors
            if (!errors.isNullOrEmpty()) {
                throw Exception(errors.joinToString { it.message })
            }
            val resultTypename = response.data?.deleteBuyModule?.get("__typename")?.asString
            if (resultTypename != null && (resultTypename.endsWith("Error") || resultTypename.contains("Error"))) {
                throw Exception("SoundCloud error: $resultTypename")
            }
            Unit
        }
    }

    private class ProgressRequestBody(
        private val file: File,
        private val mediaType: okhttp3.MediaType,
        private val onProgress: (Float) -> Unit
    ) : RequestBody() {

        private val totalBytes = file.length()

        override fun contentType() = mediaType
        override fun contentLength() = totalBytes

        override fun writeTo(sink: BufferedSink) {
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var bytesWritten = 0L
            file.inputStream().use { input ->
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    sink.write(buffer, 0, read)
                    bytesWritten += read
                    onProgress(bytesWritten.toFloat() / totalBytes.coerceAtLeast(1L))
                }
            }
            sink.flush()
        }
    }
}
