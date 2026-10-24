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
}
