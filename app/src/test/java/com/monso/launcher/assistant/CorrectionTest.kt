package com.monso.launcher.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CorrectionTest {
    @Test
    fun correcciones() {
        for (t in listOf("mejor a las 8", "Mejor a las 8 y media", "No, a las 8", "cámbiala a las 9", "que sea a las 7", "en vez de a las 7, a las 8", "retrásala media hora", "adelántala a las 6")) {
            assertTrue(t, ToolBox.isCorrection(t))
        }
    }

    @Test
    fun noSonCorrecciones() {
        for (t in listOf("pon una alarma a las 8", "y otra a las 9", "despiértame a las 7", "nota: comprar pan", null)) {
            assertFalse(t.toString(), ToolBox.isCorrection(t))
        }
    }

    @Test
    fun buscarEnInternet() {
        for (t in listOf("busca un restaurante italiano", "¿cómo quedó el partido del Madrid?", "noticias de hoy", "¿cuánto cuesta un iPhone?", "míralo en internet")) {
            assertTrue(t, ToolBox.wantsWebSearch(t))
        }
        for (t in listOf("¿cuál es la capital de Francia?", "¿cuántos centímetros tiene un metro?", "cuéntame un chiste", null)) {
            assertFalse(t.toString(), ToolBox.wantsWebSearch(t))
        }
    }
}
