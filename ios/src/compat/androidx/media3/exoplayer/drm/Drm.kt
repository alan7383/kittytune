@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package androidx.media3.exoplayer.drm

import android.net.Uri
import androidx.media3.common.Format
import androidx.media3.datasource.DataSpec
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.toByteArray
import okhttp3.toNSData
import platform.AVFoundation.AVContentKeyRequest
import platform.AVFoundation.AVContentKeyResponse
import platform.AVFoundation.AVContentKeySession
import platform.AVFoundation.AVContentKeySessionDelegateProtocol
import platform.AVFoundation.AVContentKeySystemFairPlayStreaming
import platform.AVFoundation.addContentKeyRecipient
import platform.AVFoundation.AVPersistableContentKeyRequest
import platform.Foundation.NSError
import platform.darwin.NSObject
import platform.darwin.dispatch_queue_create

/** Media3's names for what FairPlay does here: the request is its SPC, the answer its CKC. */
interface ExoMediaDrm {
    class KeyRequest(val data: ByteArray, val assetId: String)
    class ProvisionRequest(val data: ByteArray, val defaultUrl: String)
}
interface MediaDrmCallback {
    class Response(val data: ByteArray)
    /** The certificate every request is made for. */
    fun certificate(): ByteArray
    fun executeKeyRequest(uuid: UUID, request: ExoMediaDrm.KeyRequest): Response
}
class MediaDrmCallbackException(val dataSpec: DataSpec, val uriAfterRedirects: Uri, val responseHeaders: Map<String, List<String>>, val bytesLoaded: Long, cause: Throwable) : IOException(cause.message, cause)

object FrameworkMediaDrm { val DEFAULT_PROVIDER = Any() }
interface DrmSessionManager { companion object { val DRM_UNSUPPORTED: DrmSessionManager = object : DrmSessionManager {} } }
fun interface DrmSessionManagerProvider { fun get(mediaItem: androidx.media3.common.MediaItem): DrmSessionManager }
class DefaultDrmSessionManagerProvider : DrmSessionManagerProvider { override fun get(mediaItem: androidx.media3.common.MediaItem) = DrmSessionManager.DRM_UNSUPPORTED }
/** Playback with a key already on the device: there is nobody to ask. */
class LocalMediaDrmCallback(response: ByteArray) : MediaDrmCallback {
    override fun certificate(): ByteArray = throw IOException("This download has no key")
    override fun executeKeyRequest(uuid: UUID, request: ExoMediaDrm.KeyRequest): MediaDrmCallback.Response = throw IOException("This download has no key")
}
class DefaultDrmSessionManager private constructor(internal val callback: MediaDrmCallback) : DrmSessionManager {
    internal var offlineKey: ByteArray? = null
    fun setMode(mode: Int, offlineLicenseKeySetId: ByteArray?) { offlineKey = offlineLicenseKeySetId }
    class Builder {
        fun setUuidAndExoMediaDrmProvider(uuid: UUID, provider: Any) = this
        fun setMultiSession(value: Boolean) = this
        fun build(callback: MediaDrmCallback) = DefaultDrmSessionManager(callback)
    }
    companion object { const val MODE_PLAYBACK = 0; const val MODE_QUERY = 1 }
}
class DrmSessionEventListener { class EventDispatcher }

/** Keys the system sealed for this device, one file each. Only the system can open them. */
object FairPlayKeys {
    private val folder by lazy { File(com.alananasss.kittytune.KittyTuneApp.instance.filesDir, "fairplay_keys").apply { mkdirs() } }
    private fun file(id: ByteArray) = File(folder, id.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') })
    fun store(key: ByteArray): ByteArray = java.security.MessageDigest.getInstance("SHA-1").digest(key).also { file(it).writeBytes(key) }
    fun load(id: ByteArray): ByteArray? = file(id).takeIf { it.exists() }?.readBytes()
}

class OfflineLicenseHelper(private val manager: DefaultDrmSessionManager, dispatcher: DrmSessionEventListener.EventDispatcher) {
    /** Asks for a key that can be kept and returns the name it is stored under. */
    fun downloadLicense(format: Format): ByteArray {
        val keyUri = format.drmInitData?.keyUri ?: throw IOException("No key named in the stream")
        val result = CompletableDeferred<ByteArray>()
        val session = fairPlaySession()
        val delegate = Persisting(manager.callback, result)
        session.setDelegate(delegate, dispatch_queue_create("com.alananasss.kittytune.fairplay.offline", null))
        session.processContentKeyRequestWithIdentifier(keyUri, null, null)
        try {
            return FairPlayKeys.store(runBlocking { withTimeoutOrNull(30_000) { result.await() } } ?: throw IOException("FairPlay did not answer"))
        } finally {
            session.expire(); delegate.done()
        }
    }

    /** FairPlay does not tell the end date: a key that ended is refused at playback, and renewed then. */
    fun getLicenseDurationRemainingSec(id: ByteArray): Pair<Long, Long> = if (FairPlayKeys.load(id) != null) -1L to -1L else throw IOException("The key is gone")
    fun release() = Unit

    private class Persisting(private val callback: MediaDrmCallback, private val result: CompletableDeferred<ByteArray>) : NSObject(), AVContentKeySessionDelegateProtocol {
        fun done() = Unit
        override fun contentKeySession(session: AVContentKeySession, didProvideContentKeyRequest: AVContentKeyRequest) {
            memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                if (!didProvideContentKeyRequest.respondByRequestingPersistableContentKeyRequestAndReturnError(error.ptr)) result.completeExceptionally(IOException(error.value?.localizedDescription ?: "No key can be kept"))
            }
        }
        override fun contentKeySession(session: AVContentKeySession, didProvidePersistableContentKeyRequest: AVPersistableContentKeyRequest) {
            val request = didProvidePersistableContentKeyRequest
            answer(callback, request, { failure -> request.processContentKeyResponseError(NSError.errorWithDomain("KittyTuneFairPlay", 1, null)); result.completeExceptionally(failure) }) { key ->
                memScoped {
                    val error = alloc<ObjCObjectVar<NSError?>>()
                    val kept = request.persistableContentKeyFromKeyVendorResponse(key.toNSData(), null, error.ptr) ?: throw IOException(error.value?.localizedDescription ?: "The key cannot be kept")
                    request.processContentKeyResponse(AVContentKeyResponse.contentKeyResponseWithFairPlayStreamingKeyResponseData(kept))
                    result.complete(kept.toByteArray())
                }
            }
        }
        override fun contentKeySession(session: AVContentKeySession, contentKeyRequest: AVContentKeyRequest, didFailWithError: NSError) { result.completeExceptionally(IOException(didFailWithError.localizedDescription)) }
    }
}

/** A simulator has no FairPlay: asked for it, the system closes the app, and nothing in Kotlin can catch that. */
internal fun fairPlaySession(): AVContentKeySession {
    if (platform.posix.getenv("SIMULATOR_UDID") != null) throw IOException("A simulator cannot play protected songs")
    return AVContentKeySession.contentKeySessionWithKeySystem(AVContentKeySystemFairPlayStreaming)
}

/** One key request, from its SPC to the server's answer. Called on the session's own queue, so it may block. */
internal fun answer(callback: MediaDrmCallback, request: AVContentKeyRequest, failed: (Exception) -> Unit, done: (ByteArray) -> Unit) {
    val asset = (request.identifier as? String)?.takeIf { it.startsWith("skd://") }?.removePrefix("skd://") ?: return failed(IOException("The playlist names no FairPlay key"))
    val certificate = try { callback.certificate() } catch (e: Exception) { return failed(e) }
    request.makeStreamingContentKeyRequestDataForApp(certificate.toNSData(), asset.encodeToByteArray().toNSData(), null) { spc, error ->
        try {
            if (spc == null) throw IOException(error?.localizedDescription ?: "No FairPlay request")
            done(callback.executeKeyRequest(androidx.media3.common.C.WIDEVINE_UUID, ExoMediaDrm.KeyRequest(spc.toByteArray(), asset)).data)
        } catch (e: Exception) { failed(e) }
    }
}

/** Opens a stream's keys while it plays, from the server or from what was kept with the download. */
internal class PlaybackKeys(private val manager: DefaultDrmSessionManager, private val failed: (Exception) -> Unit) : NSObject(), AVContentKeySessionDelegateProtocol {
    private val session = try { fairPlaySession() } catch (e: IOException) { failed(e); null }
    private val queue = dispatch_queue_create("com.alananasss.kittytune.fairplay", null)
    fun open(asset: platform.AVFoundation.AVURLAsset) { session ?: return; session.setDelegate(this, queue); session.addContentKeyRecipient(asset as platform.AVFoundation.AVContentKeyRecipientProtocol) }
    fun close() { session?.setDelegate(null, null); session?.expire() }

    private fun refuse(request: AVContentKeyRequest, e: Exception) { request.processContentKeyResponseError(NSError.errorWithDomain("KittyTuneFairPlay", 1, null)); failed(e) }
    private fun serve(request: AVContentKeyRequest) {
        if (manager.offlineKey != null) { if (!request.respondByRequestingPersistableContentKeyRequestAndReturnError(null)) refuse(request, IOException("No kept key can be used here")) }
        else answer(manager.callback, request, { refuse(request, it) }) { request.processContentKeyResponse(AVContentKeyResponse.contentKeyResponseWithFairPlayStreamingKeyResponseData(it.toNSData())) }
    }
    @kotlinx.cinterop.ObjCSignatureOverride
    override fun contentKeySession(session: AVContentKeySession, didProvideContentKeyRequest: AVContentKeyRequest) = serve(didProvideContentKeyRequest)
    @kotlinx.cinterop.ObjCSignatureOverride
    override fun contentKeySession(session: AVContentKeySession, didProvideRenewingContentKeyRequest: AVContentKeyRequest) = serve(didProvideRenewingContentKeyRequest)
    override fun contentKeySession(session: AVContentKeySession, didProvidePersistableContentKeyRequest: AVPersistableContentKeyRequest) {
        val key = manager.offlineKey?.let(FairPlayKeys::load) ?: return refuse(didProvidePersistableContentKeyRequest, IOException("The key is gone"))
        didProvidePersistableContentKeyRequest.processContentKeyResponse(AVContentKeyResponse.contentKeyResponseWithFairPlayStreamingKeyResponseData(key.toNSData()))
    }
    override fun contentKeySession(session: AVContentKeySession, contentKeyRequest: AVContentKeyRequest, didFailWithError: NSError) = failed(IOException(didFailWithError.localizedDescription))
}
