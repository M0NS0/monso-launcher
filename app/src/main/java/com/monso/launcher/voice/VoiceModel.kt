package com.monso.launcher.voice

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

sealed interface ModelState {
    data object Missing : ModelState
    /** progress de 0 a 1, o negativo si no se sabe el tamaño. */
    data class Downloading(val progress: Float) : ModelState
    data object Unpacking : ModelState
    data object Ready : ModelState
    data class Failed(val message: String) : ModelState
}

/**
 * El modelo de voz en español con el que Monso reconoce «Oye Monso» sin conexión.
 * Se descarga una vez (39 MB) y se guarda en la memoria de la app.
 */
class VoiceModel(private val context: Context, private val scope: CoroutineScope) {
    private val root = File(context.filesDir, "voz")
    val dir = File(root, NAME)
    private val marker = File(dir, ".monso-ok")
    private val state = MutableStateFlow(if (marker.exists()) ModelState.Ready else ModelState.Missing)
    val states: StateFlow<ModelState> = state
    private var job: Job? = null

    fun isReady(): Boolean = marker.exists()

    /** Descarga y prepara el modelo si falta. No hace nada si ya está o se está descargando. */
    fun ensure() {
        if (isReady()) {
            state.value = ModelState.Ready
            return
        }
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            try {
                val zip = download()
                unpack(zip)
                state.value = ModelState.Ready
            } catch (e: CancellationException) {
                state.value = ModelState.Missing
                throw e
            } catch (e: Exception) {
                state.value = ModelState.Failed(friendly(e))
            }
        }
    }

    fun delete() {
        job?.cancel()
        root.deleteRecursively()
        File(context.cacheDir, "$NAME.zip").delete()
        state.value = ModelState.Missing
    }

    private suspend fun download(): File {
        val zip = File(context.cacheDir, "$NAME.zip")
        state.value = ModelState.Downloading(0f)
        val conn = (URL(URL_MODEL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        try {
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { input ->
                zip.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastShown = -1
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        val percent = if (total > 0) (done * 100 / total).toInt() else -1
                        if (percent != lastShown) {
                            lastShown = percent
                            state.value = ModelState.Downloading(if (total > 0) done.toFloat() / total else -1f)
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (SHA256.isNotEmpty() && hash != SHA256) {
                zip.delete()
                throw IOException("el archivo descargado no es el esperado")
            }
        } finally {
            conn.disconnect()
        }
        return zip
    }

    private suspend fun unpack(zip: File) {
        state.value = ModelState.Unpacking
        val tmp = File(root, "tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        val base = tmp.canonicalPath + File.separator
        ZipInputStream(BufferedInputStream(FileInputStream(zip))).use { zin ->
            var entry = zin.nextEntry
            while (entry != null) {
                coroutineContext.ensureActive()
                val out = File(tmp, entry.name)
                if (!out.canonicalPath.startsWith(base)) throw IOException("archivo no válido en el modelo")
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zin.copyTo(it) }
                }
                entry = zin.nextEntry
            }
        }
        // El zip trae una carpeta con el nombre del modelo; por si acaso, se busca la que tenga el modelo acústico.
        val unpacked = sequenceOf(File(tmp, NAME), tmp).plus(tmp.listFiles().orEmpty().asSequence())
            .firstOrNull { File(it, "am/final.mdl").exists() }
            ?: throw IOException("el modelo está incompleto")
        dir.deleteRecursively()
        if (!unpacked.renameTo(dir)) throw IOException("no se ha podido guardar el modelo")
        File(dir, ".monso-ok").writeText(NAME)
        tmp.deleteRecursively()
        zip.delete()
    }

    private fun friendly(e: Exception): String = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException -> "Sin conexión. Prueba de nuevo con internet."
        is java.net.SocketTimeoutException -> "La descarga se ha cortado. Prueba de nuevo."
        else -> "No se ha podido preparar: ${e.message ?: e.javaClass.simpleName}"
    }

    companion object {
        const val NAME = "vosk-model-small-es-0.42"
        const val URL_MODEL = "https://alphacephei.com/vosk/models/$NAME.zip"
        const val SIZE_MB = 39

        /** Huella del zip oficial (39 817 833 bytes); si no coincide, no se usa. */
        const val SHA256 = "09b239888f633ef2f0b4e09736e3d9936acfd810bc65d53fad45261762c6511f"
    }
}
