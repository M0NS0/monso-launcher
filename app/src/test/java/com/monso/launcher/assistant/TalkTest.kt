package com.monso.launcher.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TalkTest {
    @Test
    fun despedidas() {
        for (t in listOf("Gracias", "gracias.", "Muchas gracias", "Vale, gracias", "nada más", "Nada, gracias", "ya está", "Adiós", "hasta luego", "No, gracias", "eso es todo")) {
            assertTrue(t, Talk.isGoodbye(t))
        }
    }

    @Test
    fun noSonDespedidas() {
        for (t in listOf("dale las gracias a Laura", "pon una alarma", "gracias por poner la alarma, ahora pon música", "nada de música", "ya")) {
            assertFalse(t, Talk.isGoodbye(t))
        }
    }

    @Test
    fun respuestaAlDespedirse() {
        assertTrue(Talk.farewellFor("Muchas gracias") in listOf("¡A ti!", "De nada.", "Aquí estoy para lo que necesites."))
        assertEquals("¡Hasta luego!", Talk.farewellFor("Adiós"))
        assertNull(Talk.farewellFor("para"))
        assertNull(Talk.farewellFor("déjalo"))
        assertEquals("Vale.", Talk.farewellFor("eso es todo"))
    }
}
