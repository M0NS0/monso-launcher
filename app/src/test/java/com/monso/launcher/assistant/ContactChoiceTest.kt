package com.monso.launcher.assistant

import com.monso.launcher.assistant.ContactChoice.Decision
import com.monso.launcher.assistant.ContactChoice.Reply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactChoiceTest {
    private val lauras = listOf("Laura García", "Laura Martín", "Laura Pérez", "Laura (Trabajo)")

    @Test
    fun cuandoEstaClaro() {
        // Uno solo, o uno igual a lo dicho: sin preguntar.
        assertEquals(Decision.One(0), ContactChoice.decide("Laura", listOf("Laura García")))
        assertEquals(Decision.One(1), ContactChoice.decide("Laura Martín", lauras))
        assertEquals(Decision.One(0), ContactChoice.decide("mamá", listOf("Mamá", "Mamá trabajo")))
        // «Ana» encaja más con «Ana López» que con «Anabel».
        assertEquals(Decision.One(1), ContactChoice.decide("Ana", listOf("Anabel Ruiz", "Ana López")))
    }

    @Test
    fun cuandoHayQuePreguntar() {
        val d = ContactChoice.decide("Laura", lauras, starred = listOf(false, false, true, false))
        assertTrue(d is Decision.Several)
        // El favorito, primero.
        assertEquals(2, (d as Decision.Several).indices.first())
        assertEquals(4, d.indices.size)
        val labels = ContactChoice.labels(listOf("Laura", "Laura", "Pedro"), listOf("600 111 222", "+34 655 334 521", "611"))
        assertEquals(listOf("Laura · …1222", "Laura · …4521", "Pedro"), labels)
        val q = ContactChoice.question("enviar_mensaje", "Laura", listOf("Laura García", "Laura Martín", "Laura Pérez"), 3)
        assertEquals("Tengo 3 contactos que se parecen a «Laura»: Laura García, Laura Martín y Laura Pérez. ¿A cuál se lo envío?", q)
        assertTrue(ContactChoice.question("llamar", "Laura", listOf("Laura · …1222"), 1).contains("acabado en 1222"))
    }

    private fun pick(answer: String, labels: List<String> = lauras): Int? = when (val r = ContactChoice.reply(answer, labels)) {
        is Reply.Chosen -> r.index
        Reply.Cancel -> -1
        is Reply.Narrowed -> -2
        null -> null
    }

    @Test
    fun laRespuesta() {
        assertEquals(1, pick("la segunda"))
        assertEquals(0, pick("A la primera"))
        assertEquals(2, pick("el número 3"))
        assertEquals(2, pick("La tercera, por favor"))
        assertEquals(3, pick("la última"))
        assertEquals(1, pick("la segunda opción"))
        assertEquals(1, pick("la segunda, Laura Martín"))
        assertEquals(0, pick("una"))
        assertEquals(1, pick("Laura Martín"))
        assertEquals(1, pick("a Martín"))
        assertEquals(3, pick("la del trabajo"))
        assertEquals(1, pick("llama a Laura Martín"))
        assertEquals(1, pick("llámala a la de Martín"))
        assertEquals(0, pick("Laura García"))
        assertEquals(1, pick("no, a la segunda"))
        assertEquals(1, pick("sí, es la segunda"))
        assertEquals(0, pick("no, la de García"))
        assertEquals(1, pick("acabado en 4521", listOf("Laura · …1222", "Laura · …4521")))
        assertEquals(1, pick("la que acaba en 45 21", listOf("Laura · …1222", "Laura · …4521")))
        assertEquals(1, pick("Laura · …4521", listOf("Laura · …1222", "Laura · …4521")))
        // El apellido exacto gana a uno que solo empieza igual.
        assertEquals(1, pick("Martín", listOf("Laura García", "Laura Martín", "Laura Martínez")))
        assertEquals(-1, pick("ninguno"))
        assertEquals(-1, pick("Déjalo"))
        assertEquals(-1, pick("No, ninguna de ellas"))
        assertEquals(-1, pick("mejor no"))
        assertEquals(-1, pick("Ninguna, déjalo"))
        assertEquals(-1, pick("ninguna de las tres"))
        assertEquals(-1, pick("olvídalo, no llames a nadie"))
        assertEquals(0, pick("da igual, la primera"))
        assertEquals(0, pick("cualquiera"))
    }

    @Test
    fun cuandoAunValenVarios() {
        // Repite «Laura»: se vuelve a preguntar (entre todas).
        assertEquals(Reply.Narrowed(listOf(0, 1, 2, 3)), ContactChoice.reply("Laura", lauras))
        assertEquals(Reply.Narrowed(listOf(0, 1, 2, 3)), ContactChoice.reply("llama a Laura", lauras))
        // Dos con el mismo nombre: se pregunta solo entre esas.
        val dos = listOf("Laura García", "Laura Martín · …1222", "Laura Martín · …4521")
        assertEquals(Reply.Narrowed(listOf(1, 2)), ContactChoice.reply("Laura Martín", dos))
        assertEquals(
            "Son 2: Laura Martín, acabado en 1222 y Laura Martín, acabado en 4521. ¿A cuál llamo?",
            ContactChoice.again("llamar", listOf("Laura Martín · …1222", "Laura Martín · …4521"), same = false),
        )
        assertTrue(ContactChoice.again("llamar", lauras, same = true).contains("apellido"))
    }

    @Test
    fun loQueNoEsUnaRespuesta() {
        // Otra petición: se olvida la pregunta y se atiende.
        assertNull(pick("pon música de Laura Pausini", listOf("Laura García", "Lauro Pérez")))
        assertNull(pick("¿qué tiempo hace?"))
        assertNull(pick("la sexta"))
        assertNull(pick("primero pon una alarma a las 7"))
        assertNull(pick("llama a Pedro"))
        assertNull(pick("escribe a Laura que llego tarde"))
        assertNull(pick("dos cervezas"))
    }

    @Test
    fun laFamilia() {
        assertEquals(listOf("madre", "mama", "mami", "ama"), ContactChoice.alternatives("mi madre"))
        assertEquals(listOf("papa", "padre", "papi", "aita"), ContactChoice.alternatives("papá"))
        assertEquals(listOf("jefe"), ContactChoice.alternatives("mi jefe"))
        assertEquals(emptyList<String>(), ContactChoice.alternatives("Laura"))
    }
}
