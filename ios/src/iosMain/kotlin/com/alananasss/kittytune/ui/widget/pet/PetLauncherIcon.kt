package com.alananasss.kittytune.ui.widget.pet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

/** An iPhone's icons all come with the app: the user's own cat can be drawn, but not put on the home screen. */
object PetLauncherIcon {
    private const val FRAME = "idle_open"
    /** 108dp adaptive canvas at 4 px per dp (xxxhdpi). */
    private const val SIZE = 432
    private const val PX_PER_DP = SIZE / 108f

    /** Full-bleed adaptive bitmap (the launcher masks the outer 18dp on each side). */
    fun render(context: Context, settings: PetSettings): Bitmap {
        // only what the user picked: no seasonal beanie that would stay on the icon all year
        val s = settings.copy(seasonal = false, holidays = false)
        val hat = s.hat != PetHat.NONE
        // the sitting cat spans x 13..37, y 8..28 of the 46x32 sprite; hats reach up to y 4
        val top = if (hat) 4 else 8
        val k = if (hat) 9 else 10 // bitmap px per sprite px, whole numbers keep the pixels crisp
        val ox = (SIZE / 2f - 25f * k).roundToInt()
        val oy = (SIZE / 2f - (top + 28) / 2f * k).roundToInt()

        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(background(context, s))

        // soft floor shadow, like the static Kitty icons
        val floor = oy + 28f * k
        val rx = 24f * k * 0.42f
        val ry = 3.2f * PX_PER_DP
        canvas.drawOval(SIZE / 2f - rx, floor - ry, SIZE / 2f + rx, floor + ry,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x14000000 })

        val bitmapPaint = Paint().apply { isFilterBitmap = false }
        PetLayers.of(context, FRAME, s, bitmapScale = k).forEach { layer ->
            val tint = layer.tint?.let { PorterDuffColorFilter(it, PorterDuff.Mode.SRC_ATOP) }
            if (layer.bitmap != null) {
                bitmapPaint.colorFilter = tint
                canvas.drawBitmap(layer.bitmap, ox.toFloat(), oy.toFloat(), bitmapPaint)
            } else if (layer.res != 0) {
                ContextCompat.getDrawable(context, layer.res)?.mutate()?.run {
                    colorFilter = tint
                    setBounds(ox, oy, ox + 46 * k, oy + 32 * k)
                    draw(canvas)
                }
            }
        }
        return bitmap
    }

    /** The visible part of [render] (the inner 72dp), for previews in the app. */
    fun preview(context: Context, settings: PetSettings): Bitmap {
        val full = render(context, settings)
        val inset = (18 * PX_PER_DP).roundToInt()
        return Bitmap.createBitmap(full, inset, inset, SIZE - 2 * inset, SIZE - 2 * inset)
    }

    /** Icon background: a richer take on the widget wall the user picked. */
    private fun background(context: Context, s: PetSettings): Int = when (s.wall) {
        PetWall.MINT -> 0xFFBDEBD0.toInt()
        PetWall.LAVENDER -> 0xFFCDBDFA.toInt()
        PetWall.SKY -> 0xFFC6E2FF.toInt()
        PetWall.ROSE -> 0xFFFFC9DA.toInt()
        PetWall.NIGHT -> 0xFF2A2C57.toInt()
        PetWall.MATERIAL -> 0xFFFFD8BE.toInt()
        PetWall.AUTO, PetWall.PEACH -> 0xFFFFD8BE.toInt()
    }

    fun isPinned(context: Context): Boolean = false
    fun requestPin(context: Context, settings: PetSettings): Boolean = false
    fun refreshIfPinned(context: Context, settings: PetSettings) = Unit
}
