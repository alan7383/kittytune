package androidx.media3.exoplayer.mediacodec

/** Named by the shared renderer's constructor only: the system picks its own decoders here. */
interface MediaCodecSelector { companion object { val DEFAULT = object : MediaCodecSelector {} } }
interface MediaCodecAdapter { interface Factory }
class DefaultMediaCodecAdapterFactory : MediaCodecAdapter.Factory
