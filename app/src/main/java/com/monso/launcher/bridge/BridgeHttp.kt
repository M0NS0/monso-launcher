package com.monso.launcher.bridge

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Una petición HTTP ya leída. Las cabeceras van en minúsculas. */
class HttpRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    fun header(name: String): String? = headers[name.lowercase()]
    val bodyText: String get() = String(body, Charsets.UTF_8)

    /** «1», «true», «si» o «sí» en la query. */
    fun flag(name: String): Boolean {
        val value = query[name] ?: return false
        return value.trim().lowercase() in TRUE
    }

    private companion object {
        val TRUE = setOf("1", "true", "si", "sí", "yes")
    }
}

/** La petición no se puede atender: se contesta con este código. */
class HttpProblem(val status: Int, message: String) : Exception(message)

/**
 * Lo mínimo de HTTP/1.1 para el puente, sin Android: leer una petición (con topes), escribir una respuesta y
 * comprobar quién llama y con qué clave. Una petición por conexión (siempre «Connection: close»).
 */
object BridgeHttp {
    const val MAX_BODY = 256 * 1024
    const val MAX_LINE = 8 * 1024
    const val MAX_HEADERS = 64

    // ------------------------------------------------------------ leer

    fun read(input: InputStream, maxBody: Int = MAX_BODY): HttpRequest {
        val requestLine = readLine(input) ?: throw HttpProblem(400, "Petición vacía.")
        val parts = requestLine.split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) throw HttpProblem(400, "Línea de petición no válida.")
        val method = parts[0]
        if (method.isEmpty() || !method.all { it in 'A'..'Z' }) throw HttpProblem(400, "Método no válido.")
        val target = parts[1]
        if (!target.startsWith("/")) throw HttpProblem(400, "Ruta no válida.")

        val headers = LinkedHashMap<String, String>()
        var count = 0
        while (true) {
            val line = readLine(input) ?: throw HttpProblem(400, "Cabeceras incompletas.")
            if (line.isEmpty()) break
            if (++count > MAX_HEADERS) throw HttpProblem(431, "Demasiadas cabeceras.")
            val colon = line.indexOf(':')
            if (colon <= 0) throw HttpProblem(400, "Cabecera no válida.")
            val name = line.substring(0, colon).trim().lowercase()
            val value = line.substring(colon + 1).trim()
            if (name.isEmpty() || name.any { it == ' ' || it == '\t' }) throw HttpProblem(400, "Cabecera no válida.")
            val previous = headers[name]
            headers[name] = when {
                previous == null -> value
                // Dos longitudes distintas: no se sabe dónde acaba el cuerpo.
                name == "content-length" -> if (previous == value) value else throw HttpProblem(400, "Content-Length repetido.")
                else -> "$previous, $value"
            }
        }
        if (headers.containsKey("transfer-encoding")) throw HttpProblem(501, "Transfer-Encoding no admitido: manda Content-Length.")
        val length = headers["content-length"]?.let { it.toLongOrNull() ?: throw HttpProblem(400, "Content-Length no válido.") } ?: 0L
        if (length < 0) throw HttpProblem(400, "Content-Length no válido.")
        if (length > maxBody) throw HttpProblem(413, "El cuerpo pasa de ${maxBody / 1024} KB.")
        val body = readExactly(input, length.toInt())

        val q = target.indexOf('?')
        val path = if (q >= 0) target.substring(0, q) else target
        val query = if (q >= 0) parseQuery(target.substring(q + 1)) else emptyMap()
        return HttpRequest(method, path, query, headers, body)
    }

    /** Una línea terminada en \n (sin \r). null si la conexión se cierra antes de empezarla. */
    internal fun readLine(input: InputStream): String? {
        val out = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b == -1) {
                if (out.size() == 0) return null
                throw HttpProblem(400, "Línea cortada.")
            }
            if (b == '\n'.code) break
            if (out.size() >= MAX_LINE) throw HttpProblem(431, "Línea demasiado larga.")
            out.write(b)
        }
        val bytes = out.toByteArray()
        val end = if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes.size - 1 else bytes.size
        return String(bytes, 0, end, Charsets.ISO_8859_1)
    }

    private fun readExactly(input: InputStream, length: Int): ByteArray {
        val body = ByteArray(length)
        var done = 0
        while (done < length) {
            val n = try {
                input.read(body, done, length - done)
            } catch (e: EOFException) {
                -1
            }
            if (n == -1) throw HttpProblem(400, "El cuerpo es más corto que Content-Length.")
            done += n
        }
        return body
    }

    fun parseQuery(raw: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (pair in raw.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) pair.substring(0, eq) else pair
            val value = if (eq >= 0) pair.substring(eq + 1) else ""
            try {
                out[URLDecoder.decode(key, "UTF-8")] = URLDecoder.decode(value, "UTF-8")
            } catch (e: IllegalArgumentException) {
                throw HttpProblem(400, "Query no válida.")
            }
        }
        return out
    }

    // ------------------------------------------------------------ escribir

    fun response(status: Int, json: String): ByteArray {
        val body = json.toByteArray(Charsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason(status)).append("\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n")
            if (status == 401) append("WWW-Authenticate: Bearer\r\n")
            append("\r\n")
        }
        return head.toByteArray(Charsets.ISO_8859_1) + body
    }

    fun reason(status: Int): String = when (status) {
        200 -> "OK"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        409 -> "Conflict"
        413 -> "Payload Too Large"
        431 -> "Request Header Fields Too Large"
        500 -> "Internal Server Error"
        501 -> "Not Implemented"
        503 -> "Service Unavailable"
        else -> "Error"
    }

    // ------------------------------------------------------------ quién y con qué clave

    /**
     * Solo se atiende a Tailscale (100.64.0.0/10, el espacio CGNAT que reparte a cada aparato) y al propio móvil.
     * [address] son los bytes de la IP (4 u 16).
     */
    fun isAllowedAddress(address: ByteArray): Boolean = when (address.size) {
        4 -> isAllowedV4(address[0].toInt() and 0xFF, address[1].toInt() and 0xFF)
        16 -> {
            val loopback = (0 until 15).all { address[it] == 0.toByte() } && address[15] == 1.toByte()
            // ::ffff:a.b.c.d, la IPv4 vista por un socket de IPv6.
            val mapped = (0 until 10).all { address[it] == 0.toByte() } && address[10] == 0xFF.toByte() && address[11] == 0xFF.toByte()
            loopback || (mapped && isAllowedV4(address[12].toInt() and 0xFF, address[13].toInt() and 0xFF))
        }
        else -> false
    }

    private fun isAllowedV4(a: Int, b: Int): Boolean = a == 127 || (a == 100 && (b and 0xC0) == 0x40)

    /** La clave de «Authorization: Bearer <clave>», o null. */
    fun bearer(header: String?): String? {
        val h = header?.trim() ?: return null
        if (h.length < 7 || !h.regionMatches(0, "Bearer ", 0, 7, ignoreCase = true)) return null
        return h.substring(7).trim().ifEmpty { null }
    }

    /**
     * Compara en tiempo constante. Se comparan los SHA-256 para que tampoco se note la longitud de la clave buena.
     * Sin clave guardada no entra nadie.
     */
    fun tokenMatches(given: String?, expected: String?): Boolean {
        if (given.isNullOrEmpty() || expected.isNullOrEmpty()) return false
        val sha = MessageDigest.getInstance("SHA-256")
        val a = sha.digest(given.toByteArray(Charsets.UTF_8))
        val b = MessageDigest.getInstance("SHA-256").digest(expected.toByteArray(Charsets.UTF_8))
        return MessageDigest.isEqual(a, b)
    }

    /** Una clave nueva: 24 bytes al azar en base64url sin relleno (32 caracteres). */
    fun newToken(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
