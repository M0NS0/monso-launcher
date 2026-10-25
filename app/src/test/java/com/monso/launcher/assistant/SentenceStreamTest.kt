package com.monso.launcher.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceStreamTest {
    /** Lo que se diría si el modelo escribiera [text] letra a letra. */
    private fun said(text: String): Pair<List<String>, String> {
        val out = ArrayList<String>()
        val stream = SentenceStream { out += it }
        for (i in 1..text.length) stream.update(text.substring(0, i))
        return out to stream.spoken
    }

    @Test
    fun fraseAFrase() {
        val (out, spoken) = said("Hoy hace sol y 24 grados. Mañana lloverá por la tarde.")
        assertEquals(listOf("Hoy hace sol y 24 grados."), out)
        // La última frase la dice quien tiene la respuesta entera.
        assertEquals("Hoy hace sol y 24 grados.", spoken)
        assertEquals(listOf("¿Quieres que la ponga?"), said("¿Quieres que la ponga? Dime").first)
        assertEquals(listOf("¡Hecho!", "Vale..."), said("¡Hecho! Vale... ahora").first)
    }

    @Test
    fun noCortaDondeNoAcaba() {
        assertEquals(listOf("La temperatura es de 3.5 grados."), said("La temperatura es de 3.5 grados. Vale").first)
        assertEquals(emptyList<String>(), said("Te lo recuerdo a las 8 p. m. y luego").first)
        assertEquals(emptyList<String>(), said("Por ej. abre Spotify").first)
        assertEquals(listOf("Nota: compra pan."), said("Nota: compra pan. Y").first)
        assertEquals(listOf("Tienes tres avisos nuevos:"), said("Tienes tres avisos nuevos: Laura").first)
    }

    @Test
    fun llamadasEscritasNoSeDicen() {
        assertEquals(emptyList<String>(), said("abrir_app{nombre:<|\"|>Spotify. Ya<|\"|>}").first)
        assertEquals(emptyList<String>(), said("<|tool_call>call:linterna{encender:true}<tool_call|> Hecho. ").first)
    }

    @Test
    fun reintentos() {
        val out = ArrayList<String>()
        val stream = SentenceStream { out += it }
        stream.update("Hola. Qué")
        // Vuelve a empezar desde el principio (un reintento): espera a pasar lo ya dicho.
        stream.update("Ho")
        stream.update("Hola. Qué tal. ")
        assertEquals(listOf("Hola.", "Qué tal."), out)
        // Si escribe otra cosa, ya no se dice nada más por partes.
        stream.update("Adiós. Hasta luego. ")
        assertEquals(listOf("Hola.", "Qué tal."), out)
    }
}
