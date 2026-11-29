package com.monso.launcher.brain

import com.monso.launcher.assistant.ToolBox
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Las herramientas de assets/cerebro (las mismas que usa el banco de pruebas) están bien escritas. */
class BrainAssetsTest {
    private fun asset(name: String): String {
        val candidates = listOf(File("src/main/assets/cerebro/$name"), File("app/src/main/assets/cerebro/$name"))
        return candidates.first { it.exists() }.readText()
    }

    private fun checkSchema(file: String) {
        val tools = BrainAssets.parseTools(asset(file))
        assertTrue("$file vacío", tools.isNotEmpty())
        assertEquals("nombres repetidos en $file", tools.size, tools.map { it.name }.toSet().size)
        for (t in tools) {
            assertTrue("${t.name}: sin descripción", t.description.isNotBlank())
            assertEquals("${t.name}: parámetros", JsonPrimitive("object"), t.parameters["type"])
            val props = t.parameters["properties"] as? JsonObject ?: JsonObject(emptyMap())
            val required = (t.parameters["required"] as? JsonArray)?.map { (it as JsonPrimitive).content }.orEmpty()
            assertTrue("${t.name}: obligatorio que no existe", props.keys.containsAll(required))
            for ((name, p) in props) {
                val o = p as JsonObject
                assertTrue("${t.name}.$name: sin tipo", o["type"] is JsonPrimitive)
                assertTrue("${t.name}.$name: sin descripción", (o["description"] as? JsonPrimitive)?.content?.isNotBlank() == true)
            }
        }
    }

    @Test
    fun herramientasDelAsistente() {
        checkSchema("herramientas.json")
        val names = BrainAssets.parseTools(asset("herramientas.json")).map { it.name }.toSet()
        assertEquals("herramientas.json y ToolBox.KNOWN no coinciden", ToolBox.KNOWN, names)
        assertTrue(names.containsAll(ToolBox.NEEDS_ACCESSIBILITY))
    }

    @Test
    fun herramientasDePantalla() {
        checkSchema("pantalla_herramientas.json")
        val names = BrainAssets.parseTools(asset("pantalla_herramientas.json")).map { it.name }.toSet()
        assertEquals(setOf("tocar", "escribir", "desplazar", "volver", "abrir_app", "esperar", "terminar"), names)
    }

    @Test
    fun instrucciones() {
        for (f in listOf("sistema.txt", "pantalla.txt")) assertTrue(asset(f).length > 200)
    }
}
