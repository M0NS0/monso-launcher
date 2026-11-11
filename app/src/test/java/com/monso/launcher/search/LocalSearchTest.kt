package com.monso.launcher.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSearchTest {
    private fun score(label: String, query: String) = LocalSearch.score(LocalSearch.normalize(label), LocalSearch.normalize(query))

    @Test
    fun loDeSiempreSigueIgual() {
        assertEquals(120, score("WhatsApp", "whatsapp"))
        assertEquals(100, score("WhatsApp", "wha"))
        assertEquals(80, score("Google Maps", "maps"))
        assertEquals(70, score("Google Maps", "gm"))
        assertEquals(50, score("Instagram", "gram"))
        assertEquals(20, score("WhatsApp", "wtsp"))
        assertEquals(120, score("Cámara", "camara"))
        assertEquals(100, score("Cámara", "cam"))
    }

    @Test
    fun erratas() {
        // Una letra de menos, de más, cambiada o dos al revés.
        assertTrue(score("Spotify", "spotfy") > 0)
        assertTrue(score("WhatsApp", "whatsaap") > 0)
        assertTrue(score("Instagram", "instagarm") > 0)
        assertTrue(score("Telegram", "telegarm") > 0)
        assertTrue(score("YouTube", "yotube") > 0)
        assertTrue(score("Google Maps", "mpas") > 0)
        assertTrue(score("Calendario", "calnedario") > 0)
    }

    @Test
    fun lasErratasPuntuanPocoParaNoAbrirAppsPorError() {
        // Monso abre una app al hablarle solo con 50 o más.
        assertTrue(score("Spotify", "spotfy") < 50)
        assertTrue(score("Instagram", "instagarm") < 50)
    }

    @Test
    fun noSeInventaParecidos() {
        assertEquals(0, score("Gmail", "maps"))
        assertEquals(0, score("Spotify", "netflix"))
        assertEquals(0, score("Teléfono", "radio"))
        // Búsquedas cortas: sin erratas (con tres letras casi todo se parecería).
        assertEquals(0, score("Uber", "ubr2"))
        assertEquals(0, score("Fotos", "fta"))
    }

    @Test
    fun distancia() {
        assertEquals(0, LocalSearch.distance("monso", "monso"))
        assertEquals(1, LocalSearch.distance("spotify", "spotfy"))
        assertEquals(1, LocalSearch.distance("gram", "garm"))
        assertEquals(2, LocalSearch.distance("calendario", "calnedaro"))
        assertTrue(LocalSearch.distance("whatsapp", "netflix", limit = 2) > 2)
    }
}
