package com.monso.launcher.data.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class EventWhenTest {
    private val zone = ZoneId.of("Europe/Madrid")

    private fun at(text: String): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun whenIs(begin: String, end: String, now: String) = EventWhen.relative(at(begin), at(end), at(now), zone)

    @Test
    fun prontoYHoy() {
        assertEquals("en 20 min", whenIs("2026-11-11T10:20", "2026-11-11T11:00", "2026-11-11T10:00"))
        assertEquals("en 1 min", whenIs("2026-11-11T10:00:30", "2026-11-11T11:00", "2026-11-11T10:00"))
        assertEquals("en 1 h", whenIs("2026-11-11T11:00", "2026-11-11T12:00", "2026-11-11T10:00"))
        assertEquals("en 2 h 5 min", whenIs("2026-11-11T12:05", "2026-11-11T13:00", "2026-11-11T10:00"))
        assertEquals("", whenIs("2026-11-11T18:00", "2026-11-11T19:00", "2026-11-11T10:00"))
    }

    @Test
    fun enCurso() {
        assertEquals("hasta las 11:30", whenIs("2026-11-11T10:00", "2026-11-11T11:30", "2026-11-11T10:45"))
        // Si acaba otro día, basta con «ahora».
        assertEquals("ahora", whenIs("2026-11-11T22:00", "2026-11-12T02:00", "2026-11-11T23:00"))
    }

    @Test
    fun otrosDias() {
        assertEquals("mañana", whenIs("2026-11-12T09:00", "2026-11-12T10:00", "2026-11-11T22:00"))
        // Antes, todo lo que no era hoy salía como «mañana».
        assertEquals("pasado mañana", whenIs("2026-11-13T09:00", "2026-11-13T10:00", "2026-11-11T23:30"))
        assertEquals("el sábado", whenIs("2026-11-14T09:00", "2026-11-14T10:00", "2026-11-11T23:30"))
        // Pasada la medianoche, una reunión a primera hora es «en 1 h…», no «mañana».
        assertEquals("en 1 h 30 min", whenIs("2026-11-12T01:30", "2026-11-12T02:00", "2026-11-12T00:00"))
        assertEquals("en 2 h 30 min", whenIs("2026-11-12T00:30", "2026-11-12T02:00", "2026-11-11T22:00"))
    }
}
