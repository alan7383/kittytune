@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.alananasss.kittytune.audio

import com.alananasss.kittytune.FairPlayLicense
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFoundation.AVContentKeyRecipientProtocol
import platform.AVFoundation.AVContentKeyRequest
import platform.AVFoundation.AVContentKeyResponse
import platform.AVFoundation.AVContentKeySession
import platform.AVFoundation.AVContentKeySessionDelegateProtocol
import platform.AVFoundation.AVContentKeySystemFairPlayStreaming
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.addContentKeyRecipient
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLQueryItem
import platform.Foundation.NSURLSession
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dataUsingEncoding
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.darwin.NSObject
import platform.darwin.dispatch_queue_create
import platform.posix.memcpy

/**
 * Answers the system player's key requests for one protected SoundCloud track. Decryption stays inside
 * iOS: the app never sees the key nor the clear audio, so no effect can be applied to these tracks.
 *
 * [accountToken] is read at request time, since the session can outlive the token it started with.
 */
class FairPlaySession(
    private val licenseToken: String,
    private val accountToken: () -> String?,
    private val onFailure: (String) -> Unit,
) {
    private val session = AVContentKeySession.contentKeySessionWithKeySystem(AVContentKeySystemFairPlayStreaming)

    // The session keeps its delegate weakly, so this reference is what keeps it alive.
    private val delegate = Delegate()

    init {
        session.setDelegate(delegate, dispatch_queue_create("com.alananasss.kittytune.fairplay", null))
    }

    /** Must be called before the asset is handed to a player. */
    fun protect(asset: AVURLAsset) = session.addContentKeyRecipient(asset as AVContentKeyRecipientProtocol)

    fun close() = session.expire()

    private fun answer(request: AVContentKeyRequest) {
        val assetId = (request.identifier as? String)?.let(FairPlayLicense::assetId)
            ?: return request.fail("The playlist names no FairPlay key")
        fetch(NSMutableURLRequest(NSURL(string = FairPlayLicense.CERTIFICATE_URL))) { certificate, status ->
            if (certificate == null) return@fetch request.fail("FairPlay certificate refused ($status)")
            request.makeStreamingContentKeyRequestDataForApp(certificate, assetId.utf8(), null) { spc, error ->
                if (spc == null) return@makeStreamingContentKeyRequestDataForApp request.fail(error?.localizedDescription ?: "No FairPlay request")
                fetch(licenseRequest(spc, assetId)) { body, licenseStatus ->
                    val key = body?.let { NSString.create(it, NSUTF8StringEncoding)?.toString() }?.let(FairPlayLicense::parseResponse)
                        ?: return@fetch request.fail("FairPlay license refused ($licenseStatus)")
                    request.processContentKeyResponse(AVContentKeyResponse.contentKeyResponseWithFairPlayStreamingKeyResponseData(key.toNSData()))
                }
            }
        }
    }

    private fun licenseRequest(spc: NSData, assetId: String): NSMutableURLRequest {
        val url = NSURLComponents(string = FairPlayLicense.CERTIFICATE_URL).apply {
            queryItems = listOf(NSURLQueryItem(name = "license_token", value = licenseToken))
        }.URL!!
        return NSMutableURLRequest(url).apply {
            setHTTPMethod("POST")
            setValue("application/json", forHTTPHeaderField = "Content-Type")
            accountToken()?.let { setValue("OAuth $it", forHTTPHeaderField = "Authorization") }
            setHTTPBody(FairPlayLicense.requestBody(spc.toByteArray(), assetId).utf8())
        }
    }

    private fun fetch(request: NSMutableURLRequest, done: (NSData?, Long) -> Unit) {
        NSURLSession.sharedSession.dataTaskWithRequest(request) { data, response, _ ->
            val status = (response as? NSHTTPURLResponse)?.statusCode ?: 0
            done(data.takeIf { status in 200L..299L }, status)
        }.resume()
    }

    private fun AVContentKeyRequest.fail(reason: String) {
        processContentKeyResponseError(NSError.errorWithDomain("KittyTuneFairPlay", 1, null))
        onFailure(reason)
    }

    private inner class Delegate : NSObject(), AVContentKeySessionDelegateProtocol {
        override fun contentKeySession(session: AVContentKeySession, didProvideContentKeyRequest: AVContentKeyRequest) =
            answer(didProvideContentKeyRequest)
    }
}

private fun String.utf8(): NSData = NSString.create(string = this).dataUsingEncoding(NSUTF8StringEncoding)!!

private fun ByteArray.toNSData(): NSData = usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

private fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { out ->
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
}
