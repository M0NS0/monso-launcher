package com.monso.launcher.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeActionsTest {
    private fun action(json: String): BridgeAction = BridgeActions.parse(BridgeActions.parseBody(json))

    private fun bad(json: String): String = assertThrows(ActionError::class.java) { action(json) }.message.orEmpty()

    @Test
    fun cadaTipo() {
        assertEquals(BridgeAction.Tocar(12), action("""{"tipo":"tocar","id":12}"""))
        assertEquals(BridgeAction.TocarEn(300, 812), action("""{"tipo":"tocar_en","x":300,"y":811.6}"""))
        assertEquals(BridgeAction.Escribir("hola", null, false), action("""{"tipo":"escribir","texto":"hola"}"""))
        assertEquals(BridgeAction.Escribir("hola", 4, true), action("""{"tipo":"escribir","texto":"hola","id":4,"enviar":true}"""))
        assertEquals(BridgeAction.Desplazar("abajo"), action("""{"tipo":"desplazar"}"""))
        assertEquals(BridgeAction.Desplazar("arriba"), action("""{"tipo":"desplazar","direccion":"Arriba"}"""))
        assertEquals(BridgeAction.Deslizar(10, 20, 30, 40, 380), action("""{"tipo":"deslizar","x1":10,"y1":20,"x2":30,"y2":40}"""))
        assertEquals(BridgeAction.Deslizar(10, 20, 30, 40, 5_000), action("""{"tipo":"deslizar","x1":10,"y1":20,"x2":30,"y2":40,"duracion_ms":9000}"""))
        assertEquals(BridgeAction.Volver, action("""{"tipo":"volver"}"""))
        assertEquals(BridgeAction.Inicio, action("""{"tipo":"inicio"}"""))
        assertEquals(BridgeAction.Recientes, action("""{"tipo":"recientes"}"""))
        assertEquals(BridgeAction.Notificaciones, action("""{"tipo":"notificaciones"}"""))
        assertEquals(BridgeAction.Bloquear, action("""{"tipo":"bloquear"}"""))
        assertEquals(BridgeAction.AbrirApp("WhatsApp"), action("""{"tipo":"abrir_app","app":"  WhatsApp "}"""))
        assertEquals(BridgeAction.Esperar(0), action("""{"tipo":"esperar","segundos":0}"""))
        assertEquals(BridgeAction.Esperar(1_500), action("""{"tipo":"esperar","segundos":1.5}"""))
        assertEquals(BridgeAction.Esperar(2_000), action("""{"tipo":"esperar"}"""))
        // Campos de más no molestan (p. ej. «imagen»).
        assertEquals(BridgeAction.Volver, action("""{"tipo":"volver","imagen":true}"""))
        // Todos los tipos de la lista se entienden.
        assertEquals(BridgeActions.TYPES.size, BridgeActions.TYPES.toSet().size)
    }

    @Test
    fun accionesMalas() {
        assertTrue(bad("").contains("Falta el cuerpo"))
        assertTrue(bad("{tipo:").contains("JSON"))
        assertTrue(bad("""["volver"]""").contains("objeto"))
        assertTrue(bad("""{"id":3}""").contains("tipo"))
        assertTrue(bad("""{"tipo":"pagar"}""").contains("desconocido"))
        assertTrue(bad("""{"tipo":3}""").contains("texto"))
        assertTrue(bad("""{"tipo":"tocar"}""").contains("«id»"))
        assertTrue(bad("""{"tipo":"tocar","id":0}""").contains("«id»"))
        assertTrue(bad("""{"tipo":"tocar","id":"3"}""").contains("número"))
        assertTrue(bad("""{"tipo":"tocar","id":true}""").contains("número"))
        assertTrue(bad("""{"tipo":"tocar_en","x":10}""").contains("«y»"))
        assertTrue(bad("""{"tipo":"tocar_en","x":-1,"y":10}""").contains("«x»"))
        assertTrue(bad("""{"tipo":"tocar_en","x":10,"y":20000}""").contains("«y»"))
        assertTrue(bad("""{"tipo":"escribir"}""").contains("«texto»"))
        assertTrue(bad("""{"tipo":"escribir","texto":5}""").contains("texto"))
        assertTrue(bad("""{"tipo":"escribir","texto":"a","enviar":"si"}""").contains("true o false"))
        assertTrue(bad("""{"tipo":"escribir","texto":"${"a".repeat(BridgeActions.MAX_TEXT + 1)}"}""").contains("caracteres"))
        assertTrue(bad("""{"tipo":"desplazar","direccion":"diagonal"}""").contains("direccion"))
        assertTrue(bad("""{"tipo":"deslizar","x1":1,"y1":2,"x2":3}""").contains("«y2»"))
        assertTrue(bad("""{"tipo":"abrir_app","app":"  "}""").contains("«app»"))
        assertTrue(bad("""{"tipo":"esperar","segundos":9}""").contains("segundos"))
        assertTrue(bad("""{"tipo":"esperar","segundos":-1}""").contains("segundos"))
        assertTrue(bad("""{"tipo":"tocar","id":[1]}""").contains("lista"))
    }

    @Test
    fun macros() {
        val m = BridgeActions.parseMacro(
            BridgeActions.parseBody("""{"acciones":[{"tipo":"abrir_app","app":"Ajustes"},{"tipo":"esperar","segundos":1},{"tipo":"desplazar"}],"imagen":true}"""),
        )
        assertEquals(listOf("abrir_app", "esperar", "desplazar"), m.acciones.map { it.tipo })
        assertTrue(m.imagen)
        assertFalse(BridgeActions.parseMacro(BridgeActions.parseBody("""{"acciones":[{"tipo":"volver"}]}""")).imagen)

        fun badMacro(json: String) = assertThrows(ActionError::class.java) { BridgeActions.parseMacro(BridgeActions.parseBody(json)) }.message.orEmpty()
        assertTrue(badMacro("""{"acciones":[]}""").contains("vacía"))
        assertTrue(badMacro("""{"pasos":[]}""").contains("acciones"))
        assertTrue(badMacro("""[{"tipo":"volver"}]""").contains("acciones"))
        val many = (1..BridgeActions.MAX_MACRO + 1).joinToString(",") { """{"tipo":"volver"}""" }
        assertTrue(badMacro("""{"acciones":[$many]}""").contains("${BridgeActions.MAX_MACRO}"))
        // Se dice qué acción está mal, y no se hace ninguna.
        assertEquals(
            "Acción 2: Falta «id».",
            badMacro("""{"acciones":[{"tipo":"volver"},{"tipo":"tocar"}]}"""),
        )
    }

    @Test
    fun imagenEnElCuerpo() {
        assertTrue(BridgeActions.wantsImage(BridgeActions.parseBody("""{"tipo":"volver","imagen":true}""")))
        assertFalse(BridgeActions.wantsImage(BridgeActions.parseBody("""{"tipo":"volver"}""")))
    }
}
