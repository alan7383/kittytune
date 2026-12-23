package com.alananasss.kittytune.ui.profile.passport

import android.content.Context
import android.graphics.Bitmap
import com.alananasss.kittytune.R
import java.io.ByteArrayOutputStream
import okhttp3.toNSData
import platform.UIKit.UIImage
import platform.UIKit.UIPrintInfo
import platform.UIKit.UIPrintInfoOutputType
import platform.UIKit.UIPrintInteractionController

/** Hands the passport to the system print dialog, which fits and centres it. */
internal fun printPassport(context: Context, bitmap: Bitmap): Boolean {
    if (!UIPrintInteractionController.isPrintingAvailable()) return false
    val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    val dialog = UIPrintInteractionController.sharedPrintController()
    dialog.printInfo = UIPrintInfo.printInfo().also { it.jobName = context.getString(R.string.passport_title); it.outputType = UIPrintInfoOutputType.UIPrintInfoOutputPhoto }
    dialog.printingItem = UIImage.imageWithData(png.toNSData()) ?: return false
    return dialog.presentAnimated(true, null)
}
