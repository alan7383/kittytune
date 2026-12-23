package androidx.media3.common.audio

/** Only carries the speed and pitch asked for: the system's own stretcher does the work. */
class SonicAudioProcessor : BaseAudioProcessor() {
    var speed = 1f; private set
    var pitch = 1f; private set
    fun setSpeed(v: Float) { speed = v }
    fun setPitch(v: Float) { pitch = v }
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat) = AudioProcessor.AudioFormat.NOT_SET
    override fun queueInput(inputBuffer: java.nio.ByteBuffer) = Unit
}
