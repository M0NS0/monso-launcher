package com.monso.launcher.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class BridgeHttpTest {
    private fun ip(vararg parts: Int) = ByteArray(parts.size) { parts[it].toByte() }

    private fun read(raw: String, maxBody: Int = BridgeHttp.MAX_BODY) =
        BridgeHttp.read(ByteArrayInputStream(raw.toByteArray(Charsets.UTF_8)), maxBody)

    private fun status(raw: String, maxBody: Int = BridgeHttp.MAX_BODY): Int =
        assertThrows(HttpProblem::class.java) { read(raw, maxBody) }.status

    @Test
    fun soloTailscaleYElPropioMovil() {
        assertTrue(BridgeHttp.isAllowedAddress(ip(100, 64, 0, 1)))
        assertTrue(BridgeHttp.isAllowedAddress(ip(100, 101, 7, 33)))
        assertTrue(BridgeHttp.isAllowedAddress(ip(100, 127, 255, 255)))
        assertTrue(BridgeHttp.isAllowedAddress(ip(127, 0, 0, 1)))
        // Justo fuera de 100.64.0.0/10.
        assertFalse(BridgeHttp.isAllowedAddress(ip(100, 63, 255, 255)))
        assertFalse(BridgeHttp.isAllowedAddress(ip(100, 128, 0, 1)))
        // La wifi de casa, el operador, cualquiera.
        assertFalse(BridgeHttp.isAllowedAddress(ip(192, 168, 1, 20)))
        assertFalse(BridgeHttp.isAllowedAddress(ip(10, 0, 0, 2)))
        assertFalse(BridgeHttp.isAllowedAddress(ip(8, 8, 8, 8)))
        assertFalse(BridgeHttp.isAllowedAddress(ByteArray(0)))
        // IPv6: ::1 sí; ::ffff:100.100.1.2 sí; ::ffff:192.168.1.2 no; una cualquiera no.
        val loop6 = ByteArray(16).also { it[15] = 1 }
        assertTrue(BridgeHttp.isAllowedAddress(loop6))
        val mapped = ByteArray(16).also { it[10] = -1; it[11] = -1; it[12] = 100; it[13] = 100; it[14] = 1; it[15] = 2 }
        assertTrue(BridgeHttp.isAllowedAddress(mapped))
        val mappedLan = mapped.copyOf().also { it[12] = 192.toByte(); it[13] = 168.toByte() }
        assertFalse(BridgeHttp.isAllowedAddress(mappedLan))
        val other6 = ByteArray(16).also { it[0] = 0xfd.toByte(); it[1] = 0x7a; it[15] = 1 }
        assertFalse(BridgeHttp.isAllowedAddress(other6))
    }

    @Test
    fun leeUnaPeticionCompleta() {
        val body = """{"tipo":"escribir","texto":"Hola, ¿qué tal?"}"""
        val bytes = body.toByteArray(Charsets.UTF_8).size
        val req = read(
            "POST /accion?imagen=1&compacta=0&nombre=Laura%20G%C3%B3mez HTTP/1.1\r\n" +
                "Host: 100.100.1.2:8765\r\n" +
                "Authorization: Bearer abc\r\n" +
                "Content-Type: application/json\r\n" +
                "Content-Length: $bytes\r\n\r\n" + body,
        )
        assertEquals("POST", req.method)
        assertEquals("/accion", req.path)
        assertEquals("1", req.query["imagen"])
        assertEquals("Laura Gómez", req.query["nombre"])
        assertTrue(req.flag("imagen"))
        assertFalse(req.flag("compacta"))
        assertFalse(req.flag("falta"))
        assertEquals("Bearer abc", req.header("Authorization"))
        assertEquals("application/json", req.header("content-type"))
        assertEquals(body, req.bodyText)
    }

    @Test
    fun getSinCuerpoYSoloSaltosDeLinea() {
        val req = read("GET /estado HTTP/1.1\nHost: x\n\n")
        assertEquals("GET", req.method)
        assertEquals("/estado", req.path)
        assertTrue(req.query.isEmpty())
        assertEquals(0, req.body.size)
    }

    @Test
    fun peticionesMalas() {
        assertEquals(400, status(""))
        assertEquals(400, status("GET /estado\r\n\r\n"))
        assertEquals(400, status("get /estado HTTP/1.1\r\n\r\n"))
        assertEquals(400, status("GET estado HTTP/1.1\r\n\r\n"))
        assertEquals(400, status("GET /estado HTTP/2\r\n\r\n"))
        assertEquals(400, status("GET /estado HTTP/1.1\r\nSinDosPuntos\r\n\r\n"))
        // Se corta antes de acabar las cabeceras.
        assertEquals(400, status("GET /estado HTTP/1.1\r\nHost: x\r\n"))
        // Cuerpo más corto de lo anunciado.
        assertEquals(400, status("POST /accion HTTP/1.1\r\nContent-Length: 10\r\n\r\n{}"))
        assertEquals(400, status("POST /accion HTTP/1.1\r\nContent-Length: diez\r\n\r\n"))
        assertEquals(400, status("POST /accion HTTP/1.1\r\nContent-Length: -1\r\n\r\n"))
        assertEquals(400, status("POST /accion HTTP/1.1\r\nContent-Length: 2\r\nContent-Length: 3\r\n\r\n{}"))
        assertEquals(400, status("GET /pantalla?x=%ZZ HTTP/1.1\r\n\r\n"))
        assertEquals(501, status("POST /accion HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n0\r\n\r\n"))
    }

    @Test
    fun topes() {
        assertEquals(413, status("POST /accion HTTP/1.1\r\nContent-Length: 11\r\n\r\n01234567890", maxBody = 10))
        assertEquals(431, status("GET /" + "a".repeat(BridgeHttp.MAX_LINE + 10) + " HTTP/1.1\r\n\r\n"))
        val many = (1..BridgeHttp.MAX_HEADERS + 1).joinToString("") { "X-$it: 1\r\n" }
        assertEquals(431, status("GET /estado HTTP/1.1\r\n$many\r\n"))
        // Justo en el tope sí vale.
        val ok = read("POST /accion HTTP/1.1\r\nContent-Length: 10\r\n\r\n0123456789", maxBody = 10)
        assertEquals("0123456789", ok.bodyText)
    }

    @Test
    fun respuestaConLongitudYCierre() {
        val text = String(BridgeHttp.response(200, """{"ok":true,"app":"Mañana"}"""), Charsets.UTF_8)
        assertTrue(text.startsWith("HTTP/1.1 200 OK\r\n"))
        assertTrue(text.contains("Content-Type: application/json; charset=utf-8\r\n"))
        // «ñ» son dos bytes en UTF-8.
        assertTrue(text.contains("Content-Length: 27\r\n"))
        assertTrue(text.contains("Connection: close\r\n"))
        assertTrue(text.endsWith("\r\n\r\n{\"ok\":true,\"app\":\"Mañana\"}"))
        assertTrue(String(BridgeHttp.response(401, "{}"), Charsets.UTF_8).contains("WWW-Authenticate: Bearer\r\n"))
    }

    @Test
    fun claveBearer() {
        assertEquals("abc", BridgeHttp.bearer("Bearer abc"))
        assertEquals("abc", BridgeHttp.bearer("bearer   abc  "))
        assertNull(BridgeHttp.bearer(null))
        assertNull(BridgeHttp.bearer("Basic YWJj"))
        assertNull(BridgeHttp.bearer("Bearer "))
        assertNull(BridgeHttp.bearer("Bearerabc"))
    }

    @Test
    fun claveEnTiempoConstante() {
        val good = BridgeHttp.newToken()
        assertTrue(BridgeHttp.tokenMatches(good, good))
        assertTrue(BridgeHttp.tokenMatches(String(good.toCharArray()), good))
        assertFalse(BridgeHttp.tokenMatches(good.dropLast(1) + if (good.last() == 'A') "B" else "A", good))
        // Longitudes distintas: no vale ni un prefijo ni una más larga.
        assertFalse(BridgeHttp.tokenMatches(good.take(10), good))
        assertFalse(BridgeHttp.tokenMatches(good + "x", good))
        assertFalse(BridgeHttp.tokenMatches("", good))
        assertFalse(BridgeHttp.tokenMatches(null, good))
        // Sin clave guardada no entra nadie, ni con una vacía.
        assertFalse(BridgeHttp.tokenMatches("", ""))
        assertFalse(BridgeHttp.tokenMatches("algo", null))
    }

    @Test
    fun clavesNuevas() {
        val a = BridgeHttp.newToken()
        val b = BridgeHttp.newToken()
        assertEquals(32, a.length)
        assertTrue(a.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertNotEquals(a, b)
        assertEquals(24, java.util.Base64.getUrlDecoder().decode(a).size)
    }
}
