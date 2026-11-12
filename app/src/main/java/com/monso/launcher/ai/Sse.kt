package com.monso.launcher.ai

import java.io.BufferedReader

/**
 * Lee un flujo de server-sent events línea a línea: junta las líneas «data:» de cada evento y lo entrega
 * al llegar la línea en blanco que lo cierra (o al acabar el flujo).
 */
class SseReader(private val onEvent: (event: String, data: String) -> Unit) {
    private var event = ""
    private val data = StringBuilder()

    fun readAll(reader: BufferedReader) {
        while (true) {
            val line = reader.readLine() ?: break
            line(line)
        }
        flush()
    }

    fun line(line: String) {
        when {
            line.isEmpty() -> flush()
            line.startsWith(":") -> Unit
            line.startsWith("event:") -> event = line.removePrefix("event:").trim()
            line.startsWith("data:") -> {
                if (data.isNotEmpty()) data.append('\n')
                data.append(line.removePrefix("data:").removePrefix(" "))
            }
        }
    }

    private fun flush() {
        if (data.isNotEmpty()) onEvent(event, data.toString())
        event = ""
        data.setLength(0)
    }
}
