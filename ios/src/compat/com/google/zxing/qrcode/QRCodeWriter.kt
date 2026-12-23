package com.google.zxing.qrcode

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.common.BitMatrix
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import okhttp3.toNSData
import platform.CoreGraphics.CGRectMake
import platform.CoreImage.CIContext
import platform.CoreImage.CIFilter
import platform.CoreImage.filterWithName
import platform.CoreImage.kCIFormatRGBA8
import platform.Foundation.setValue

/** The system draws the code one pixel a module; this scales it into the size asked for, as ZXing does. */
class QRCodeWriter {
    fun encode(contents: String, format: BarcodeFormat, width: Int, height: Int, hints: Map<EncodeHintType, Any>? = null): BitMatrix {
        val filter = CIFilter.filterWithName("CIQRCodeGenerator") ?: throw WriterException("No generator")
        filter.setValue(contents.encodeToByteArray().toNSData(), forKey = "inputMessage")
        filter.setValue(hints?.get(EncodeHintType.ERROR_CORRECTION)?.toString() ?: "L", forKey = "inputCorrectionLevel")
        val image = filter.outputImage ?: throw WriterException("Too long for a QR code")
        val size = image.extent.useContents { this.size.width.toInt() }
        val pixels = ByteArray(size * size * 4)
        pixels.usePinned { CIContext().render(image, it.addressOf(0), size * 4L, CGRectMake(0.0, 0.0, size.toDouble(), size.toDouble()), kCIFormatRGBA8, null) }
        fun lit(x: Int, y: Int) = x in 0 until size && y in 0 until size && pixels[(y * size + x) * 4].toInt() and 0xff < 128
        // The generator leaves a quiet module on each side; only the margin asked for is kept.
        val first = (0 until size).first { i -> (0 until size).any { lit(it, i) } }; val modules = size - 2 * first
        val margin = hints?.get(EncodeHintType.MARGIN)?.toString()?.toIntOrNull() ?: 4
        val whole = modules + 2 * margin
        val outWidth = maxOf(width, whole); val outHeight = maxOf(height, whole)
        val scale = minOf(outWidth / whole, outHeight / whole)
        val left = (outWidth - modules * scale) / 2; val top = (outHeight - modules * scale) / 2
        return BitMatrix(outWidth, outHeight) { x, y -> x >= left && y >= top && x < left + modules * scale && y < top + modules * scale && lit((x - left) / scale + first, (y - top) / scale + first) }
    }
}
