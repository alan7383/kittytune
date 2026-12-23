package android.view

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import kotlinx.cinterop.useContents
import okhttp3.toByteArray
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImagePNGRepresentation

object PixelCopy {
    const val SUCCESS = 0; const val ERROR_UNKNOWN = 1
    /** Draws the window, with the pictures of the graphics card, and hands over the part asked for. */
    fun request(window: Window, from: Rect?, into: Bitmap, done: (Int) -> Unit, handler: Handler) {
        val shown = platform.UIKit.UIApplication.sharedApplication.keyWindow ?: return done(ERROR_UNKNOWN)
        val image = UIGraphicsImageRenderer(bounds = shown.bounds).imageWithActions { shown.drawViewHierarchyInRect(shown.bounds, afterScreenUpdates = false) }
        val png = UIImagePNGRepresentation(image)?.toByteArray() ?: return done(ERROR_UNKNOWN)
        val picture = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size) ?: return done(ERROR_UNKNOWN)
        android.graphics.Canvas(into).drawBitmap(picture, from, Rect(0, 0, into.width, into.height), null)
        done(SUCCESS)
    }
}
