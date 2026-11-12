package com.monso.launcher.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpError(val code: Int, val body: String) : IOException("HTTP $code")

/** Peticiones HTTP sencillas que se cortan en cuanto se cancela la corrutina (botón «Parar»). */
object Http {
    suspend fun post(url: String, body: String, headers: Map<String, String>, readTimeoutMs: Int = 90_000): String =
        request("POST", url, body, headers, readTimeoutMs)

    suspend fun get(url: String, headers: Map<String, String>): String = request("GET", url, null, headers, 20_000)

    /**
     * Petición con respuesta por eventos (server-sent events): [onEvent] recibe cada evento (su nombre, o "" si no
     * lo tiene, y sus datos) en cuanto llega, para ir diciendo la respuesta mientras se escribe. Si la respuesta no
     * es correcta, lanza [HttpError] con el cuerpo, igual que [post].
     */
    suspend fun stream(
        url: String,
        body: String,
        headers: Map<String, String>,
        readTimeoutMs: Int = 60_000,
        onEvent: (event: String, data: String) -> Unit,
    ): Unit = coroutineScope {
        val connection = URL(url).openConnection() as HttpURLConnection
        val watcher = launch {
            try {
                awaitCancellation()
            } finally {
                connection.disconnect()
            }
        }
        try {
            withContext(Dispatchers.IO) {
                connection.requestMethod = "POST"
                connection.connectTimeout = 15_000
                // Entre trozo y trozo: si el servicio se queda callado tanto tiempo, se da por perdido.
                connection.readTimeout = readTimeoutMs
                connection.setRequestProperty("accept", "text/event-stream")
                headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                connection.doOutput = true
                connection.setRequestProperty("content-type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val text = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    throw HttpError(code, text)
                }
                val reader = connection.inputStream.bufferedReader(Charsets.UTF_8)
                reader.use { SseReader(onEvent).readAll(it) }
            }
        } finally {
            watcher.cancel()
            connection.disconnect()
        }
    }

    private suspend fun request(
        method: String,
        url: String,
        body: String?,
        headers: Map<String, String>,
        readTimeoutMs: Int,
    ): String = coroutineScope {
        val connection = URL(url).openConnection() as HttpURLConnection
        // Si cancelan, cerrar la conexión desbloquea la lectura que está en curso.
        val watcher = launch {
            try {
                awaitCancellation()
            } finally {
                connection.disconnect()
            }
        }
        try {
            withContext(Dispatchers.IO) {
                connection.requestMethod = method
                connection.connectTimeout = 15_000
                connection.readTimeout = readTimeoutMs
                connection.setRequestProperty("accept", "application/json")
                headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("content-type", "application/json")
                    connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) throw HttpError(code, text)
                text
            }
        } finally {
            watcher.cancel()
            connection.disconnect()
        }
    }
}
