package com.alananasss.kittytune.data.sync

import com.google.gson.Gson
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * "I cannot reach you, call me": pairing with a device whose firewall drops incoming calls.
 *
 * Most Linux desktops with a firewall refuse everything that comes in, so scanning the computer's code timed
 * out while pairing the other way round worked. The device that scanned the code now also waits to be called:
 * while its pairing screen is open, the other one asks the network who is waiting for it ([SyncDiscovery]) and
 * makes the call itself.
 *
 * What a waiting device answers holds its own pairing secret, so it is sealed with the secret from the code it
 * scanned: only the device that showed that code can read it, and nobody else can make one up.
 */
internal object SyncCallback {
    private val gson = Gson()
    private val random = SecureRandom()
    private val waiting = ConcurrentHashMap<String, String>()

    /** Starts answering [peer] when it asks who is waiting for it, until [stopWaiting]. */
    fun waitFor(peer: PairingPayload) {
        if (peer.deviceId.isBlank() || peer.secret.isBlank()) return
        waiting[peer.deviceId] = seal(SyncService.selfPairing(), peer.deviceId, peer.secret)
    }

    fun stopWaiting(deviceId: String) { waiting.remove(deviceId) }

    /** The sealed details for the device asking, or null when nothing here waits for it. */
    fun answerFor(deviceId: String): String? = waiting[deviceId]

    fun seal(self: PairingPayload, targetId: String, targetSecret: String): String {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val sealed = cipher(Cipher.ENCRYPT_MODE, targetId, targetSecret, iv).doFinal(gson.toJson(self).toByteArray())
        return Base64.getEncoder().encodeToString(iv + sealed)
    }

    /** The details in [sealed], or null when they were not made with this device's code. */
    fun open(sealed: String, selfId: String, selfSecret: String): PairingPayload? = runCatching {
        val bytes = Base64.getDecoder().decode(sealed)
        val json = cipher(Cipher.DECRYPT_MODE, selfId, selfSecret, bytes.copyOfRange(0, IV_BYTES))
            .doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
        gson.fromJson(String(json), PairingPayload::class.java)?.normalized()
            ?.takeIf { it.deviceId.isNotBlank() && it.secret.isNotBlank() && it.port in 1..65535 }
    }.getOrNull()

    private fun cipher(mode: Int, id: String, secret: String, iv: ByteArray): Cipher {
        val key = MessageDigest.getInstance("SHA-256").digest("kitty-sync/call-back/v1\u0000$secret".toByteArray())
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD(id.toByteArray())
        }
    }

    private const val IV_BYTES = 12
}
