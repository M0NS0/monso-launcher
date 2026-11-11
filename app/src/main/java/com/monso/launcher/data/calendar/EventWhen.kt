package com.monso.launcher.data.calendar

import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Cuándo es un evento, dicho corto para la cabecera: «en 20 min», «en 2 h 5 min», «hasta las 11:30» (si ya ha
 * empezado), «mañana», «pasado mañana» o «el miércoles». Vacío si es hoy, dentro de más de tres horas (ya se ve la hora).
 * Lo que empieza en menos de tres horas se dice en horas aunque sea pasada la medianoche.
 */
object EventWhen {
    private val spanish: Locale = Locale.forLanguageTag("es-ES")

    fun relative(begin: Long, end: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        if (begin <= now) {
            // En curso: hasta cuándo dura (si acaba hoy); antes salía solo «ahora».
            val ends = Instant.ofEpochMilli(end).atZone(zone)
            return if (end > now && ends.toLocalDate() == today) "hasta las %02d:%02d".format(ends.hour, ends.minute) else "ahora"
        }
        // Redondeando hacia arriba: a falta de 30 segundos, «en 1 min» (antes, «en 0 min»).
        val minutes = ((begin - now + 59_999L) / 60_000L).toInt()
        val start = Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(today, start)
        return when {
            minutes < 60 -> "en $minutes min"
            minutes < 180 -> "en ${minutes / 60} h" + if (minutes % 60 != 0) " ${minutes % 60} min" else ""
            days == 0L -> ""
            days == 1L -> "mañana"
            days == 2L -> "pasado mañana"
            else -> "el " + start.dayOfWeek.getDisplayName(TextStyle.FULL, spanish)
        }
    }
}
