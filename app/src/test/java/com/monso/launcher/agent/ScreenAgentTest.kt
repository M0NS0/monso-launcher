package com.monso.launcher.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenAgentTest {
    @Test
    fun permisoConLoJusto() {
        // Ubicación en Android 14: se elige «Solo esta vez».
        val ubicacion = listOf("¿Permitir que Maps acceda a la ubicación?", "Precisa", "Aproximada", "Mientras la app está en uso", "Solo esta vez", "No permitir")
        assertEquals(4, ScreenAgent.allowChoice(ubicacion))
        // Sin «Solo esta vez», «Mientras…».
        assertEquals(1, ScreenAgent.allowChoice(listOf("¿Permitir que Cámara haga fotos?", "Mientras la app está en uso", "No permitir")))
        // Notificaciones: «Permitir», nunca «No permitir».
        assertEquals(2, ScreenAgent.allowChoice(listOf("¿Permitir que WhatsApp te envíe notificaciones?", "No permitir", "Permitir")))
        assertEquals(2, ScreenAgent.allowChoice(listOf("Allow Maps to access location?", "While using the app", "Only this time", "Don't allow")))
        assertEquals(1, ScreenAgent.allowChoice(listOf("Allow Maps to access location?", "While using the app", "Don't allow")))
        assertNull(ScreenAgent.allowChoice(listOf("No permitir", "Configuración")))
    }

    @Test
    fun loQueNombraLaTarea() {
        assertEquals(listOf("Laura", "WhatsApp"), ScreenAgent.properNouns("Escribe a Laura por WhatsApp: llego en diez minutos"))
        assertEquals(listOf("Running"), ScreenAgent.properNouns("Pon la lista «Running» en"))
        val lista = listOf("WhatsApp", "Familia", "Laura", "¿Te viene bien a las 21:00?", "Marcos")
        assertEquals("Lo que nombra la tarea está aquí: [3] «Laura».", ScreenAgent.hintFor(listOf("Laura"), lista, listOf("Abro WhatsApp")))
        // Ya tocado: no se repite.
        assertNull(ScreenAgent.hintFor(listOf("Laura"), lista, listOf("Abro WhatsApp", "Toco «Laura»")))
        // Escrito en el buscador sí cuenta como pendiente.
        assertEquals(
            "Lo que nombra la tarea está aquí: [2] «Repsol».",
            ScreenAgent.hintFor(listOf("Repsol"), listOf("Cepsa", "Repsol", "Galp"), listOf("Escribo «gasolinera Repsol»")),
        )
        // «Laurel» no es «Laura».
        assertNull(ScreenAgent.hintFor(listOf("Laura"), listOf("Laurel", "Laurita"), emptyList()))
    }
}
