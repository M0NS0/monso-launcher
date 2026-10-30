package com.monso.launcher.assistant

import com.monso.launcher.search.LocalSearch

/**
 * A quién se refiere el usuario cuando hay varios contactos parecidos («llama a Laura» con cuatro Lauras), y
 * cómo entender su respuesta a «¿a cuál?» («la segunda», «Laura Martín», «la del trabajo», «ninguno»).
 */
object ContactChoice {

    /** Lo que sale de buscar a quien ha dicho el usuario entre los nombres de sus contactos. */
    sealed interface Decision {
        /** Está claro cuál es. */
        data class One(val index: Int) : Decision
        /** Varios igual de parecidos: hay que preguntar (por orden de preferencia). */
        data class Several(val indices: List<Int>) : Decision
        data object None : Decision
    }

    /** Como mucho, cuántos se ofrecen para elegir (más, y mejor que diga el apellido). */
    const val MAX_OPTIONS = 5

    private fun norm(s: String): String =
        LocalSearch.normalize(s).replace(Regex("[^a-z0-9ñ ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun words(s: String): List<String> = norm(s).split(' ').filter { it.isNotEmpty() }

    /**
     * Lo parecido que es el nombre de un contacto a lo dicho: 3 si es igual, 2 si están todas las palabras dichas
     * («Laura» en «Laura García»), 1 si todas empiezan igual que alguna («Lau» en «Laura García»), 0 si no.
     */
    fun tier(said: String, name: String): Int {
        val s = norm(said)
        val n = norm(name)
        if (s.isEmpty() || n.isEmpty()) return 0
        if (s == n || s.replace(" ", "") == n.replace(" ", "")) return 3
        val nameWords = n.split(' ')
        val saidWords = s.split(' ')
        if (saidWords.all { it in nameWords }) return 2
        if (saidWords.all { w -> nameWords.any { it.startsWith(w) } }) return 1
        return 0
    }

    /**
     * Cuál de [names] es (los favoritos, [starred], primero cuando empatan). Si hay uno más parecido que los demás,
     * ese; si hay varios igual de parecidos, se pregunta.
     */
    fun decide(said: String, names: List<String>, starred: List<Boolean> = emptyList()): Decision {
        if (names.isEmpty()) return Decision.None
        val tiers = names.map { tier(said, it) }
        val best = tiers.maxOrNull() ?: 0
        // Si el buscador del sistema los ha dado por buenos pero no se parecen en nada (apodos, correos…), todos cuentan igual.
        val top = names.indices.filter { tiers[it] == best }
            .sortedWith(compareByDescending<Int> { starred.getOrNull(it) == true }.thenBy { norm(names[it]) })
        return if (top.size == 1) Decision.One(top[0]) else Decision.Several(top)
    }

    /** Nombres para elegir, distintos entre sí: si dos contactos se llaman igual, se añade el final del número. */
    fun labels(names: List<String>, numbers: List<String>): List<String> {
        val counts = names.groupingBy { norm(it) }.eachCount()
        return names.mapIndexed { i, name ->
            if ((counts[norm(name)] ?: 0) > 1) {
                val digits = numbers.getOrNull(i).orEmpty().filter { it.isDigit() }
                if (digits.length >= 4) "$name · …${digits.takeLast(4)}" else name
            } else {
                name
            }
        }
    }

    /** «¿A cuál?», con las opciones dichas en voz alta («Laura García, Laura Martín y Laura Pérez»). */
    fun question(action: String, said: String, labels: List<String>, total: Int): String {
        val spoken = labels.map { it.replace(" · …", ", acabado en ") }
        val list = if (spoken.size <= 1) spoken.joinToString() else spoken.dropLast(1).joinToString(", ") + " y " + spoken.last()
        val ask = if (action == "llamar") "¿A cuál llamo?" else "¿A cuál se lo envío?"
        return if (total > labels.size) {
            "Hay $total contactos que se parecen a «$said». Estos son los primeros: $list. $ask (O dime también el apellido.)"
        } else {
            "Tengo ${labels.size} contactos que se parecen a «$said»: $list. $ask"
        }
    }

    /** Lo que ha contestado el usuario a «¿a cuál?». */
    sealed interface Reply {
        data class Chosen(val index: Int) : Reply
        data object Cancel : Reply
        /** La respuesta aún vale para varios ([indices]): se vuelve a preguntar, solo entre esos. */
        data class Narrowed(val indices: List<Int>) : Reply
    }

    /** «La segunda», «el 2», «la última»… → posición (-1: la última). Los números sueltos («una», «dos») solo si van solos. */
    private fun ordinal(word: String, alone: Boolean): Int? = when (word) {
        "primer", "primero", "primera", "1" -> 0
        "segundo", "segunda", "2" -> 1
        "tercer", "tercero", "tercera", "3" -> 2
        "cuarto", "cuarta", "4" -> 3
        "quinto", "quinta", "5" -> 4
        "ultimo", "ultima" -> -1
        "uno", "una", "un" -> if (alone) 0 else null
        "dos" -> if (alone) 1 else null
        "tres" -> if (alone) 2 else null
        "cuatro" -> if (alone) 3 else null
        "cinco" -> if (alone) 4 else null
        else -> null
    }

    private val CANCEL = Regex(
        "^(?:(?:a )?ningun[oa]?(?: de (?:ell[oa]s|es[oa]s|los dos|las dos|los|las))?|cancela(?:lo)?|dejalo|da igual|da lo mismo|nada|" +
            "nada mas|no|mejor no|olvidalo|para|no llames|no lo envies|no lo mandes|ya no|no gracias|no nada|gracias|ya esta)$",
    )
    /** «Ninguna, déjalo», «no, a ninguna de esas», «olvídalo, no llames»: no quiere ninguno, aunque diga más cosas. */
    private val CANCEL_WORD = Regex("\\b(?:ningun[oa]?|a nadie|dejalo|olvidalo|cancela(?:lo)?|no llames|no lo envies|no lo mandes)\\b")
    private val ANY = Regex("^(?:cualquiera|la que sea|el que sea|cualquiera de (?:ell[oa]s|es[oa]s))$")
    private val LEAD = Regex(
        "^(?:(?:pues|vale|venga|si|no|mejor|eh|oye|monso|perdona|perdon|da igual|da lo mismo)\\s+)*" +
            "(?:(?:llama(?:le|la|lo)?|marca(?:le)?|mandaselo|mandale|mandalo|enviaselo|envialo|escribele|dile|pasaselo|a ver|es|era|quiero)\\s+)?" +
            "(?:(?:a|al|con|para)\\s+)?(?:(?:el|la)\\s+)?(?:numero\\s+|opcion\\s+|contacto\\s+)?",
    )
    private val POLITE_END = Regex("\\s+(?:por favor|porfa|gracias)$")

    /** Palabras que pueden ir con la posición sin cambiarla («la segunda opción», «el primero de la lista»). */
    private val ORDINAL_TAIL = setOf("opcion", "contacto", "numero", "lista", "esa", "ese", "ellas", "ellos", "esas", "esos")

    /**
     * Lo que ha contestado [answer] a «¿a cuál?» entre [labels]: una opción, ninguna, varias aún (se vuelve a preguntar)
     * o null si no es una respuesta a la pregunta (entonces se atiende como una petición normal).
     */
    fun reply(answer: String, labels: List<String>): Reply? {
        if (labels.isEmpty()) return null
        // «45 21» → «4521» (el reconocedor a veces separa las cifras).
        val a = norm(answer).replace(POLITE_END, "").replace(Regex("(?<=\\d) (?=\\d)"), "").trim()
        if (a.isEmpty()) return null
        if (CANCEL.matches(a)) return Reply.Cancel
        // Tocar una opción en la pantalla manda su nombre tal cual.
        labels.indexOfFirst { norm(it).replace(Regex("(?<=\\d) (?=\\d)"), "") == a }.takeIf { it >= 0 }?.let { return Reply.Chosen(it) }
        val rest = a.replace(LEAD, "").trim()
        if (rest.isEmpty()) return null
        if (CANCEL.matches(rest) || CANCEL_WORD.containsMatchIn(rest)) return Reply.Cancel
        // «Cualquiera»: la primera de la lista (la favorita, si hay).
        if (ANY.matches(rest)) return Reply.Chosen(0)
        val said = rest.split(' ')
        val known = labels.flatMap { words(it) }.toSet()
        ordinal(said.first(), alone = said.size == 1)?.let { position ->
            // «La segunda», o «la segunda, Laura Martín»; pero no «primero pon la alarma».
            if (said.drop(1).all { it in FILLER || it in ORDINAL_TAIL || it in known }) {
                val index = if (position < 0) labels.size - 1 else position
                return if (index in labels.indices) Reply.Chosen(index) else null
            }
        }
        // Por el nombre, el apellido o una palabra que solo tenga uno («la del trabajo», «acabado en 4521»).
        val names = said.filter { it.length >= 2 && it !in FILLER }
        if (names.isEmpty()) return null
        var best = 0
        var bestMatched = 0
        val scores = labels.map { label ->
            val labelWords = words(label)
            var score = 0
            var matched = 0
            for (w in names) {
                val exact = labelWords.any { it == w || (w.all(Char::isDigit) && w.length >= 2 && it.endsWith(w)) }
                val prefix = !exact && w.length >= 4 && labelWords.any { it.startsWith(w) }
                if (exact || prefix) matched++
                score += if (exact) 2 else if (prefix) 1 else 0
            }
            if (score > best) {
                best = score
                bestMatched = matched
            }
            score
        }
        // Si lo dicho casi no tiene que ver con los nombres («pon música de Laura Pausini»), es otra petición.
        if (best == 0 || bestMatched * 2 < names.size) return null
        val winners = scores.indices.filter { scores[it] == best }
        return if (winners.size == 1) Reply.Chosen(winners[0]) else Reply.Narrowed(winners)
    }

    /** Se vuelve a preguntar cuando la respuesta valía para varios ([same]: para todos, p. ej. si repite «Laura»). */
    fun again(action: String, labels: List<String>, same: Boolean): String {
        if (same) return "No sé cuál de ellos es: dime el apellido, o «el primero», «el segundo»…"
        val spoken = labels.map { it.replace(" · …", ", acabado en ") }
        val list = spoken.dropLast(1).joinToString(", ") + " y " + spoken.last()
        val ask = if (action == "llamar") "¿A cuál llamo?" else "¿A cuál se lo envío?"
        return "Son ${labels.size}: $list. $ask"
    }

    private val FILLER = setOf(
        "el", "la", "los", "las", "de", "del", "que", "es", "esa", "ese", "acabado", "acaba", "acabada", "termina", "terminado",
        "terminada", "en", "y", "con", "se", "llama", "llamado", "llamada", "numero", "mi", "su",
    )

    /** Otras formas de decir a alguien de la familia, por si el contacto se llama distinto («mi madre» → «Mamá»). */
    fun alternatives(said: String): List<String> {
        val s = norm(said).removePrefix("mi ").removePrefix("mis ").trim()
        val family = listOf(
            setOf("mama", "madre", "mami", "ama"),
            setOf("papa", "padre", "papi", "aita"),
            setOf("abuela", "yaya", "abu", "abuelita"),
            setOf("abuelo", "yayo", "abuelito"),
            setOf("hermana", "tata"),
            setOf("hermano", "tete"),
        )
        val group = family.firstOrNull { s in it } ?: return if (s != norm(said)) listOf(s) else emptyList()
        return (listOf(s) + group.filter { it != s }).distinct()
    }
}
