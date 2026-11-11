package com.monso.launcher.data.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Prepara los iconos de las apps con el estilo elegido y los guarda en memoria.
 * "mono" usa la capa monocroma del icono adaptativo (Android 13+) y, si la app no la tiene,
 * una versión en gris del icono original. "original" apaga un poco los colores.
 */
class IconCache(context: Context) {
    val packs = IconPacks(context)
    private val density = context.resources.displayMetrics.densityDpi
    private val memory = object : LruCache<String, Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val dots = HashMap<String, Int>()

    private fun cacheKey(app: AppEntry, style: String, size: Int, tint: Int, pack: String) = "${app.key}|$style|$size|$tint|$pack"

    fun peek(app: AppEntry, style: String, size: Int, tint: Int, pack: String = ""): Bitmap? = memory.get(cacheKey(app, style, size, tint, pack))

    suspend fun icon(app: AppEntry, style: String, size: Int, tint: Int, pack: String = ""): Bitmap? = withContext(Dispatchers.IO) {
        val key = cacheKey(app, style, size, tint, pack)
        memory.get(key) ?: runCatching { renderWithPack(app, style, size, tint, pack) }.getOrNull()?.also { memory.put(key, it) }
    }

    /** Con el estilo «original», si hay un pack de iconos elegido y tiene esta app, se usa su dibujo tal cual. */
    private fun renderWithPack(app: AppEntry, style: String, size: Int, tint: Int, pack: String): Bitmap {
        if (style == "original" && pack.isNotBlank()) {
            packs.drawableFor(pack, app.component)?.let { return it.toBitmap(size, size) }
        }
        return render(app, style, size, tint)
    }

    suspend fun dotColor(app: AppEntry): Int = withContext(Dispatchers.IO) {
        synchronized(dots) { dots[app.key] }?.let { return@withContext it }
        val color = runCatching { averageColor(app.info.getIcon(density)) }.getOrDefault(Color.GRAY)
        synchronized(dots) { dots[app.key] = color }
        color
    }

    fun clear() {
        packs.clear()
        memory.evictAll()
        synchronized(dots) { dots.clear() }
    }

    /**
     * Olvida los iconos de un paquete: al actualizarse una app (o un pack de iconos), su icono nuevo se ve ya, sin
     * tener que reiniciar Monso.
     */
    fun invalidate(packageName: String) {
        val prefix = "$packageName/"
        memory.snapshot().keys.filter { it.startsWith(prefix) }.forEach { memory.remove(it) }
        synchronized(dots) { dots.keys.removeAll { it.startsWith(prefix) } }
        // Si era el pack de iconos, todos sus dibujos pueden haber cambiado.
        packs.forget(packageName)
        memory.snapshot().keys.filter { it.endsWith("|$packageName") }.forEach { memory.remove(it) }
    }

    private fun render(app: AppEntry, style: String, size: Int, tint: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (style == "mono") {
            val icon = app.info.getIcon(density)
            val mono = if (Build.VERSION.SDK_INT >= 33 && icon is AdaptiveIconDrawable) icon.monochrome else null
            if (mono != null) {
                val layer = mono.constantState?.newDrawable()?.mutate() ?: mono.mutate()
                layer.setTint(tint)
                val side = (size * 1.12f).toInt()
                val offset = (size - side) / 2
                layer.setBounds(offset, offset, offset + side, offset + side)
                layer.draw(canvas)
            } else {
                val inner = (size * 0.62f).toInt().coerceAtLeast(1)
                val offset = ((size - inner) / 2).toFloat()
                val source = icon.toBitmap(inner, inner)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                    alpha = 225
                }
                canvas.drawBitmap(source, offset, offset, paint)
            }
        } else {
            val source = app.info.getBadgedIcon(density).toBitmap(size, size)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0.6f) })
            }
            canvas.drawBitmap(source, 0f, 0f, paint)
        }
        return out
    }

    private fun averageColor(drawable: Drawable): Int {
        val small = drawable.toBitmap(24, 24)
        val one = Bitmap.createScaledBitmap(small, 1, 1, true)
        val hsv = FloatArray(3)
        Color.colorToHSV(one.getPixel(0, 0), hsv)
        hsv[1] = (hsv[1] * 0.55f).coerceAtMost(0.5f)
        hsv[2] = hsv[2].coerceIn(0.6f, 0.88f)
        return Color.HSVToColor(hsv)
    }
}
