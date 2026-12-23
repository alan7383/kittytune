package com.google.zxing.qrcode.encoder

import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import okhttp3.toByteArray
import okhttp3.toNSData
import platform.CoreImage.CIContext
import platform.CoreImage.CIFilter
import platform.CoreImage.createCGImage
import platform.CoreImage.filterWithName
import platform.Foundation.setValue
import kotlinx.cinterop.useContents

class ByteMatrix internal constructor(val width: Int, val height: Int, private val cells: ByteArray) { fun get(x: Int, y: Int): Byte = cells[y * width + x] }
class QRCode internal constructor(val matrix: ByteMatrix)

/** The system draws the code one pixel per module, which is read back as a grid without its margin. */
object Encoder {
    fun encode(content: String, level: ErrorCorrectionLevel, hints: Map<EncodeHintType, *>? = null): QRCode {
        val filter = CIFilter.filterWithName("CIQRCodeGenerator") ?: error("No QR generator")
        filter.setValue(content.encodeToByteArray().toNSData(), forKey = "inputMessage"); filter.setValue(level.name, forKey = "inputCorrectionLevel")
        val image = filter.outputImage ?: throw IllegalArgumentException("Too long for a QR code")
        val side = image.extent.useContents { size.width.toInt() }
        val picture = CIContext().createCGImage(image, image.extent) ?: error("The QR code was not drawn")
        val png = platform.UIKit.UIImagePNGRepresentation(platform.UIKit.UIImage(cGImage = picture)) ?: error("The QR code was not drawn")
        platform.CoreGraphics.CGImageRelease(picture)
        val bytes = png.toByteArray()
        val drawn = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!
        fun dark(x: Int, y: Int) = drawn.getPixel(x, y) and 0xff < 128
        var margin = 0; while (margin < side / 2 && !dark(margin, margin)) margin++
        val n = side - 2 * margin
        return QRCode(ByteMatrix(n, n, ByteArray(n * n) { if (dark(margin + it % n, margin + it / n)) 1 else 0 }))
    }
}
