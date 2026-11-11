package com.monso.launcher.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class StatusTextTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private fun at(text: String): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun bateria() {
        assertEquals("Cargando 82 % · llena en 35 min", StatusText.battery(82, charging = true, minutesToFull = 35))
        assertEquals("Cargando 40 % · llena en 1 h 5 min", StatusText.battery(40, charging = true, minutesToFull = 65))
        assertEquals("Cargando 82 %", StatusText.battery(82, charging = true, minutesToFull = null))
        assertEquals("Cargada", StatusText.battery(100, charging = true, minutesToFull = 0))
        assertEquals("Batería 15 %", StatusText.battery(15, charging = false, minutesToFull = null))
        // Sin cargar y con batería de sobra, nada.
        assertNull(StatusText.battery(64, charging = false, minutesToFull = null))
        assertNull(StatusText.battery(-1, charging = false, minutesToFull = null))
    }

    @Test
    fun alarma() {
        val now = at("2026-11-11T23:10")
        assertEquals("Alarma 07:30", StatusText.alarm(at("2026-11-12T07:30"), now, use24h = true, zone = zone))
        assertEquals("Alarma 7:30 a. m.", StatusText.alarm(at("2026-11-12T07:30"), now, use24h = false, zone = zone))
        assertEquals("Alarma 12:15 p. m.", StatusText.alarm(at("2026-11-12T12:15"), now, use24h = false, zone = zone))
        // Más allá de un día, o ya pasada: no se dice.
        assertNull(StatusText.alarm(at("2026-11-13T07:30"), now, use24h = true, zone = zone))
        assertNull(StatusText.alarm(at("2026-11-11T22:00"), now, use24h = true, zone = zone))
    }

    @Test
    fun lluvia() {
        assertEquals("Lluvia 60 %", StatusText.rain(60))
        assertNull(StatusText.rain(30))
        assertNull(StatusText.rain(null))
    }
}
