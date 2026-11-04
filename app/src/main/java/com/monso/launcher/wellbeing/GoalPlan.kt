package com.monso.launcher.wellbeing

import com.monso.launcher.data.config.Goal
import com.monso.launcher.data.config.GoalRoutine
import com.monso.launcher.data.config.GoalsState
import com.monso.launcher.search.LocalSearch
import java.time.LocalDate

/**
 * Los objetivos de cada día: los que quedan pendientes de antes, y los fijos («Estudiar», de lunes a viernes), que se
 * ponen solos los días que toca sin tener que escribirlos.
 */
object GoalPlan {
    val EVERY_DAY = listOf(1, 2, 3, 4, 5, 6, 7)
    val WEEKDAYS = listOf(1, 2, 3, 4, 5)
    val WEEKEND = listOf(6, 7)

    /**
     * Los objetivos de [today]. El mismo día, tal cual. Un día nuevo: se van los cumplidos y los fijos de ayer, se
     * quedan los demás pendientes y se ponen los fijos que tocan hoy.
     */
    fun forDay(state: GoalsState, routines: List<GoalRoutine>, today: LocalDate): GoalsState {
        val day = today.toString()
        if (state.day == day) return state
        val carried = state.items.filter { !it.done && it.routine == null }
        val dow = today.dayOfWeek.value
        val fresh = routines
            .filter { dow in it.days }
            .filter { r -> carried.none { LocalSearch.normalize(it.text) == LocalSearch.normalize(r.text) } }
            .mapIndexed { i, r -> Goal(instanceId(today, i), r.text, routine = r.id) }
        return GoalsState(day, fresh + carried, prompted = state.prompted && state.day == day)
    }

    /** Un objetivo fijo nuevo; si toca hoy, también entra en los de hoy. */
    fun addRoutine(
        state: GoalsState,
        routines: List<GoalRoutine>,
        text: String,
        days: List<Int>,
        today: LocalDate,
        id: Long,
    ): Pair<GoalsState, List<GoalRoutine>> {
        val clean = days.filter { it in 1..7 }.distinct().sorted()
        if (clean.isEmpty() || text.isBlank()) return state to routines
        val routine = GoalRoutine(id, text, clean)
        val base = forDay(state, routines, today)
        val alreadyToday = base.items.any { LocalSearch.normalize(it.text) == LocalSearch.normalize(text) && !it.done }
        val items = if (today.dayOfWeek.value in clean && !alreadyToday) {
            base.items + Goal(id, text, routine = id)
        } else {
            base.items.map { if (LocalSearch.normalize(it.text) == LocalSearch.normalize(text) && it.routine == null) it.copy(routine = id) else it }
        }
        return base.copy(items = items) to (routines + routine)
    }

    /** «cada día», «de lunes a viernes», «los fines de semana», «los lunes y jueves». */
    fun describe(days: List<Int>): String {
        val d = days.filter { it in 1..7 }.distinct().sorted()
        return when (d) {
            EVERY_DAY -> "cada día"
            WEEKDAYS -> "de lunes a viernes"
            WEEKEND -> "los fines de semana"
            else -> {
                val names = d.map { PLURAL[it - 1] }
                "los " + if (names.size <= 1) names.joinToString() else names.dropLast(1).joinToString(", ") + " y " + names.last()
            }
        }
    }

    /** Letra de cada día, para elegirlos: L M X J V S D. */
    val INITIALS = listOf("L", "M", "X", "J", "V", "S", "D")

    private val PLURAL = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábados", "domingos")
    private val DAY_WORDS = listOf("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo")
    private const val DAY = "(?:lunes|martes|miercoles|jueves|viernes|sabados?|domingos?)"

    private val RULES: List<Pair<Regex, List<Int>?>> = listOf(
        Regex("[\\s,]+(?:todos\\s+)?(?:los\\s+)?(?:dias\\s+)?(?:de\\s+)?entre\\s?semana$") to WEEKDAYS,
        Regex("[\\s,]+(?:todos\\s+los\\s+dias\\s+)?(?:de\\s+)?lunes\\s+a\\s+viernes$") to WEEKDAYS,
        Regex("[\\s,]+(?:todos\\s+)?(?:los\\s+|en\\s+)?dias\\s+laborables$") to WEEKDAYS,
        Regex("[\\s,]+(?:todos\\s+)?(?:los\\s+|el\\s+)?fines?\\s+de\\s+semana$") to WEEKEND,
        Regex("[\\s,]+(?:los\\s+)?sabados\\s+y\\s+domingos$") to WEEKEND,
        Regex("[\\s,]+(?:todos\\s+los\\s+dias|cada\\s+dia|a\\s+diario|diariamente)$") to EVERY_DAY,
        Regex("[\\s,]+(?:todos\\s+)?(?:los|cada)\\s+$DAY(?:(?:\\s*,\\s*|\\s+y\\s+)(?:los\\s+)?$DAY)*$") to null,
    )

    /**
     * Si un objetivo dicho o escrito dice cuándo se repite: «estudiar de lunes a viernes» → («Estudiar», L-V),
     * «ir al gimnasio los lunes y jueves» → («Ir al gimnasio», L y J). Si no lo dice, (el texto, null).
     */
    fun parseRepeat(raw: String): Pair<String, List<Int>?> {
        val text = raw.trim().trimEnd('.', '!', ' ')
        // Sin tildes y en minúsculas, pero con las mismas posiciones que el original (para cortar lo mismo).
        val n = LocalSearch.normalize(text)
        if (n.length != text.length) return capitalize(text) to null
        for ((rx, days) in RULES) {
            val m = rx.find(n) ?: continue
            val found = days ?: DAY_WORDS.mapIndexedNotNull { i, w -> if (Regex("\\b${w}s?\\b").containsMatchIn(m.value)) i + 1 else null }
            val rest = text.substring(0, m.range.first).trim().trimEnd(',', '-', ' ')
            if (rest.isBlank() || found.isEmpty()) return capitalize(text) to null
            return capitalize(rest) to found
        }
        return capitalize(text) to null
    }

    private fun capitalize(s: String): String = s.replaceFirstChar { it.uppercaseChar() }

    /** Ids de los objetivos fijos de un día: negativos, para no chocar con los demás (que son la hora en que se crean). */
    private fun instanceId(day: LocalDate, index: Int): Long = -(day.toEpochDay() * 1000 + index + 1)
}
