package com.alananasss.kittytune.ui.widget.pet

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * "My kitty" home-screen icon: the user's own cat (coat colours, pattern or painted coat, eyes,
 * hat and neck accessory) drawn from the widget sprites onto an adaptive icon.
 *
 * Android only lets an app switch between launcher icons declared in the manifest, so a look
 * that is built at runtime can only reach the home screen as a pinned shortcut. Once pinned, the
 * shortcut is redrawn whenever the cat's look changes, so the icon always matches the widget.
 */
object PetLauncherIcon {
    const val SHORTCUT_ID = "my_kitty"

    private const val FRAME = "idle_open"
    /** 108dp adaptive canvas at 4 px per dp (xxxhdpi). */
    private const val SIZE = 432
    private const val PX_PER_DP = SIZE / 108f

    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var lastLook: Int? = null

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
        PetWall.MATERIAL -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getColor(android.R.color.system_accent1_100)
        } else 0xFFFFD8BE.toInt()
        PetWall.AUTO, PetWall.PEACH -> 0xFFFFD8BE.toInt()
    }

    private fun shortcut(context: Context, settings: PetSettings): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, SHORTCUT_ID)
            .setShortLabel(context.getString(R.string.app_name))
            .setLongLabel(context.getString(R.string.app_name))
            .setIcon(IconCompat.createWithAdaptiveBitmap(render(context, settings)))
            .setIntent(
                Intent(context, MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
            )
            .build()

    fun canPin(context: Context): Boolean = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    fun isPinned(context: Context): Boolean = runCatching {
        ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
            .any { it.id == SHORTCUT_ID }
    }.getOrDefault(false)

    /** Asks the launcher to add the icon (it shows its own confirmation). False if unsupported. */
    fun requestPin(context: Context, settings: PetSettings): Boolean {
        if (!canPin(context)) return false
        lastLook = look(settings)
        return runCatching { ShortcutManagerCompat.requestPinShortcut(context, shortcut(context, settings), null) }
            .getOrDefault(false)
    }

    /**
     * Redraws the pinned icon after the cat changed. Cheap no-op when nothing visible changed
     * (behaviour settings) or when the icon isn't on the home screen. Runs off the main thread.
     */
    fun refreshIfPinned(context: Context, settings: PetSettings) {
        val key = look(settings)
        if (key == lastLook) return
        val app = context.applicationContext
        worker.execute {
            if (key == lastLook || !isPinned(app)) return@execute
            runCatching { ShortcutManagerCompat.updateShortcuts(app, listOf(shortcut(app, settings))) }
                .onSuccess { lastLook = key }
        }
    }

    private fun look(s: PetSettings): Int =
        listOf(s.palette, s.pattern, s.coat?.serialize(), s.eyeColor, s.hat, s.neck, s.wall).hashCode()
}
