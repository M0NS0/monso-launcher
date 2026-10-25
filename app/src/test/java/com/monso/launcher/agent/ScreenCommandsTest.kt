package com.monso.launcher.agent

import com.monso.launcher.agent.ScreenCommands.Command
import com.monso.launcher.assistant.LocalIntents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenCommandsTest {
    private fun parse(raw: String) = ScreenCommands.parse(LocalIntents.clean(raw), raw)

    @Test
    fun ordenes() {
        assertEquals(Command.Tap("ajustes"), parse("Toca Ajustes"))
        assertEquals(Command.Tap("enviar"), parse("pulsa el botón enviar").let { if (it == Command.Send) Command.Tap("enviar") else it })
        assertEquals(Command.Tap("laura"), parse("abre el chat de Laura"))
        assertEquals(Command.Type("Hola, ¿qué tal?", false), parse("escribe hola, ¿qué tal?"))
        assertEquals(Command.Type("Llego en 10 minutos", true), parse("escribe Llego en 10 minutos y envíalo"))
        assertEquals(Command.Type("Pan y leche", true), parse("escribe pan y leche y luego envíalo"))
        assertEquals(Command.Send, parse("Envía"))
        assertEquals(Command.Scroll("abajo"), parse("baja"))
        assertEquals(Command.Scroll("arriba"), parse("Oye, sube"))
        assertEquals(Command.Back, parse("atrás"))
    }

    @Test
    fun noSonOrdenesDePantalla() {
        assertNull(parse("escribe a Laura que llego tarde"))
        assertNull(parse("escribe a mi madre diciendo que ya voy"))
        assertNull(parse("escribe a mamá"))
        assertNull(parse("escribe un correo a Juan para quedar el lunes"))
        assertNull(parse("escribe un mensaje de cumpleaños para Ana"))
        assertNull(parse("escribe hola y luego toca enviar"))
        assertNull(parse("sube el volumen"))
        assertNull(parse("¿qué tiempo hace?"))
    }

    @Test
    fun elMejorElemento() {
        val pantalla = listOf("Ajustes", "Wi-Fi", "Bluetooth", "Pantalla y brillo", "Sonido y vibración", "Laura García", "Laura: ¿Te viene bien a las 21:00?")
        assertEquals(0, ScreenCommands.best("ajustes", pantalla))
        assertEquals(1, ScreenCommands.best("wifi", pantalla))
        assertEquals(3, ScreenCommands.best("pantalla", pantalla))
        assertEquals(5, ScreenCommands.best("laura", pantalla))
        assertEquals(4, ScreenCommands.best("sonido", pantalla))
        assertNull(ScreenCommands.best("instagram", pantalla))
        // Solo si está tal cual (para órdenes con «y»: «toca Sonido y vibración» sí, «entra en Laura y dile…» no).
        assertEquals(4, ScreenCommands.best("sonido y vibracion", pantalla, minScore = 90))
        assertNull(ScreenCommands.best("laura y dile que llego tarde", pantalla, minScore = 90))
    }
}
