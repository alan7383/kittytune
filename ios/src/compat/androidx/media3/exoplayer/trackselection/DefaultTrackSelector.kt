package androidx.media3.exoplayer.trackselection

import android.content.Context

/** The system's player chooses its own quality from the size it is shown at. */
class DefaultTrackSelector(context: Context) {
    class Parameters internal constructor()
    class Builder { fun setTrackTypeDisabled(type: Int, disabled: Boolean) = this; fun setMaxVideoSize(width: Int, height: Int) = this; fun setPreferredVideoMimeType(type: String?) = this; fun build() = Parameters() }
    fun buildUponParameters() = Builder()
    fun setParameters(parameters: Parameters) = Unit
}
