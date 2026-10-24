package com.monso.launcher.data.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherReportTest {
    private fun now(code: Int, rain: Int?, dayCode: Int? = null, tomorrow: WeatherDay? = null) =
        WeatherNow(temp = 15, max = 17, min = 10, code = code, isDay = true, place = "Madrid", fetchedAt = 0L, rain = rain, dayCode = dayCode, tomorrow = tomorrow)

    @Test
    fun paraguas() {
        assertEquals("Conviene llevar paraguas.", rainAdvice(80, 3))
        assertEquals("Puede llover: mejor llevar paraguas por si acaso.", rainAdvice(30, 2))
        assertEquals("No hace falta paraguas.", rainAdvice(5, 1))
        // Sin probabilidad: si llueve ahora, paraguas; si no, no se dice nada.
        assertEquals("Conviene llevar paraguas.", rainAdvice(null, 63))
        assertNull(rainAdvice(null, 3))
        // Llueve ahora aunque la previsión diga poco: mejor no decir que no hace falta.
        assertNull(rainAdvice(10, 61))
    }

    @Test
    fun informe() {
        val text = weatherReport(now(code = 61, rain = 80, dayCode = 61, tomorrow = WeatherDay(max = 18, min = 9, code = 2, rain = 20)))
        assertEquals(
            "Ahora 15°, lluvia. Hoy, máxima de 17° y mínima de 10°, con un 80 % de probabilidad de lluvia. Conviene llevar paraguas. " +
                "Mañana, nubes y claros, de 9° a 18° y un 20 % de probabilidad de lluvia. (Madrid)",
            text,
        )
    }

    @Test
    fun informeSinPrevision() {
        val text = weatherReport(now(code = 3, rain = null))
        assertEquals("Ahora 15°, nublado. Hoy, máxima de 17° y mínima de 10°. (Madrid)", text)
    }

    @Test
    fun usaElTiempoDelDia() {
        // Ahora está nublado, pero el día es de chubascos y no se sabe la probabilidad.
        assertTrue(weatherReport(now(code = 3, rain = null, dayCode = 80)).contains("Conviene llevar paraguas."))
    }
}
