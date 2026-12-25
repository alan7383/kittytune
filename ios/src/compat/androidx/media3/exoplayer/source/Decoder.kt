@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package androidx.media3.exoplayer.source

import java.io.IOException
import java.nio.copyBytes
import kotlinx.cinterop.*
import okhttp3.toNSData
import platform.AVFAudio.*
import platform.CoreAudioTypes.*
import platform.Foundation.NSError

/** Interleaved 16-bit samples, what the effects take, and where in the track they start. */
internal class Pcm(val bytes: ByteArray, val timeUs: Long)
internal class Sound(val rate: Int, val channels: Int, val mime: String, val bitrate: Int = -1)

/** A compressed format: the system's name for it, frames per packet and the decoder's setup bytes. */
internal class Codec(val id: UInt, val rate: Int, val channels: Int, val frames: Int, val cookie: ByteArray?, val mime: String)

/** Packets in, samples out, through the system's decoder. */
internal class PacketDecoder(private val codec: Codec) {
    private val input = memScoped {
        val d = alloc<AudioStreamBasicDescription>()
        d.mSampleRate = codec.rate.toDouble(); d.mFormatID = codec.id; d.mChannelsPerFrame = codec.channels.toUInt(); d.mFramesPerPacket = codec.frames.toUInt()
        AVAudioFormat(streamDescription = d.ptr)
    }
    private val output = AVAudioFormat(commonFormat = AVAudioPCMFormatInt16, sampleRate = codec.rate.toDouble(), channels = codec.channels.toUInt(), interleaved = true)
    private val converter = AVAudioConverter(fromFormat = input, toFormat = output)
    init { codec.cookie?.let { converter.magicCookie = it.toNSData() } }

    fun reset() = converter.reset()

    fun decode(packets: List<ByteArray>): ByteArray {
        if (packets.isEmpty()) return ByteArray(0)
        val largest = packets.maxOf { it.size }
        val source = AVAudioCompressedBuffer(format = input, packetCapacity = packets.size.toUInt(), maximumPacketSize = largest.toLong())
        val data = source.data!!.reinterpret<ByteVar>(); val list = source.packetDescriptions; var at = 0
        packets.forEachIndexed { i, packet ->
            if (packet.isNotEmpty()) packet.usePinned { platform.posix.memcpy(data + at, it.addressOf(0), packet.size.convert()) }
            list?.get(i)?.let { it.mStartOffset = at.toLong(); it.mDataByteSize = packet.size.toUInt(); it.mVariableFramesInPacket = 0u }
            at += packet.size
        }
        source.packetCount = packets.size.toUInt(); source.byteLength = at.toUInt()
        var given = false; var out = ByteArray(0)
        while (true) memScoped {
            val target = AVAudioPCMBuffer(output, (packets.size * codec.frames).coerceAtLeast(4096).toUInt())
            val error = alloc<ObjCObjectVar<NSError?>>()
            val status = converter.convertToBuffer(target, error.ptr) { _, state ->
                state?.pointed?.value = if (given) AVAudioConverterInputStatus_NoDataNow else AVAudioConverterInputStatus_HaveData
                if (given) null else source.also { given = true }
            }
            val n = target.frameLength.toInt() * codec.channels * 2
            if (n > 0) out += target.int16ChannelData!![0]!!.copyBytes(n)
            if (status == AVAudioConverterOutputStatus_Error) { if (out.isEmpty()) throw IOException("Cannot decode ${codec.mime}: ${error.value?.localizedDescription}"); return out }
            if (status != AVAudioConverterOutputStatus_HaveData || n == 0) return out
        }
        @Suppress("UNREACHABLE_CODE") return out
    }
}
