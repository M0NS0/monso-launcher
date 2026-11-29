package com.monso.launcher.data.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32

/**
 * Prepara los iconos de las apps con el estilo elegido y los guarda en memoria.
 * "mono" usa la capa monocroma del icono adaptativo (Android 13+) y, si la app no la tiene,
 * una versión en gris del icono original. "original" apaga un poco los colores.
 */
class IconCache(private val context: Context) {
    val packs = IconPacks(context)
    private val density = context.resources.displayMetrics.densityDpi
    private val memory = object : LruCache<String, Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val dots = HashMap<String, Int>()

    /**
     * Los iconos ya dibujados también se guardan en disco: si Android cierra Monso para liberar memoria, al volver al
     * inicio se leen de ahí (un momento) en vez de pedírselos otra vez a cada app y dibujarlos (lo que hacía que
     * aparecieran tarde, uno a uno).
     */
    private val dir = File(context.cacheDir, "iconos")
    private val packVersions = HashMap<String, String>()

    init {
        // Se cargan en memoria en cuanto arranca Monso, antes de que la pantalla de inicio los pida.
        CoroutineScope(Dispatchers.IO).launch { warm() }
    }

    /**
     * Nombre del icono en memoria y en disco: el paquete delante (para olvidarlo al actualizarse), el pack, una huella
     * de lo pedido y la versión instalada de la app y del pack (cambia su ruta al actualizarse), así nunca se usa uno viejo.
     */
    private fun cacheKey(app: AppEntry, style: String, size: Int, tint: Int, pack: String): String {
        val wanted = "${app.key}|$style|$size|$tint|$pack"
        val version = (app.info.applicationInfo?.sourceDir.orEmpty() + "|" + packVersion(pack)).hashCode()
        return "${safe(app.packageName)}__${safe(pack.ifBlank { "-" })}__${hash(wanted)}__${Integer.toHexString(version)}"
    }

    private fun packVersion(pack: String): String {
        if (pack.isBlank()) return ""
        synchronized(packVersions) { packVersions[pack] }?.let { return it }
        val version = runCatching { context.packageManager.getApplicationInfo(pack, 0).sourceDir }.getOrDefault("")
        synchronized(packVersions) { packVersions[pack] = version }
        return version
    }

    fun peek(app: AppEntry, style: String, size: Int, tint: Int, pack: String = ""): Bitmap? = memory.get(cacheKey(app, style, size, tint, pack))

    suspend fun icon(app: AppEntry, style: String, size: Int, tint: Int, pack: String = ""): Bitmap? = withContext(Dispatchers.IO) {
        val key = cacheKey(app, style, size, tint, pack)
        memory.get(key)
            ?: fromDisk(key)?.also { memory.put(key, it) }
            ?: runCatching { renderWithPack(app, style, size, tint, pack) }.getOrNull()?.also {
                memory.put(key, it)
                toDisk(key, it)
            }
    }

    private fun file(key: String) = File(dir, "$key.png")

    private fun fromDisk(key: String): Bitmap? = runCatching {
        val f = file(key)
        if (f.exists()) BitmapFactory.decodeFile(f.path) else null
    }.getOrNull()

    private fun toDisk(key: String, bitmap: Bitmap) {
        runCatching {
            dir.mkdirs()
            // Primero a un archivo aparte y luego se renombra: un cierre a medias nunca deja un icono roto.
            val tmp = File(dir, "$key.tmp")
            FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!tmp.renameTo(file(key))) tmp.delete()
        }
    }

    private fun warm() {
        runCatching {
            val files = dir.listFiles { f -> f.name.endsWith(".png") }.orEmpty()
            // Por si se acumulan de estilos y tamaños que ya no se usan: se empieza de cero.
            if (files.size > MAX_FILES) {
                files.forEach { it.delete() }
                return
            }
            // Solo los más recientes y hasta una cuarta parte de la memoria de iconos: los de estilos o tamaños que ya
            // no se usan se quedan en el disco (y si alguno hace falta, se lee de ahí al pedirlo).
            for (f in files.sortedByDescending { it.lastModified() }) {
                if (memory.size() >= memory.maxSize() / 4) break
                val key = f.name.removeSuffix(".png")
                if (memory.get(key) == null) BitmapFactory.decodeFile(f.path)?.let { memory.put(key, it) }
            }
        }
    }

    private fun forgetOnDisk(matches: (String) -> Boolean) {
        runCatching { dir.listFiles().orEmpty().filter { matches(it.name) }.forEach { it.delete() } }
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
        synchronized(packVersions) { packVersions.clear() }
        CoroutineScope(Dispatchers.IO).launch { forgetOnDisk { true } }
    }

    /**
     * Olvida los iconos de un paquete: al actualizarse una app (o un pack de iconos), su icono nuevo se ve ya, sin
     * tener que reiniciar Monso.
     */
    fun invalidate(packageName: String) {
        val prefix = "$packageName/"
        val ownKey = "${safe(packageName)}__"
        val packKey = "__${safe(packageName)}__"
        val stale = { key: String -> key.startsWith(ownKey) || key.contains(packKey) }
        memory.snapshot().keys.filter(stale).forEach { memory.remove(it) }
        synchronized(dots) { dots.keys.removeAll { it.startsWith(prefix) } }
        // Si era el pack de iconos, todos sus dibujos pueden haber cambiado.
        packs.forget(packageName)
        synchronized(packVersions) { packVersions.remove(packageName) }
        CoroutineScope(Dispatchers.IO).launch { forgetOnDisk { stale(it.removeSuffix(".png")) } }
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

    private companion object {
        const val MAX_FILES = 1500

        /** Solo letras, cifras, punto y guion bajo: vale como nombre de archivo. */
        fun safe(text: String): String = text.replace(Regex("[^A-Za-z0-9._]"), "_")

        /** Huella de 64 bits de lo pedido (componente, usuario, estilo, tamaño, color y pack). */
        fun hash(text: String): String {
            val crc = CRC32().apply { update(text.toByteArray()) }.value
            return java.lang.Long.toHexString((crc shl 32) xor (text.hashCode().toLong() and 0xffffffffL))
        }
    }
}
