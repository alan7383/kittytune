package com.alananasss.kittytune.ui.profile.passport

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import java.io.FileOutputStream
import kotlin.math.min
import com.alananasss.kittytune.R

/** Hands the passport to the system print dialog, one page, fitted and centred. */
internal fun printPassport(context: Context, bitmap: Bitmap): Boolean {
    val activity = context.findActivity()
    if (activity == null) {
        android.util.Log.e("MusicPassport", "findActivity returned null!")
        return false
    }

    // Android's PrintManager checks `if (!(mContext instanceof Activity))` at print() time.
    // When an app wraps base context in attachBaseContext() via createConfigurationContext()
    // (for runtime localization), getSystemService(PRINT_SERVICE) on the wrapped context receives
    // the configuration ContextImpl instead of the Activity itself, triggering IllegalStateException.
    // Querying MainActivity's pristine rawBaseContext directly provides a PrintManager legitimately
    // bound to the Activity without any hidden API reflection.
    val printManager = (activity as? com.alananasss.kittytune.MainActivity)?.getPrintManager()
        ?: activity.getSystemService(PrintManager::class.java)
        ?: return false

    return try {
        val jobName = activity.getString(R.string.passport_title)
        val attributes = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4.asPortrait())
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()
        val job = printManager.print(jobName, PassportPrintAdapter(activity, bitmap, jobName), attributes)
        job != null
    } catch (t: Throwable) {
        android.util.Log.e("MusicPassport", "printPassport threw exception", t)
        false
    }
}

private class PassportPrintAdapter(
    private val context: Context,
    private val bitmap: Bitmap,
    private val name: String,
) : PrintDocumentAdapter() {
    private var attributes: PrintAttributes? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        attributes = newAttributes
        val info = PrintDocumentInfo.Builder("$name.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO)
            .setPageCount(1)
            .build()
        callback.onLayoutFinished(info, newAttributes != oldAttributes)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        val pdf = PrintedPdfDocument(context, attributes ?: return callback.onWriteFailed(null))
        try {
            val page = pdf.startPage(0)
            val area = page.info.contentRect
            val scale = min(area.width().toFloat() / bitmap.width, area.height().toFloat() / bitmap.height)
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            val left = area.left + (area.width() - w) / 2f
            val top = area.top + (area.height() - h) / 2f
            page.canvas.drawBitmap(bitmap, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
            pdf.finishPage(page)
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            pdf.writeTo(FileOutputStream(destination.fileDescriptor))
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        } finally {
            pdf.close()
        }
    }
}
