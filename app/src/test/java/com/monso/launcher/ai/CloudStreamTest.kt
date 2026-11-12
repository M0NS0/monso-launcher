package com.monso.launcher.ai

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedReader
import java.io.StringReader

class CloudStreamTest {

    // ------------------------------------------------------------ eventos

    @Test
    fun sseJoinsDataLinesAndSkipsComments() {
        val got = ArrayList<Pair<String, String>>()
        val text = "event: a\ndata: {\"x\":1}\n\n: ping\n\nevent: b\ndata: uno\ndata: dos\n\ndata: sin cierre"
        SseReader { e, d -> got += e to d }.readAll(BufferedReader(StringReader(text)))
        assertEquals(listOf("a" to "{\"x\":1}", "b" to "uno\ndos", "" to "sin cierre"), got)
    }

    // ------------------------------------------------------------ Claude

    private fun claude(vararg events: String): Pair<AnthropicStream, List<String>> {
        val stream = AnthropicStream()
        val seen = ArrayList<String>()
        events.forEach { if (stream.feed(it)) seen += stream.text }
        return stream to seen
    }

    @Test
    fun claudeTextGrowsAsItArrives() {
        val (stream, seen) = claude(
            """{"type":"message_start","message":{"id":"m","content":[]}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Mañana "}}""",
            """{"type":"ping"}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"llueve."}}""",
            """{"type":"content_block_stop","index":0}""",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":5}}""",
            """{"type":"message_stop"}""",
        )
        assertEquals(listOf("Mañana ", "Mañana llueve."), seen)
        val reply = stream.reply()
        assertEquals("Mañana llueve.", reply.text)
        assertEquals("end_turn", reply.stopReason)
        assertTrue(reply.calls.isEmpty())
    }

    @Test
    fun claudeToolCallAndThinkingKeepTheirOrder() {
        val (stream, _) = claude(
            """{"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":"","signature":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Quiere una alarma."}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"firma=="}}""",
            """{"type":"content_block_stop","index":0}""",
            """{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"toolu_1","name":"poner_alarma","input":{}}}""",
            """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"hora\": \"7"}}""",
            """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":":30\"}"}}""",
            """{"type":"content_block_stop","index":1}""",
            """{"type":"message_delta","delta":{"stop_reason":"tool_use"}}""",
        )
        val reply = stream.reply()
        assertEquals(2, reply.parts.size)
        val thinking = reply.parts[0] as Part.Thinking
        assertEquals("thinking", thinking.raw.str("type"))
        assertEquals("Quiere una alarma.", thinking.raw.str("thinking"))
        assertEquals("firma==", thinking.raw.str("signature"))
        val call = reply.calls.single()
        assertEquals("toolu_1", call.id)
        assertEquals("poner_alarma", call.name)
        assertEquals("7:30", call.args.argString("hora"))
        assertEquals("tool_use", reply.stopReason)
    }

    @Test
    fun claudeToolWithoutArgumentsAndRedactedThinking() {
        val (stream, _) = claude(
            """{"type":"content_block_start","index":0,"content_block":{"type":"redacted_thinking","data":"cifrado"}}""",
            """{"type":"content_block_stop","index":0}""",
            """{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"toolu_2","name":"estado_movil","input":{}}}""",
            """{"type":"content_block_stop","index":1}""",
        )
        val reply = stream.reply()
        assertEquals("cifrado", (reply.parts[0] as Part.Thinking).raw.str("data"))
        assertEquals(JsonObject(emptyMap()), reply.calls.single().args)
    }

    @Test
    fun claudeOverloadedMidStreamIsUnreachable() {
        try {
            claude("""{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}""")
            fail("Debería lanzar")
        } catch (e: AiException) {
            assertTrue(e.unreachable)
            assertTrue(e.message!!.contains("Overloaded"))
        }
    }

    @Test
    fun claudeRefusalSaysSomething() {
        val (stream, _) = claude("""{"type":"message_delta","delta":{"stop_reason":"refusal"}}""")
        assertEquals("Eso no puedo hacerlo.", stream.reply().text)
    }

    @Test
    fun claudeWholeResponseKeepsThinking() {
        val root = AiJson.parseToJsonElement(
            """{"content":[{"type":"thinking","thinking":"","signature":"s"},{"type":"text","text":"Hecho."}],"stop_reason":"end_turn"}""",
        ).jsonObject
        val reply = AnthropicApi.parse(root)
        assertTrue(reply.parts[0] is Part.Thinking)
        assertEquals("Hecho.", reply.text)
    }

    // ------------------------------------------------------------ la petición a Claude

    private val tools = listOf(tool("poner_alarma", "Pone una alarma") { string("hora", "La hora") })

    @Test
    fun fastClaudeDoesNotThinkAndCachesInstructionsAndConversation() {
        val messages = listOf(
            Message(Role.User, listOf(Part.Text("pon una alarma"))),
            Message(Role.Assistant, listOf(Part.Call("toolu_1", "poner_alarma", buildJsonObject { put("hora", "7") }))),
            Message(Role.User, listOf(Part.Result("toolu_1", "poner_alarma", "Alarma puesta a las 7:00."))),
        )
        val body = AnthropicApi.body("Eres Monso.", messages, tools, "claude-haiku-5-5", 1024, stream = true)
        assertEquals("disabled", body["thinking"]!!.jsonObject.str("type"))
        assertEquals("low", body["output_config"]!!.jsonObject.str("effort"))
        assertEquals(1024, body["max_tokens"]!!.jsonPrimitive.int)
        assertEquals(JsonPrimitive(true), body["stream"])
        val system = body["system"]!!.jsonArray.single().jsonObject
        assertEquals("ephemeral", system["cache_control"]!!.jsonObject.str("type"))
        val sent = body["messages"]!!.jsonArray
        assertEquals(3, sent.size)
        // La marca de caché solo en el último trozo de la conversación.
        val last = sent.last().jsonObject["content"]!!.jsonArray.last().jsonObject
        assertEquals("tool_result", last.str("type"))
        assertEquals("ephemeral", last["cache_control"]!!.jsonObject.str("type"))
        val first = sent.first().jsonObject["content"]!!.jsonArray.single().jsonObject
        assertNull(first["cache_control"])
        assertEquals("poner_alarma", body["tools"]!!.jsonArray.single().jsonObject.str("name"))
    }

    @Test
    fun sonnetThinksALittleAndGetsRoomForIt() {
        val body = AnthropicApi.body("Eres Monso.", listOf(Message(Role.User, listOf(Part.Text("hola")))), tools, "claude-sonnet-5-5", 1024, stream = false)
        assertNull(body["thinking"])
        assertEquals("low", body["output_config"]!!.jsonObject.str("effort"))
        assertTrue(body["max_tokens"]!!.jsonPrimitive.int >= 2048)
        assertNull(body["stream"])
    }

    @Test
    fun thinkingSettingsPerModel() {
        assertEquals("disabled", AnthropicApi.thinkingFor("claude-haiku-5-5").config?.str("type"))
        assertEquals("disabled", AnthropicApi.thinkingFor("claude-sonnet-5").config?.str("type"))
        assertTrue(AnthropicApi.thinkingFor("claude-opus-5-5").adaptive)
        assertNull(AnthropicApi.thinkingFor("claude-opus-5-5").config)
        // Los modelos de antes, sin nada nuevo (no conocen «effort» ni «thinking» apagado de esta forma).
        val old = AnthropicApi.thinkingFor("claude-haiku-4-5")
        assertNull(old.config)
        assertNull(old.effort)
    }

    @Test
    fun thinkingGoesBackAsItCameAndWithoutCacheMark() {
        val thought = buildJsonObject {
            put("type", "thinking")
            put("thinking", "")
            put("signature", "abc")
        }
        val messages = listOf(
            Message(Role.User, listOf(Part.Text("hola"))),
            Message(Role.Assistant, listOf(Part.Thinking(thought), Part.Text("¡Hola!"), Part.Text("  "))),
        )
        val body = AnthropicApi.body("Eres Monso.", messages, emptyList(), "claude-opus-5-5", 512, stream = true)
        val content = body["messages"]!!.jsonArray.last().jsonObject["content"]!!.jsonArray
        // El texto vacío no se manda; lo pensado, tal cual y sin marca; la marca va en el texto.
        assertEquals(2, content.size)
        assertEquals(thought, content[0].jsonObject)
        assertEquals("ephemeral", content[1].jsonObject["cache_control"]!!.jsonObject.str("type"))
        assertNull(body["tools"])
    }

    @Test
    fun warmOnlyWritesTheCache() {
        val body = AnthropicApi.body("Eres Monso.", listOf(Message(Role.User, listOf(Part.Text("Hola")))), tools, "claude-haiku-5-5", 0, stream = true, warm = true)
        assertEquals(0, body["max_tokens"]!!.jsonPrimitive.int)
        assertNull(body["stream"])
        val content = body["messages"]!!.jsonArray.single().jsonObject["content"]!!.jsonArray.single().jsonObject
        assertNull(content["cache_control"])
        assertEquals("ephemeral", body["system"]!!.jsonArray.single().jsonObject["cache_control"]!!.jsonObject.str("type"))
        // Con los mismos ajustes de pensar que las peticiones de verdad (si no, la caché no les serviría).
        assertEquals("disabled", body["thinking"]!!.jsonObject.str("type"))
    }

    // ------------------------------------------------------------ Gemini

    private fun gemini(vararg chunks: String): Pair<GeminiStream, List<String>> {
        val stream = GeminiStream()
        val seen = ArrayList<String>()
        chunks.forEach { if (stream.feed(AiJson.parseToJsonElement(it).jsonObject)) seen += stream.text }
        return stream to seen
    }

    @Test
    fun geminiJoinsTextAndSkipsThoughts() {
        val (stream, seen) = gemini(
            """{"candidates":[{"content":{"role":"model","parts":[{"text":"pensando…","thought":true}]}}]}""",
            """{"candidates":[{"content":{"role":"model","parts":[{"text":"Hoy no "}]}}]}""",
            """{"candidates":[{"content":{"role":"model","parts":[{"text":"llueve.","thoughtSignature":"sig"}]},"finishReason":"STOP"}]}""",
        )
        assertEquals(listOf("Hoy no ", "Hoy no llueve."), seen)
        val reply = stream.reply()
        assertEquals("Hoy no llueve.", reply.text)
        val text = reply.parts.single() as Part.Text
        assertEquals("sig", text.raw!!.str("thoughtSignature"))
        assertEquals("STOP", reply.stopReason)
    }

    @Test
    fun geminiKeepsCallsWithTheirSignature() {
        val (stream, seen) = gemini(
            """{"candidates":[{"content":{"role":"model","parts":[{"functionCall":{"name":"poner_alarma","args":{"hora":"7"}},"thoughtSignature":"s1"}]}}]}""",
        )
        assertTrue(seen.isEmpty())
        val call = stream.reply().calls.single()
        assertEquals("poner_alarma", call.name)
        assertEquals("call_0", call.id)
        assertEquals("s1", call.raw!!.str("thoughtSignature"))
    }

    @Test
    fun geminiBlockedPromptFails() {
        val (stream, _) = gemini("""{"promptFeedback":{"blockReason":"SAFETY"}}""")
        try {
            stream.reply()
            fail("Debería lanzar")
        } catch (e: AiException) {
            assertTrue(e.message!!.contains("SAFETY"))
            assertFalse(e.unreachable)
        }
    }

    @Test
    fun geminiThinksLittle() {
        assertEquals("low", GeminiApi.thinkingFor("gemini-3.6-flash")?.str("thinkingLevel"))
        assertEquals(0, GeminiApi.thinkingFor("models/gemini-2.5-flash-lite")?.get("thinkingBudget")?.jsonPrimitive?.int)
        assertNull(GeminiApi.thinkingFor("gemini-2.5-pro"))
        val body = GeminiApi.body("Eres Monso.", listOf(Message(Role.User, listOf(Part.Text("hola")))), tools, "gemini-3.6-flash", 300)
        val config = body["generationConfig"]!!.jsonObject
        assertEquals(300, config["maxOutputTokens"]!!.jsonPrimitive.int)
        assertEquals("low", config["thinkingConfig"]!!.jsonObject.str("thinkingLevel"))
        // Lo pensado por Claude no se le manda a Gemini.
        val withThinking = GeminiApi.body(
            "Eres Monso.",
            listOf(Message(Role.Assistant, listOf(Part.Thinking(buildJsonObject { put("type", "thinking") }), Part.Text("Hola")))),
            emptyList(),
            "gemini-3.6-flash",
            300,
        )
        val parts = withThinking["contents"]!!.jsonArray.single().jsonObject["parts"]!!.jsonArray
        assertEquals(1, parts.size)
    }
}
