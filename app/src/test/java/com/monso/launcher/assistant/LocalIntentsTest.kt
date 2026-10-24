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
    fun alarmaSinIa() {
        val m = match("pon una alarma a las 6 y cuarto de la tarde")!!
        assertEquals("poner_alarma", m.call!!.name)
    }
}
