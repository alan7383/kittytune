@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package android.view

import android.content.Context
import kotlinx.cinterop.cValue
import platform.AVFoundation.*
import platform.CoreGraphics.CGRect
import platform.QuartzCore.CATransaction
import platform.UIKit.UIView

/** Where a video shows: a system layer that follows its player. */
class TextureView(context: Context) : View(context) {
    private val layer = AVPlayerLayer().also { it.videoGravity = AVLayerVideoGravityResizeAspect }
    private inner class Host : UIView(cValue<CGRect>()) {
        init { layer.addSublayer(this@TextureView.layer) }
        override fun layoutSubviews() {
            super.layoutSubviews()
            CATransaction.begin(); CATransaction.setDisableActions(true); this@TextureView.layer.frame = bounds; CATransaction.commit()
            layoutListeners.toList().forEach { it.onLayoutChange(this@TextureView, 0, 0, width, height, 0, 0, 0, 0) }
        }
    }
    private val host = Host()
    override val native: UIView get() = host
    internal var player: AVPlayer?
        get() = layer.player
        set(value) { layer.player = value }
    /** A video layer cannot be read back: nothing looks for black bars in it. */
    val isAvailable get() = false
    fun getBitmap(into: android.graphics.Bitmap) = into
    /** Android scales the picture itself to fill the view, which the layer knows how to do. */
    fun setTransform(matrix: android.graphics.Matrix?) { layer.videoGravity = if (matrix == null) AVLayerVideoGravityResizeAspect else AVLayerVideoGravityResizeAspectFill }
}
