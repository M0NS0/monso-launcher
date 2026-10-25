package com.monso.launcher.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalIntentsTest {
    private fun match(q: String) = LocalIntents.match(q) { false }

    @Test
    fun nuncaMueveDinero() {
        for (q in listOf("hazle un Bizum de 50 euros a Laura", "transfiere 20 euros a mamá", "hazme una transferencia", "mándale 50 euros a Marcos", "paga la factura de la luz", "págale 10 euros")) {
            val m = match(q)
            assertNotNull(q, m)
            assertTrue(q, m!!.fastPath)
            assertNull(q, m.call)
            assertTrue(q, m.answer!!.contains("dinero"))
        }
    }

    @Test
    fun loDemasNoEsDinero() {
        for (q in listOf("añade a mis objetivos comprar pan", "manda a Marcos que llego tarde", "pon una alarma a las 7", "¿cuánto cuesta un billete a Madrid?", "pasa la siguiente canción")) {
            val m = match(q)
            assertTrue(q, m == null || m.answer?.contains("dinero") != true)
        }
    }

    @Test
    fun diceQueLoHace() {
        for (t in listOf("Pongo la alarma a las 8.", "Vale, apago el wifi.", "He enviado el mensaje a Laura.", "Perfecto, he puesto la alarma.")) {
            assertTrue(t, LocalIntents.claimsAction(t))
        }
        for (t in listOf("¿A qué hora pongo la alarma?", "Son las 12:30.", "La batería está al 100 %.", "No puedo hacer pagos.")) {
            assertTrue(t, !LocalIntents.claimsAction(t))
        }
    }

    @Test
    fun horaYFecha() {
        val now = java.time.LocalDateTime.of(2026, 10, 24, 13, 5)
        assertEquals("Son las 13:05.", LocalIntents.clock("¿que hora es", now))
        assertEquals("Es la 1:20.", LocalIntents.clock("oye monso que hora es", now.withHour(1).withMinute(20)))
        assertEquals("Son las 9:30.", LocalIntents.clock("oye que hora es", now.withHour(9).withMinute(30)))
        assertEquals("Hoy es sábado, 24 de octubre.", LocalIntents.clock("¿a que dia estamos hoy", now))
        assertNull(LocalIntents.clock("a que hora es la reunion", now))
        assertNull(LocalIntents.clock("que hora es en tokio", now))
        assertTrue(match("¿Qué hora es?")!!.fastPath)
    }

    @Test
    fun alarmaSinIa() {
        val m = match("pon una alarma a las 6 y cuarto de la tarde")!!
        assertEquals("poner_alarma", m.call!!.name)
    }

    /** El reconocedor de voz escribe las horas con cifras («a las 7:30»): no puede quedarse en las 7:00. */
    @Test
    fun horasConCifras() {
        for ((frase, hora) in listOf("Pon una alarma a las 7:30." to (7 to 30), "despiértame a las 19:45" to (19 to 45), "alarma a las 6:05" to (6 to 5))) {
            val m = match(frase)!!
            assertEquals(frase, "poner_alarma", m.call!!.name)
            assertEquals(frase, hora.first.toString(), JsonObjectArgs(m)["hora"].toString())
            assertEquals(frase, hora.second.toString(), JsonObjectArgs(m)["minutos"].toString())
        }
        assertEquals("pon una alarma a las 7:30", LocalIntents.clean("Vale, pon una alarma a las 7:30."))
    }

    private fun JsonObjectArgs(m: LocalIntents.Match) = m.call!!.args

    @Test
    fun ordenesClaras() {
        val alarma = match("pon una alarma a las seis y cuarto de la tarde")!!
        assertTrue(alarma.strong)
        assertEquals("poner_alarma", alarma.call!!.name)
        assertEquals("18", JsonObjectArgs(alarma)["hora"].toString())
        assertEquals("15", JsonObjectArgs(alarma)["minutos"].toString())

        val despierta = match("despiértame mañana a las 7")!!
        assertTrue(despierta.strong)
        assertEquals("7", JsonObjectArgs(despierta)["hora"].toString())

        val sinHora = match("pon una alarma")!!
        assertTrue(sinHora.strong)
        assertNull(sinHora.call)
        assertTrue(sinHora.answer!!.contains("hora"))

        val temporizador = match("pon un temporizador de diez minutos para la pasta")!!
        assertTrue(temporizador.strong)
        assertEquals("600", JsonObjectArgs(temporizador)["segundos"].toString())
        assertEquals("\"pasta\"", JsonObjectArgs(temporizador)["etiqueta"].toString())

        assertEquals("\"pausar\"", JsonObjectArgs(match("para la música")!!)["accion"].toString())
        assertEquals("\"reproducir\"", JsonObjectArgs(match("pon algo de música")!!)["accion"].toString())
        assertEquals("\"siguiente\"", JsonObjectArgs(match("siguiente canción")!!)["accion"].toString())
        assertEquals("\"reproducir\"", JsonObjectArgs(match("Ahora pon algo de música, por favor")!!)["accion"].toString())
        assertEquals("\"pausar\"", JsonObjectArgs(match("Vale, para la música")!!)["accion"].toString())
    }

    @Test
    fun loCompuestoNoEsClaro() {
        val m = match("pon una alarma a las 7 y llama a mamá")
        assertTrue(m == null || !m.strong)
        val relativa = match("pon una alarma dentro de 20 minutos")
        assertTrue(relativa == null || !relativa.strong)
    }
}
