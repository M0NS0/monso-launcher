package com.monso.launcher.agent

import com.monso.launcher.search.LocalSearch

/**
 * Manejar la app que hay delante con la voz, al momento y sin modelo (como Voice Access): «toca Ajustes»,
 * «pulsa enviar», «escribe hola qué tal», «envía», «baja», «sube», «atrás».
 *
 * [parse] recibe la frase normalizada (minúsculas, sin acentos, signos ni muletillas) y la original (para
 * escribir el texto tal cual se dijo).
 */
object ScreenCommands {

    sealed interface Command {
        data class Tap(val target: String) : Command
        data class Type(val text: String, val send: Boolean) : Command
        data object Send : Command
        data class Scroll(val direction: String) : Command
        data object Back : Command
    }

    private val TAP = Regex("^(?:toca|tocame|pulsa|pulsame|presiona|dale a|dale al|selecciona|elige|entra en|abre el chat de|abre la conversacion con)(?: en)? (?:el |la |los |las |al |a )?(?:boton |opcion |enlace )?(.+)$")
    private val TYPE = Regex("^(?:escribe|escribeme|teclea|pon el texto|pon escrito)(?: el texto)? (.+?)( y (?:luego |despues )?(?:envialo|mandalo|enviar|mandar|dale a enviar))?$")
    /** «Escribe a Laura que…», «escribe un correo a…»: es un mensaje que hay que componer, no escribir esto tal cual. */
    private val COMPOSE = Regex(
        "^a (?:mi |mis |tu |la |el |los |las )?\\S+(?: (?:que|diciendo)\\b|$)|^(?:un|una|otro|otra) (?:mensaje|correo|email|e mail|mail|whatsapp|sms|nota|recordatorio|tuit|tweet|post|carta)\\b|\\bdiciendo\\b",
    )
    private val SEND = Regex("^(?:envia|envialo|enviar|manda|mandalo|mandar|dale a enviar|pulsa enviar|toca enviar)$")
    private val DOWN = Regex("^(?:baja|bajale|desliza(?: hacia)? abajo|mas abajo|sigue bajando|scroll abajo|ve abajo|deslizar abajo)$")
    private val UP = Regex("^(?:sube|subele|desliza(?: hacia)? arriba|mas arriba|sigue subiendo|scroll arriba|ve arriba|deslizar arriba)$")
    private val LEFT = Regex("^(?:desliza(?: hacia)? (?:la )?izquierda|pasa a la izquierda)$")
    private val RIGHT = Regex("^(?:desliza(?: hacia)? (?:la )?derecha|pasa a la derecha)$")
    private val BACK = Regex("^(?:atras|vuelve|vuelve atras|ve atras|vete atras|regresa)$")

    fun parse(q: String, raw: String): Command? {
        if (SEND.matches(q)) return Command.Send
        if (DOWN.matches(q)) return Command.Scroll("abajo")
        if (UP.matches(q)) return Command.Scroll("arriba")
        if (LEFT.matches(q)) return Command.Scroll("izquierda")
        if (RIGHT.matches(q)) return Command.Scroll("derecha")
        if (BACK.matches(q)) return Command.Back
        TYPE.find(q)?.let { m ->
            // «Escribe a Laura que…» es un mensaje, no escribir en la pantalla; «… y luego…», varias cosas.
            if (COMPOSE.containsMatchIn(m.groupValues[1]) || Regex("\\b(?:luego|despues)\\b").containsMatchIn(m.groupValues[1])) return null
            val send = m.groupValues[2].isNotEmpty()
            val said = m.groupValues[1]
            val text = originalTail(raw, said, dropLastWords = if (send) m.groupValues[2].trim().split(' ').size else 0) ?: said
            return Command.Type(text.replaceFirstChar { it.uppercaseChar() }, send)
        }
        TAP.find(q)?.let { m -> return Command.Tap(m.groupValues[1].trim()) }
        return null
    }

    /** El texto tal como se dijo (mayúsculas, acentos, signos) para un trozo de la frase normalizada. */
    private fun originalTail(raw: String, said: String, dropLastWords: Int): String? {
        val words = said.split(' ').filter { it.isNotEmpty() }
        val tokens = raw.trim().split(Regex("\\s+")).dropLast(dropLastWords)
        if (words.isEmpty() || tokens.size < words.size) return null
        val candidate = tokens.takeLast(words.size)
        val normal = candidate.joinToString(" ") {
            LocalSearch.normalize(it).replace(Regex("[^a-z0-9ñ%:.-]"), "").replace(Regex("[:.](?!\\d)|(?<!\\d)[:.]"), "")
        }
        return if (normal == words.joinToString(" ")) candidate.joinToString(" ").trim(',', ';', ':') else null
    }

    private fun norm(s: String): String =
        LocalSearch.normalize(s).replace(Regex("[^a-z0-9ñ ]"), " ").replace(Regex("\\s+"), " ").trim()

    /**
     * El elemento de la pantalla (por su posición en [labels]) que mejor encaja con lo dicho, o null si
     * ninguno se parece lo bastante. Primero lo que coincide entero (100), luego lo que empieza igual (90),
     * luego lo que contiene esas palabras (80 o menos). [minScore] 90: solo si está tal cual.
     */
    fun best(target: String, labels: List<String>, minScore: Int = 50): Int? {
        val t = norm(target)
        if (t.isEmpty()) return null
        val tWords = t.split(' ').toSet()
        var bestIndex = -1
        var bestScore = 0
        labels.forEachIndexed { i, label ->
            val n = norm(label)
            if (n.isEmpty()) return@forEachIndexed
            val score = when {
                n == t || n.replace(" ", "") == t.replace(" ", "") -> 100
                n.startsWith("$t ") -> 90
                Regex("\\b" + Regex.escape(t) + "\\b").containsMatchIn(n) -> 80
                t.length >= 4 && n.length >= 4 && Regex("\\b" + Regex.escape(n) + "\\b").containsMatchIn(t) -> 65
                else -> {
                    val nWords = n.split(' ').toSet()
                    val shared = tWords.count { it.length >= 3 && it in nWords }
                    if (shared * 2 >= tWords.size && shared > 0) 50 + 10 * shared / tWords.size else 0
                }
            }
            // A igualdad, gana el más corto (el botón antes que un texto largo que lo menciona).
            if (score > bestScore || (score == bestScore && score > 0 && n.length < norm(labels[bestIndex]).length)) {
                bestScore = score
                bestIndex = i
            }
        }
        return bestIndex.takeIf { bestScore >= minScore.coerceAtLeast(1) }
    }
}
