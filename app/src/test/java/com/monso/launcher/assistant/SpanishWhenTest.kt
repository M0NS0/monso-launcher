package com.monso.launcher.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class SpanishWhenTest {
    /** Sábado 24 de octubre de 2026, a las 12:30. */
    private val now = LocalDateTime.of(2026, 10, 24, 12, 30)

    private fun at(text: String) = SpanishWhen.parse(text, now)

    @Test
    fun formatoFijo() {
        assertEquals(LocalDateTime.of(2026, 10, 27, 17, 0), at("2026-10-27 17:00"))
        assertEquals(LocalDateTime.of(2026, 10, 27, 9, 0), at("2026-10-27"))
    }

    @Test
    fun relativo() {
        assertEquals(LocalDateTime.of(2026, 10, 24, 12, 50), at("dentro de 20 minutos"))
        assertEquals(LocalDateTime.of(2026, 10, 24, 12, 50), at("dentro de veinte minutos"))
        assertEquals(LocalDateTime.of(2026, 10, 24, 13, 0), at("en media hora"))
        assertEquals(LocalDateTime.of(2026, 10, 24, 13, 30), at("en una hora"))
        assertEquals(LocalDateTime.of(2026, 10, 24, 15, 0), at("en 2 horas y media"))
    }

    @Test
    fun diasYHoras() {
        assertEquals(LocalDateTime.of(2026, 10, 25, 17, 0), at("mañana a las 5 de la tarde"))
        assertEquals(LocalDateTime.of(2026, 10, 27, 17, 0), at("el martes a las cinco de la tarde"))
        assertEquals(LocalDateTime.of(2026, 10, 25, 7, 0), at("mañana a las 7"))
        assertEquals(LocalDateTime.of(2026, 10, 26, 12, 0), at("pasado mañana a mediodía"))
        assertEquals(LocalDateTime.of(2026, 10, 30, 10, 0), at("el viernes a las 10"))
        assertEquals(LocalDateTime.of(2026, 10, 24, 18, 0), at("hoy a las 18:00"))
        assertEquals(LocalDateTime.of(2026, 10, 24, 18, 0), at("esta tarde a las 6"))
        assertEquals(LocalDateTime.of(2026, 10, 27, 10, 30), at("el 27 de octubre a las 10:30"))
        assertEquals(LocalDateTime.of(2026, 10, 24, 19, 30), at("a las siete y media de la tarde"))
        assertEquals(LocalDateTime.of(2026, 10, 24, 17, 45), at("a las seis menos cuarto"))
        assertEquals(LocalDateTime.of(2026, 10, 25, 9, 0), at("mañana por la mañana"))
    }

    @Test
    fun horaQueYaHaPasado() {
        // A las 12:30, «a las 9» solo puede ser esta noche.
        assertEquals(LocalDateTime.of(2026, 10, 24, 21, 0), at("a las 9"))
        // «El sábado a las 10», dicho el sábado a las 12:30, es el de la semana que viene.
        assertEquals(LocalDateTime.of(2026, 10, 31, 10, 0), at("el sábado a las 10"))
        assertEquals(LocalDateTime.of(2026, 10, 24, 18, 0), at("el sábado a las 18:00"))
    }

    @Test
    fun sinFecha() {
        assertNull(at("nunca"))
        assertNull(at(""))
        assertNull(SpanishWhen.parse(null, now))
    }
}
