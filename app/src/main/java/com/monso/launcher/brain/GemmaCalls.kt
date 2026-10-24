package com.monso.launcher.brain

/**
 * A veces el modelo pequeño escribe la llamada a una herramienta como texto, sin las marcas que la
 * convierten en llamada: «escribir{elemento:10,texto:<|"|>Hola<|"|>}». Aquí se rescata, si es de
 * una herramienta que existe.
 */
object GemmaCalls {
    private const val QUOTE = "<|\"|>"
    private val CALL = Regex("^\\s*(?:<\\|tool_call>)?\\s*(?:call:)?\\s*([a-z_]+)\\s*\\{(.*)\\}\\s*(?:<tool_call\\|>)?\\s*$", RegexOption.DOT_MATCHES_ALL)

    fun parse(text: String, tools: Set<String>): Pair<String, Map<String, Any?>>? {
        val m = CALL.find(text.trim()) ?: return null
        val name = m.groupValues[1]
        if (name !in tools) return null
        val args = parseArgs(m.groupValues[2]) ?: return null
        return name to args
    }

    /** «clave:valor,clave:valor», con los textos entre <|"|> y los números y true/false tal cual. */
    private fun parseArgs(body: String): Map<String, Any?>? {
        val out = LinkedHashMap<String, Any?>()
        var i = 0
        fun skipSpaces() {
            while (i < body.length && (body[i].isWhitespace() || body[i] == ',')) i++
        }
        while (true) {
            skipSpaces()
            if (i >= body.length) return out
            val keyEnd = body.indexOf(':', i)
            if (keyEnd < 0) return null
            val key = body.substring(i, keyEnd).trim().trim('"')
            if (!Regex("[a-z_]+").matches(key)) return null
            i = keyEnd + 1
            while (i < body.length && body[i].isWhitespace()) i++
            when {
                body.startsWith(QUOTE, i) -> {
                    val end = body.indexOf(QUOTE, i + QUOTE.length)
                    if (end < 0) return null
                    out[key] = body.substring(i + QUOTE.length, end)
                    i = end + QUOTE.length
                }
                i < body.length && body[i] == '"' -> {
                    val end = body.indexOf('"', i + 1)
                    if (end < 0) return null
                    out[key] = body.substring(i + 1, end)
                    i = end + 1
                }
                else -> {
                    var end = i
                    while (end < body.length && body[end] != ',') end++
                    val raw = body.substring(i, end).trim()
                    out[key] = when {
                        raw == "true" -> true
                        raw == "false" -> false
                        raw.toLongOrNull() != null -> raw.toLong()
                        raw.toDoubleOrNull() != null -> raw.toDouble()
                        else -> raw
                    }
                    i = end
                }
            }
        }
    }
}
