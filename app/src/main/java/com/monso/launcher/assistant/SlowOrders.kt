package com.monso.launcher.assistant

import android.content.Context
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Órdenes sencillas que no se han entendido al momento y ha tenido que hacer el cerebro (más lento). Las últimas van
 * en el diagnóstico, para añadir esas formas de decirlo y que la próxima vez sean instantáneas. No se apuntan
 * llamadas, mensajes, citas, rutas ni búsquedas (llevan nombres o textos del cliente).
 */
object SlowOrders {
    private const val FILE = "ordenes-por-el-cerebro.txt"
    private const val MAX = 40
    private val PRIVATE = setOf(
        "llamar", "enviar_mensaje", "responder_aviso", "leer_avisos", "descartar_avisos", "crear_evento", "crear_recordatorio",
        "consultar_agenda", "buscar_en_internet", "navegar", "objetivos", "leer_pantalla",
    )

    @Synchronized
    fun note(context: Context, query: String, tools: List<String>, millis: Long) {
        if (tools.isEmpty() || tools.any { it in PRIVATE }) return
        runCatching {
            val file = File(context.filesDir, FILE)
            val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
            val line = "$time · «${query.replace('\n', ' ').take(120)}» → ${tools.distinct().joinToString()} ($millis ms)"
            val lines = (if (file.exists()) file.readLines() else emptyList()) + line
            file.writeText(lines.takeLast(MAX).joinToString("\n", postfix = "\n"))
        }
    }

    fun read(context: Context): String =
        runCatching { File(context.filesDir, FILE).takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()
}
