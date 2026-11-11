package com.monso.launcher.system

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.content.FileProvider
import com.monso.launcher.BuildConfig
import com.monso.launcher.assistant.SlowOrders
import com.monso.launcher.data.AppGraph
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Un informe para saber qué pasa en el móvil del cliente sin tenerlo delante: versión, móvil, cómo va el
 * cerebro (GPU o procesador y por qué), la voz, y el registro de Monso (solo el suyo: Android no deja a una app
 * leer el de las demás). No lleva claves ni el contenido de los avisos; lo comparte el cliente si quiere.
 */
object Diagnostics {
    private const val AUTHORITY_SUFFIX = ".archivos"

    /** Escribe el informe (tarda un momento: llamar fuera del hilo principal). */
    fun build(context: Context, graph: AppGraph): File {
        val dir = File(context.cacheDir, "diagnostico").apply { mkdirs() }
        val file = File(dir, "monso-diagnostico.txt")
        val ai = graph.config.current.ai
        val text = buildString {
            appendLine("Diagnóstico de Monso · " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")))
            appendLine("Versión: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Móvil: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Chip: ${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL} · ${Build.HARDWARE} · ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("Memoria: " + memory(context))
            appendLine()
            appendLine("IA: ${ai.provider} · respuesta en voz: ${ai.speak} · conversación seguida: ${ai.conversation} · escucha continua: ${ai.liveListening}")
            appendLine("Cerebro: archivo ${graph.brain.model.states.value} · estado ${graph.brain.statuses.value}")
            appendLine(graph.brain.gpuReport())
            appendLine("OpenCL: " + openCl())
            appendLine()
            appendLine("Voz: reconocimiento ${available { SpeechRecognizer.isRecognitionAvailable(context) }}, en el móvil ${available { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }}")
            appendLine("Servicio de reconocimiento: " + (runCatching { Settings.Secure.getString(context.contentResolver, "voice_recognition_service") }.getOrNull() ?: "?"))
            appendLine("Asistente: " + (runCatching { Settings.Secure.getString(context.contentResolver, "assistant") }.getOrNull() ?: "?"))
            appendLine()
            appendLine("Órdenes sencillas que ha tenido que hacer el cerebro (para que la próxima vez vayan al momento):")
            appendLine(SlowOrders.read(context).ifBlank { "(ninguna)" })
            appendLine()
            appendLine("Configuración: ${graph.config.loadedFrom}")
            appendLine()
            appendLine("Último cierre inesperado:")
            appendLine(CrashLog.read(context) ?: "(ninguno)")
            appendLine()
            appendLine("Registro de Monso (lo último):")
            append(ownLog())
        }
        file.writeText(text)
        return file
    }

    /** Abre «Compartir» con el informe, para mandarlo por donde quiera el cliente. */
    fun share(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + AUTHORITY_SUFFIX, file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico de Monso ${BuildConfig.VERSION_NAME}")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Enviar el diagnóstico").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun available(check: () -> Boolean): String = runCatching { if (check()) "sí" else "no" }.getOrDefault("?")

    private fun memory(context: Context): String = runCatching {
        val am = context.getSystemService(android.app.ActivityManager::class.java)
        val info = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        "%.1f GB en total, %.1f GB libres%s".format(info.totalMem / 1e9, info.availMem / 1e9, if (info.lowMemory) " (poca memoria)" else "")
    }.getOrDefault("?")

    /** Si el móvil ofrece OpenCL a las apps (lo que usa el cerebro con la GPU). */
    private fun openCl(): String {
        val libs = listOf("/vendor/lib64/libOpenCL.so", "/system/vendor/lib64/libOpenCL.so", "/system/lib64/libOpenCL.so", "/vendor/lib64/egl/libGLES_mali.so")
            .filter { runCatching { File(it).exists() }.getOrDefault(false) }
        val public = runCatching { File("/vendor/etc/public.libraries.txt").readLines().any { it.trim().startsWith("libOpenCL") } }.getOrNull()
        return (if (libs.isEmpty()) "no se ven las librerías" else libs.joinToString()) +
            " · en la lista pública del fabricante: " + when (public) {
                true -> "sí"
                false -> "no"
                null -> "no se puede leer"
            }
    }

    /** El registro de las últimas horas de Monso (Android solo deja leer el de la propia app). */
    private fun ownLog(): String = runCatching {
        val process = ProcessBuilder("logcat", "-d", "-v", "time", "-b", "main", "-b", "crash", "-t", "4000")
            .redirectErrorStream(true)
            .start()
        val out = process.inputStream.bufferedReader().readText()
        process.waitFor()
        out.takeLast(600_000)
    }.getOrElse { "No se ha podido leer el registro: ${it.message}" }
}
