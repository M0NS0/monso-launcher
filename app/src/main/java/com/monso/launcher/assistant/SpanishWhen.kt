package com.monso.launcher.assistant

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import java.text.Normalizer
import java.util.Locale

/**
 * Fechas y horas dichas en español: «2026-10-27 17:00», «mañana a las 5 de la tarde»,
 * «el viernes a las 10», «pasado mañana a mediodía», «dentro de 20 minutos», «en media hora»…
 * El cerebro del móvil copia la fecha tal como la dice el usuario y aquí se convierte.
 */
object SpanishWhen {

    private val NUMBERS = mapOf(
        "un" to 1, "una" to 1, "uno" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6,
        "siete" to 7, "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13,
        "catorce" to 14, "quince" to 15, "dieciseis" to 16, "diecisiete" to 17, "dieciocho" to 18,
        "diecinueve" to 19, "veinte" to 20, "veinticinco" to 25, "treinta" to 30, "cuarenta" to 40,
        "cuarenta y cinco" to 45, "cincuenta" to 50, "sesenta" to 60, "noventa" to 90,
    )

    private val WEEKDAYS = mapOf(
        "lunes" to DayOfWeek.MONDAY, "martes" to DayOfWeek.TUESDAY, "miercoles" to DayOfWeek.WEDNESDAY,
        "jueves" to DayOfWeek.THURSDAY, "viernes" to DayOfWeek.FRIDAY, "sabado" to DayOfWeek.SATURDAY,
        "domingo" to DayOfWeek.SUNDAY,
    )

    private val MONTHS = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    )

    private val combining = Regex("\\p{Mn}+")

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(combining, "").lowercase(Locale.ROOT).trim()

    /** Cambia los números escritos con letra por cifras («las cinco y media» → «las 5 y media»). */
    private fun digits(q: String): String {
        var out = " $q "
        for ((word, n) in NUMBERS.entries.sortedByDescending { it.key.length }) {
            out = out.replace(Regex("(?<=\\s)$word(?=\\s)"), n.toString())
        }
        return out.trim().replace(Regex("\\s+"), " ")
    }

    fun parse(text: String?, now: LocalDateTime = LocalDateTime.now(), defaultTime: LocalTime = LocalTime.of(9, 0)): LocalDateTime? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:[ T](\\d{1,2}):(\\d{2}))?").find(raw)?.let { m ->
            val (y, mo, d) = m.destructured
            val date = runCatching { LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }.getOrNull() ?: return null
            val h = m.groupValues[4].toIntOrNull()
            val min = m.groupValues[5].toIntOrNull() ?: 0
            return if (h != null && h in 0..23 && min in 0..59) date.atTime(h, min) else date.atTime(defaultTime)
        }
        val q = digits(normalize(raw).replace(PUNCT, " "))

        relative(q)?.let { return now.plusMinutes(it).withSecond(0).withNano(0) }

        val time = timeOf(q)
        val date = dateOf(q, now.toLocalDate())
        if (date == null && time == null) return null
        if (date != null) {
            val t = time?.let { resolveHour(it, q, null) } ?: defaultTime
            val at = date.atTime(t)
            // «El sábado», dicho un sábado a una hora que ya ha pasado: el de la semana que viene.
            return if (at.isBefore(now) && WEEKDAYS.keys.any { Regex("\\b$it\\b").containsMatchIn(q) }) at.plusWeeks(1) else at
        }
        val t = resolveHour(time!!, q, now)
        val today = now.toLocalDate().atTime(t)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    private val PUNCT = Regex("[,.;!?¿¡]")

    /**
     * La hora del día tal como se dice, sin adivinar si es por la mañana o por la tarde salvo que se
     * diga («a las 7» son las 7:00; «a las 6 y cuarto de la tarde», las 18:15). Para alarmas.
     */
    fun timeOfDay(text: String?): Pair<Int, Int>? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val q = digits(normalize(raw).replace(PUNCT, " "))
        val said = timeOf(q) ?: return null
        return said.hour to said.minute
    }

    /** Duración en segundos: «10 minutos», «una hora y media», «media hora», «1 h 20 min», «30 segundos». */
    fun duration(text: String?): Int? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val q = digits(normalize(raw).replace(PUNCT, " "))
        var seconds = 0
        var found = false
        Regex("(\\d+)\\s*(?:horas?|h)\\b").find(q)?.let { seconds += it.groupValues[1].toInt() * 3600; found = true }
        Regex("(\\d+)\\s*(?:minutos?|mins?|m)\\b").find(q)?.let { seconds += it.groupValues[1].toInt() * 60; found = true }
        Regex("(\\d+)\\s*(?:segundos?|segs?|s)\\b").find(q)?.let { seconds += it.groupValues[1].toInt(); found = true }
        if (Regex("\\bmedia hora\\b").containsMatchIn(q)) { seconds += 1800; found = true }
        if (Regex("\\bcuarto de hora\\b").containsMatchIn(q)) { seconds += 900; found = true }
        if (Regex("^hora y media\\b").containsMatchIn(q)) { seconds += 5400; found = true }
        else if (Regex("\\bhoras? y media\\b").containsMatchIn(q)) seconds += 1800
        if (Regex("\\bhoras? y cuarto\\b").containsMatchIn(q)) seconds += 900
        if (Regex("^minuto y medio\\b").containsMatchIn(q)) { seconds += 90; found = true }
        else if (Regex("\\bminutos? y medio\\b").containsMatchIn(q)) seconds += 30
        if (!found) Regex("^(\\d+)$").find(q)?.let { seconds = it.groupValues[1].toInt() * 60; found = true }
        return seconds.takeIf { found && it > 0 }
    }

    /**
     * Qué días mirar en la agenda, como (desde, hasta) sin incluir el último: «hoy», «mañana»,
     * «el viernes», «esta semana», «el fin de semana», «los próximos 3 días». Sin nada, hoy y mañana.
     */
    fun dayRange(text: String?, today: LocalDate = LocalDate.now()): Pair<LocalDate, LocalDate> {
        val q = digits(normalize(text.orEmpty()).replace(PUNCT, " "))
        fun one(d: LocalDate) = d to d.plusDays(1)
        return when {
            q.isBlank() -> today to today.plusDays(2)
            Regex("\\bpasado manana\\b").containsMatchIn(q) -> one(today.plusDays(2))
            Regex("(?<!la )\\bmanana\\b").containsMatchIn(q) -> one(today.plusDays(1))
            Regex("\\bhoy\\b|\\besta (tarde|noche|manana)\\b").containsMatchIn(q) -> one(today)
            Regex("\\bfin de semana\\b").containsMatchIn(q) -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)).let { it to it.plusDays(2) }
            Regex("\\b(semana que viene|proxima semana)\\b").containsMatchIn(q) -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).let { it to it.plusDays(7) }
            Regex("\\bsemana\\b").containsMatchIn(q) -> today to today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
            else -> {
                Regex("\\b(\\d{1,2}) dias\\b").find(q)?.let { return today to today.plusDays(it.groupValues[1].toLong().coerceIn(1, 14)) }
                dateOf(q, today)?.let { one(it) } ?: (today to today.plusDays(2))
            }
        }
    }

    /** Minutos desde ahora: «dentro de 20 minutos», «en media hora», «en 2 horas», «en una hora y media». */
    private fun relative(q: String): Long? {
        if (!Regex("\\b(dentro de|en)\\b").containsMatchIn(q)) return null
        if (Regex("\\b(en|dentro de) (un )?(cuarto de hora)\\b").containsMatchIn(q)) return 15
        if (Regex("\\b(en|dentro de) (una )?media hora\\b").containsMatchIn(q)) return 30
        if (Regex("\\b(en|dentro de) un rato\\b").containsMatchIn(q)) return 30
        val m = Regex("\\b(?:dentro de|en) (\\d+) (minutos?|min|horas?|h|dias?|segundos?)\\b( y media)?").find(q) ?: return null
        val n = m.groupValues[1].toLong()
        val unit = m.groupValues[2]
        val half = m.groupValues[3].isNotEmpty()
        return when {
            unit.startsWith("h") -> n * 60 + if (half) 30 else 0
            unit.startsWith("d") -> n * 24 * 60
            unit.startsWith("s") -> 1
            else -> n
        }
    }

    private data class Said(val hour: Int, val minute: Int, val explicitPeriod: Boolean)

    private fun timeOf(q: String): Said? {
        if (Regex("\\bmediodia\\b").containsMatchIn(q)) return Said(12, 0, true)
        if (Regex("\\bmedianoche\\b").containsMatchIn(q)) return Said(0, 0, true)
        val m = Regex("\\b(?:a las|a la|las|la|sobre las|hacia las)\\s+(\\d{1,2})(?:[:h.](\\d{2}))?\\b").find(q)
            ?: Regex("\\b(\\d{1,2})[:h.](\\d{2})\\b").find(q)
            ?: Regex("\\b(\\d{1,2})\\s+(?:de la (?:manana|tarde|noche|madrugada)|en punto)\\b").find(q)
            ?: Regex("^(\\d{1,2})\\b(?!\\s*(?:minutos?|min|horas?|h|dias?|segundos?|de (?:${MONTHS.joinToString("|")})))").find(q)
        if (m == null) {
            return when {
                Regex("\\bpor la manana\\b").containsMatchIn(q) -> Said(9, 0, true)
                Regex("\\bpor la tarde\\b").containsMatchIn(q) -> Said(17, 0, true)
                Regex("\\bpor la noche\\b").containsMatchIn(q) -> Said(21, 0, true)
                else -> null
            }
        }
        var h = m.groupValues[1].toInt()
        var min = m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        val rest = q.substring(m.range.last + 1)
        when {
            rest.startsWith(" y media") -> min = 30
            rest.startsWith(" y cuarto") -> min = 15
            rest.startsWith(" menos cuarto") -> {
                min = 45
                h = (h + 23) % 24
            }
            Regex("^ y (\\d{1,2})\\b").find(rest) != null -> min = Regex("^ y (\\d{1,2})\\b").find(rest)!!.groupValues[1].toInt()
            Regex("^ menos (\\d{1,2})\\b").find(rest) != null -> {
                min = 60 - Regex("^ menos (\\d{1,2})\\b").find(rest)!!.groupValues[1].toInt()
                h = (h + 23) % 24
            }
        }
        val period = Regex("\\bde la (manana|tarde|noche|madrugada)\\b").find(q)?.groupValues?.get(1)
        if (period == "tarde" || period == "noche") {
            if (h in 1..11 && !(period == "noche" && h <= 3)) h += 12
        }
        if (h !in 0..23 || min !in 0..59) return null
        return Said(h, min, period != null || h >= 13 || h == 0)
    }

    /** «A las 5» suele ser por la tarde; «a las 9», dicho a las 12:30, ya solo puede ser por la noche. */
    private fun resolveHour(said: Said, q: String, now: LocalDateTime?): LocalTime {
        var h = said.hour
        if (!said.explicitPeriod && h in 1..6) h += 12
        if (!said.explicitPeriod && now != null && h in 7..11) {
            val morning = now.toLocalDate().atTime(h, said.minute)
            if (morning.isBefore(now) && now.toLocalDate().atTime(h + 12, said.minute).isAfter(now) && !q.contains("manana")) h += 12
        }
        return LocalTime.of(h, said.minute)
    }

    private fun dateOf(q: String, today: LocalDate): LocalDate? {
        if (Regex("\\bpasado manana\\b").containsMatchIn(q)) return today.plusDays(2)
        // «mañana», pero no «de la mañana» ni «por la mañana».
        if (Regex("(?<!la )\\bmanana\\b").containsMatchIn(q)) return today.plusDays(1)
        if (Regex("\\bhoy\\b|\\besta (tarde|noche|manana)\\b").containsMatchIn(q)) return today
        Regex("\\b(\\d{1,2}) de (${MONTHS.joinToString("|")})\\b").find(q)?.let { m ->
            val day = m.groupValues[1].toInt()
            val month = MONTHS.indexOf(m.groupValues[2]) + 1
            val date = runCatching { LocalDate.of(today.year, month, day) }.getOrNull() ?: return null
            return if (date.isBefore(today)) date.plusYears(1) else date
        }
        Regex("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b").find(q)?.let { m ->
            val day = m.groupValues[1].toInt()
            val month = m.groupValues[2].toInt()
            val year = m.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it } ?: today.year
            return runCatching { LocalDate.of(year, month, day) }.getOrNull()
        }
        for ((name, dow) in WEEKDAYS) {
            if (Regex("\\b$name\\b").containsMatchIn(q)) {
                val next = Regex("\\b$name que viene\\b|\\bproximo $name\\b|\\b$name proximo\\b").containsMatchIn(q)
                val date = today.with(TemporalAdjusters.nextOrSame(dow))
                return if (next && date == today) date.plusWeeks(1) else date
            }
        }
        Regex("\\bel (?:dia )?(\\d{1,2})\\b(?! de la)").find(q)?.let { m ->
            val day = m.groupValues[1].toInt()
            if (day !in 1..31) return null
            var date = runCatching { today.withDayOfMonth(day) }.getOrNull()
            if (date == null || date.isBefore(today)) date = runCatching { today.plusMonths(1).withDayOfMonth(day) }.getOrNull()
            return date
        }
        return null
    }
}
