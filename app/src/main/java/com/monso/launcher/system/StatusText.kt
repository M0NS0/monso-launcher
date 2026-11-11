package com.monso.launcher.system

import java.time.Instant
import java.time.ZoneId

/**
 * Los textos de la línea de estado del inicio (bajo el reloj): la próxima alarma, si va a llover y la batería cuando
 * importa (cargando o baja). Cada uno es null cuando no hay nada que decir, para que la línea solo salga si hace falta.
 */
object StatusText {
    /** Batería baja: a partir de aquí se avisa en el inicio. */
    const val LOW = 20

    /** «Cargando 82 % · llena en 35 min», «Cargada» o «Batería 15 %»; null si no carga y le queda bastante. */
    fun battery(level: Int, charging: Boolean, minutesToFull: Int?): String? = when {
        level < 0 -> null
        charging && level >= 100 -> "Cargada"
        charging -> "Cargando $level %" + (minutesToFull?.takeIf { it in 1..720 }?.let { " · llena en ${duration(it)}" } ?: "")
        level <= LOW -> "Batería $level %"
        else -> null
    }

    /** «Alarma 07:00» si suena en las próximas 24 horas (como el reloj elegido: 24 h o «7:00 a. m.»). */
    fun alarm(trigger: Long, now: Long, use24h: Boolean, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (trigger <= now || trigger - now > 24 * 3_600_000L) return null
        val t = Instant.ofEpochMilli(trigger).atZone(zone)
        return "Alarma " + clock(t.hour, t.minute, use24h)
    }

    /** «Lluvia 60 %» si la probabilidad de hoy es alta (40 % o más). */
    fun rain(chance: Int?): String? = chance?.takeIf { it in 40..100 }?.let { "Lluvia $it %" }

    fun clock(hour: Int, minute: Int, use24h: Boolean): String =
        if (use24h) "%02d:%02d".format(hour, minute) else "%d:%02d %s".format(if (hour % 12 == 0) 12 else hour % 12, minute, if (hour < 12) "a. m." else "p. m.")

    private fun duration(minutes: Int): String = when {
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0 -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}
