package com.monso.launcher.brain

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Cómo está el archivo del cerebro en el móvil. */
sealed interface BrainFile {
    data object Missing : BrainFile
    data class Waiting(val reason: String) : BrainFile
    data class Downloading(val done: Long, val total: Long) : BrainFile
    data class Checking(val progress: Float) : BrainFile
    data object Ready : BrainFile
    data class Failed(val message: String) : BrainFile
}

/**
 * El modelo con el que Monso piensa dentro del móvil: Gemma 4 E2B de Google (licencia Apache 2.0),
 * preparado para LiteRT-LM. Lo descarga el gestor de descargas de Android (sigue aunque se cierre Monso
 * y se reanuda si se corta), y antes de usarlo se comprueba su huella.
 */
class BrainModel(private val context: Context, private val scope: CoroutineScope) {
    private val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "cerebro")
    val file = File(dir, FILE_NAME)
    private val marker = File(dir, "$FILE_NAME.ok")
    private val part = File(dir, "$FILE_NAME.part")
    /** Carpeta donde LiteRT-LM guarda lo que prepara la primera vez (así las siguientes carga antes). */
    val cacheDir = File(dir, "cache")
    private val prefs = context.getSharedPreferences("cerebro", Context.MODE_PRIVATE)
    private val downloads = context.getSystemService(DownloadManager::class.java)
    private val state = MutableStateFlow(if (isReady()) BrainFile.Ready else BrainFile.Missing)
    val states: StateFlow<BrainFile> = state.asStateFlow()
    private var watcher: Job? = null

    fun isReady(): Boolean = marker.exists() && file.exists() && file.length() == SIZE

    /** Empieza la descarga (o sigue vigilando la que ya hay). */
    fun start(allowMobileData: Boolean) {
        if (isReady()) {
            state.value = BrainFile.Ready
            return
        }
        if (prefs.getLong(KEY_ID, -1L) >= 0 && watcher?.isActive == true) return
        dir.mkdirs()
        val free = dir.usableSpace
        if (free < SIZE + MARGIN) {
            state.value = BrainFile.Failed("Faltan %.1f GB libres en el móvil para descargarlo.".format((SIZE + MARGIN - free) / 1e9))
            return
        }
        part.delete()
        val request = DownloadManager.Request(Uri.parse(URL))
            .setTitle("Cerebro de Monso")
            .setDescription("Gemma 4 · 2,6 GB")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(part))
            .setAllowedOverMetered(allowMobileData)
            .setAllowedOverRoaming(false)
        val id = runCatching { downloads.enqueue(request) }.getOrElse {
            state.value = BrainFile.Failed("El gestor de descargas no lo ha aceptado: ${it.message}")
            return
        }
        prefs.edit().putLong(KEY_ID, id).apply()
        state.value = BrainFile.Waiting("Empezando…")
        watch()
    }

    fun cancel() {
        val id = prefs.getLong(KEY_ID, -1L)
        if (id >= 0) runCatching { downloads.remove(id) }
        prefs.edit().remove(KEY_ID).apply()
        watcher?.cancel()
        part.delete()
        state.value = if (isReady()) BrainFile.Ready else BrainFile.Missing
    }

    fun delete() {
        cancel()
        marker.delete()
        file.delete()
        cacheDir.deleteRecursively()
        state.value = BrainFile.Missing
    }

    /** Al volver a Monso: retoma la vigilancia de una descarga que siguió sola. */
    fun refresh() {
        if (isReady()) {
            state.value = BrainFile.Ready
            return
        }
        if (prefs.getLong(KEY_ID, -1L) >= 0 && watcher?.isActive != true) watch()
    }

    private fun watch() {
        watcher?.cancel()
        watcher = scope.launch(Dispatchers.IO) {
            while (true) {
                val id = prefs.getLong(KEY_ID, -1L)
                if (id < 0) return@launch
                val row = query(id)
                if (row == null) {
                    prefs.edit().remove(KEY_ID).apply()
                    state.value = BrainFile.Failed("La descarga se ha cancelado.")
                    return@launch
                }
                when (row.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        prefs.edit().remove(KEY_ID).apply()
                        finish(row.path?.let(::File) ?: part)
                        return@launch
                    }
                    DownloadManager.STATUS_FAILED -> {
                        prefs.edit().remove(KEY_ID).apply()
                        runCatching { downloads.remove(id) }
                        state.value = BrainFile.Failed(failure(row.reason))
                        return@launch
                    }
                    DownloadManager.STATUS_PAUSED -> state.value = BrainFile.Waiting(paused(row.reason))
                    DownloadManager.STATUS_PENDING -> state.value = BrainFile.Waiting("En cola…")
                    else -> state.value = BrainFile.Downloading(row.done, if (row.total > 0) row.total else SIZE)
                }
                delay(1_000)
            }
        }
    }

    private suspend fun finish(downloaded: File) {
        try {
            state.value = BrainFile.Checking(0f)
            if (downloaded.length() != SIZE) throw IOException("el archivo está incompleto (${downloaded.length()} bytes)")
            val digest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1 shl 20)
            var done = 0L
            var shown = -1
            downloaded.inputStream().use { input ->
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                    done += n
                    val percent = (done * 100 / SIZE).toInt()
                    if (percent != shown) {
                        shown = percent
                        state.value = BrainFile.Checking(done.toFloat() / SIZE)
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (hash != SHA256) throw IOException("el archivo descargado no es el esperado")
            file.delete()
            if (!downloaded.renameTo(file)) throw IOException("no se ha podido guardar")
            marker.writeText(SHA256)
            state.value = BrainFile.Ready
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            downloaded.delete()
            state.value = BrainFile.Failed("No se ha podido preparar: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private class Row(val status: Int, val reason: Int, val done: Long, val total: Long, val path: String?)

    private fun query(id: Long): Row? = runCatching {
        downloads.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return@use null
            val uri = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
            Row(
                status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
                done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                path = uri?.let { Uri.parse(it).path },
            )
        }
    }.getOrNull()

    private fun paused(reason: Int): String = when (reason) {
        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "Esperando a tener wifi"
        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Sin conexión: seguirá cuando vuelva"
        DownloadManager.PAUSED_WAITING_TO_RETRY -> "Se ha cortado: lo reintento enseguida"
        else -> "En pausa"
    }

    private fun failure(reason: Int): String = when (reason) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "No hay espacio suficiente en el móvil."
        DownloadManager.ERROR_CANNOT_RESUME -> "La descarga se ha cortado y no se puede seguir. Prueba de nuevo."
        DownloadManager.ERROR_HTTP_DATA_ERROR, DownloadManager.ERROR_TOO_MANY_REDIRECTS, DownloadManager.ERROR_UNHANDLED_HTTP_CODE ->
            "El servidor del modelo no ha respondido bien. Prueba más tarde."
        DownloadManager.ERROR_FILE_ERROR, DownloadManager.ERROR_DEVICE_NOT_FOUND -> "No se ha podido guardar el archivo."
        in 400..599 -> "El servidor del modelo ha respondido con un error ($reason)."
        else -> "La descarga ha fallado. Prueba de nuevo."
    }

    companion object {
        const val FILE_NAME = "gemma-4-E2B-it.litertlm"
        /** Fijado a una versión concreta del repositorio, para que la huella no cambie. */
        const val URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/b3ca0d2f076785a8f4b2219ddbd2bdb99954eae1/gemma-4-E2B-it.litertlm"
        const val SIZE = 2_588_147_712L
        const val SHA256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c"
        private const val MARGIN = 300_000_000L
        private const val KEY_ID = "download_id"
    }
}
