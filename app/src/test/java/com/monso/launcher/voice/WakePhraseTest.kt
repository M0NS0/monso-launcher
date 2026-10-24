package com.monso.launcher.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Cómo escribe el reconocedor «Oye Monso» y frases parecidas que NO deben activarlo
 * (sacadas del banco de voz de tools/voz).
 */
class WakePhraseTest {
    private fun heard(text: String) = WakePhrase.find(text.split(' '), List(text.split(' ').size) { 1.0 })

    @Test
    fun suenaIgual() {
        assertEquals("monson", WakePhrase.sound("monzón"))
        assertEquals("oye", WakePhrase.sound("olle"))
        assertEquals("oy", WakePhrase.sound("hoy"))
        assertEquals("moso", WakePhrase.sound("mozo"))
        assertEquals("monço", WakePhrase.sound("Moncho"))
    }

    @Test
    fun reconoceLaFrase() {
        listOf("oye manso", "oye monzón", "oye mons o", "oye mons", "oye monza", "oye mansos", "eh oye manso", "oye monto", "olle monja").forEach {
            assertNotNull(it, heard(it))
        }
    }

    @Test
    fun separaLaOrden() {
        assertEquals("pon una alarma a las siete", heard("oye mons o pon una alarma a las siete")?.command)
        assertEquals("llama a mamá", heard("oye monzón llama a mamá")?.command)
        assertEquals(true, heard("oye monzón llama a mamá")?.strong)
        // «manso» es una palabra corriente: abre Monso, pero la orden no se hace sola.
        assertEquals(false, heard("oye manso pon la música")?.strong)
    }

    @Test
    fun noSeConfunde() {
        listOf(
            "oye mamá",
            "oye montse",
            "oye mira esto",
            "oye más alto",
            "oye más o menos",
            "oye moisés",
            "oye moncho",
            "oye mozo",
            "oye mono",
            "manso como un cordero",
            "hoy no puedo",
            "el mono come plátanos",
        ).forEach { assertNull(it, heard(it)) }
    }

    @Test
    fun aprendeComoLoDices() {
        val learned = listOfNotNull(WakePhrase.template("hoy hemos so"))
        fun u(text: String) = WakePhrase.Utterance(text.split(' '), List(text.split(' ').size) { 1.0 })
        assertNotNull(WakePhrase.find(u("hoy hemos so"), learned))
        assertNotNull(WakePhrase.find(u("hoy hemos zo"), learned))
        assertNull(WakePhrase.find(u("hoy hemos ido al cine"), learned))
        assertNull(WakePhrase.find(u("hoy hemos so"), emptyList()))
        assertNull(WakePhrase.template("oye"))
    }
}
