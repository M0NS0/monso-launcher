package com.monso.launcher.system

import android.content.Context
import com.monso.launcher.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * El último cierre inesperado de Monso, guardado en el móvil para que vaya en «Compartir el diagnóstico» aunque haya
 * pasado tiempo (el registro de Android se borra solo al poco). No lleva datos personales: la versión, el hilo y dónde
 * falló.
 */
object CrashLog {
    private const val FILE = "ultimo-cierre.txt"

    /** Apunta los cierres inesperados y deja que Android siga como siempre (cerrar la app). */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { save(app, thread.name, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun save(context: Context, thread: String, error: Throwable) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val text = buildString {
            appendLine("Cierre inesperado · " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
            appendLine("Versión ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · hilo «$thread»")
            append(trace.take(48_000))
        }
        File(context.filesDir, FILE).writeText(text)
    }

    /** El último cierre apuntado, o null si no ha habido ninguno. */
    fun read(context: Context): String? =
        runCatching { File(context.filesDir, FILE).takeIf { it.exists() }?.readText() }.getOrNull()
}
