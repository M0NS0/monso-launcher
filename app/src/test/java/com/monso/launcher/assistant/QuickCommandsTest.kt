package com.monso.launcher.assistant

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickCommandsTest {
    private val apps = setOf("spotify", "whatsapp", "ajustes")
    private fun m(q: String) = LocalIntents.match(q) { it.trim() in apps }

    /** La orden que sale, como «nombre clave=valor…» (ordenado), o null si no es una orden clara. */
    private fun cmd(q: String): String? {
        val match = m(q) ?: return null
        if (!match.strong && !match.fastPath) return null
        val call = match.call ?: return null
        return (listOf(call.name) + call.args.entries.sortedBy { it.key }.map { (k, v) -> "$k=" + (v as JsonPrimitive).content }).joinToString(" ")
    }

    @Test
    fun interruptores() {
        assertEquals("interruptor encender=false funcion=wifi", cmd("Apaga el wifi"))
        assertEquals("interruptor encender=true funcion=bluetooth", cmd("activa el bluetooth"))
        assertEquals("interruptor encender=true funcion=modo_avion", cmd("pon el modo avión"))
        assertEquals("interruptor encender=false funcion=datos", cmd("quita los datos móviles"))
        assertEquals("interruptor encender=true funcion=ubicacion", cmd("Oye, enciende el GPS"))
        assertEquals("interruptor encender=true funcion=modo_oscuro", cmd("pon el modo oscuro, por favor"))
        assertEquals("no_molestar activar=true", cmd("activa no molestar"))
        assertEquals("no_molestar activar=false", cmd("quita el modo no molestar"))
    }

    @Test
    fun sonidoBrilloYVolumen() {
        assertEquals("modo_sonido modo=silencio", cmd("pon el móvil en silencio"))
        assertEquals("modo_sonido modo=vibracion", cmd("ponlo en vibración".replace("ponlo", "pon")))
        assertEquals("modo_sonido modo=normal", cmd("quita el silencio"))
        assertEquals("brillo accion=subir", cmd("sube el brillo"))
        assertEquals("brillo accion=nivel nivel=50", cmd("pon el brillo al 50 %"))
        assertEquals("brillo accion=automatico", cmd("brillo automático"))
        assertEquals("volumen accion=nivel nivel=100", cmd("pon el volumen al máximo"))
        assertEquals("volumen accion=nivel nivel=30", cmd("volumen al 30"))
    }

    @Test
    fun sistemaYEstado() {
        assertEquals("accion_sistema accion=captura", cmd("haz una captura de pantalla"))
        assertEquals("accion_sistema accion=bloquear", cmd("bloquea el móvil"))
        assertEquals("estado_movil solo=bateria", cmd("¿Cuánta batería me queda?"))
        assertEquals("el_tiempo", cmd("¿Va a llover mañana?"))
        assertEquals("consultar_agenda cuando=manana", cmd("¿Qué tengo mañana?"))
        assertEquals("consultar_agenda cuando=hoy", cmd("qué tengo"))
        assertEquals("leer_avisos", cmd("léeme los avisos"))
    }

    @Test
    fun personasRutasYBusquedas() {
        assertEquals("llamar contacto=mama", cmd("Llama a mamá"))
        assertEquals("enviar_mensaje app=whatsapp contacto=laura texto=Llego en diez minutos", cmd("Escríbele a Laura por WhatsApp que llego en diez minutos"))
        assertEquals("enviar_mensaje app=auto contacto=marcos texto=Sí, que perfecto", cmd("dile a Marcos que sí, que perfecto"))
        assertEquals("navegar destino=la Plaza Mayor", cmd("llévame a la Plaza Mayor"))
        assertEquals("buscar_en_internet consulta=restaurantes italianos cerca", cmd("busca restaurantes italianos cerca"))
        // En una app, no es una búsqueda en internet.
        assertNull(cmd("busca Running en Spotify"))
    }

    @Test
    fun concentracionObjetivosYEspacios() {
        assertEquals("concentracion minutos=30", cmd("modo concentración 30 minutos"))
        assertEquals("concentracion minutos=60", cmd("activa el modo concentración"))
        assertEquals("concentracion minutos=0", cmd("termina la concentración"))
        assertEquals("objetivos accion=anadir texto=Comprar pan", cmd("añade a mis objetivos comprar pan"))
        assertEquals("objetivos accion=anadir texto=Llamar al banco", cmd("apunta llamar al banco en mis objetivos"))
        assertEquals("cambiar_espacio nombre=trabajo", cmd("cambia al espacio trabajo"))
        assertEquals("musica accion=buscar consulta=Rosalía", cmd("pon algo de Rosalía"))
        assertEquals("abrir_ajuste ajuste=wifi", cmd("abre los ajustes de wifi"))
    }

    @Test
    fun loQueNoEsUnaOrdenClara() {
        // Varias cosas a la vez, o algo que hay que entender: para el modelo.
        assertNull(cmd("apaga el wifi y pon música"))
        assertNull(cmd("dile a Laura que llego tarde y luego llama a Marcos"))
        assertNull(cmd("¿por qué se me gasta tanto la batería?"))
        assertNull(cmd("pon el wifi de casa"))
        assertTrue(m("hazle un Bizum a Laura")?.call == null)
    }
}
