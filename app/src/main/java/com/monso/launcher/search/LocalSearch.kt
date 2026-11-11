package com.monso.launcher.search

import android.content.Intent
import android.provider.Settings
import java.text.Normalizer
import java.text.NumberFormat
import java.util.Locale

data class SettingShortcut(val label: String, val glyph: String, val keywords: List<String>, val action: String)

/** Búsqueda local: puntuación de apps, ajustes, calculadora y conversiones. */
object LocalSearch {
    private val combining = Regex("\\p{Mn}+")
    private val numberFormat = NumberFormat.getNumberInstance(Locale.forLanguageTag("es-ES")).apply { maximumFractionDigits = 4 }

    fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(combining, "").lowercase(Locale.ROOT).trim()

    fun format(value: Double): String = numberFormat.format(value)

    /** Puntuación de una etiqueta ya normalizada frente a la búsqueda (0 = no coincide). */
    fun score(label: String, query: String): Int {
        if (query.isEmpty()) return 0
        if (label == query) return 120
        if (label.startsWith(query)) return 100
        val words = label.split(' ', '-', '_', '.').filter { it.isNotEmpty() }
        if (words.any { it.startsWith(query) }) return 80
        val initials = words.joinToString("") { it.take(1) }
        if (query.length >= 2 && initials.startsWith(query)) return 70
        if (label.contains(query)) return 50
        var matched = 0
        for (ch in label) if (matched < query.length && ch == query[matched]) matched++
        if (query.length >= 3 && matched == query.length) return 20
        return typoScore(label, words, query)
    }

    /**
     * Erratas al escribir («spotfy», «whatsaap», «instagarm», «telegarm»): una letra de más, de menos, cambiada o dos
     * letras al revés (dos fallos si la búsqueda es larga). Se compara con el principio de cada palabra y con la
     * etiqueta entera. Puntúa poco (por debajo de 50) para que Monso no abra una app por una errata al hablarle.
     */
    private fun typoScore(label: String, words: List<String>, query: String): Int {
        if (query.length < 4) return 0
        val allowed = if (query.length >= 7) 2 else 1
        var best = Int.MAX_VALUE
        val candidates = (words + label.replace(" ", "")).distinct()
        for (word in candidates) {
            if (word.length < query.length - allowed) continue
            // El principio de la palabra con la largura de la búsqueda (±1), para «whatsa» → «whatsapp».
            for (len in (query.length - 1)..(query.length + 1)) {
                if (len < 1 || len > word.length) continue
                best = minOf(best, distance(word.substring(0, len), query, allowed))
                if (best == 0) break
            }
        }
        return when {
            best == 0 -> 20
            best == 1 -> 15
            best <= allowed -> 10
            else -> 0
        }
    }

    /** Distancia de edición con trasposiciones (Damerau, alineación óptima); corta en cuanto pasa de [limit]. */
    internal fun distance(a: String, b: String, limit: Int = Int.MAX_VALUE): Int {
        if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
        val rows = a.length + 1
        val cols = b.length + 1
        val d = Array(rows) { IntArray(cols) }
        for (i in 0 until rows) d[i][0] = i
        for (j in 0 until cols) d[0][j] = j
        for (i in 1 until rows) {
            var rowMin = Int.MAX_VALUE
            for (j in 1 until cols) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, d[i - 2][j - 2] + 1)
                d[i][j] = v
                rowMin = minOf(rowMin, v)
            }
            if (rowMin > limit) return limit + 1
        }
        return d[a.length][b.length]
    }

    val settings: List<SettingShortcut> = listOf(
        SettingShortcut("Wi-Fi", "wifi", listOf("wifi", "wi-fi", "internet", "red"), Settings.ACTION_WIFI_SETTINGS),
        SettingShortcut("Bluetooth", "bt", listOf("bluetooth", "auriculares"), Settings.ACTION_BLUETOOTH_SETTINGS),
        SettingShortcut("Linterna", "bolt", listOf("linterna", "flash", "luz"), "torch"),
        SettingShortcut("Pantalla y brillo", "display", listOf("pantalla", "brillo"), Settings.ACTION_DISPLAY_SETTINGS),
        SettingShortcut("Sonido", "sound", listOf("sonido", "volumen", "tono"), Settings.ACTION_SOUND_SETTINGS),
        SettingShortcut("Batería", "battery", listOf("bateria", "ahorro"), Intent.ACTION_POWER_USAGE_SUMMARY),
        SettingShortcut("No molestar", "moon", listOf("no molestar", "silencio"), "android.settings.ZEN_MODE_SETTINGS"),
        SettingShortcut("Ubicación", "pin", listOf("ubicacion", "gps", "localizacion"), Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        SettingShortcut("Modo avión", "plane", listOf("avion", "modo avion"), Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        SettingShortcut("Datos móviles", "signal", listOf("datos", "movil", "sim"), Settings.ACTION_DATA_ROAMING_SETTINGS),
        SettingShortcut("Aplicaciones", "apps", listOf("aplicaciones", "apps"), Settings.ACTION_APPLICATION_SETTINGS),
        SettingShortcut("Almacenamiento", "storage", listOf("almacenamiento", "memoria", "espacio"), Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        SettingShortcut("Ajustes", "gear", listOf("ajustes", "configuracion"), Settings.ACTION_SETTINGS),
    )

    fun settingsFor(query: String): List<SettingShortcut> {
        if (query.length < 2) return emptyList()
        return settings.filter { s ->
            normalize(s.label).startsWith(query) || s.keywords.any { it.startsWith(query) || (query.length > 4 && query.startsWith(it)) }
        }.take(3)
    }

    /** Calculadora sencilla: + − × ÷ ^ %, paréntesis y «18% de 240». */
    fun calc(input: String): Double? {
        var s = normalize(input).removePrefix("cuanto es").removePrefix("calcula").trim()
            .replace(',', '.').replace(" ", "")
        Regex("^(\\d+(?:\\.\\d+)?)%de(\\d+(?:\\.\\d+)?)$").find(s)?.let {
            return it.groupValues[1].toDouble() * it.groupValues[2].toDouble() / 100.0
        }
        if (!Regex("^[\\d.+\\-*/x×÷()%^]+$").matches(s)) return null
        if (!Regex("\\d[+\\-*/x×÷%^]").containsMatchIn(s)) return null
        s = s.replace('x', '*').replace('×', '*').replace('÷', '/')
        return try {
            val parser = Parser(s)
            val value = parser.expr()
            if (parser.pos != s.length || value.isNaN() || value.isInfinite()) null else value
        } catch (e: Exception) {
            null
        }
    }

    private class Parser(val s: String) {
        var pos = 0
        private fun peek(): Char = if (pos < s.length) s[pos] else '\u0000'

        fun expr(): Double {
            var v = term()
            while (peek() == '+' || peek() == '-') {
                val op = s[pos++]
                val r = term()
                v = if (op == '+') v + r else v - r
            }
            return v
        }

        private fun term(): Double {
            var v = power()
            while (peek() == '*' || peek() == '/') {
                val op = s[pos++]
                val r = power()
                v = if (op == '*') v * r else v / r
            }
            return v
        }

        private fun power(): Double {
            val base = factor()
            if (peek() == '^') {
                pos++
                return Math.pow(base, power())
            }
            return base
        }

        private fun factor(): Double {
            if (peek() == '-') {
                pos++
                return -factor()
            }
            if (peek() == '(') {
                pos++
                val v = expr()
                if (peek() != ')') throw IllegalStateException("falta )")
                pos++
                return v
            }
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            if (start == pos) throw IllegalStateException("número esperado")
            var v = s.substring(start, pos).toDouble()
            if (peek() == '%') {
                pos++
                v /= 100.0
            }
            return v
        }
    }

    private val units: Map<String, List<String>> = mapOf(
        "km" to listOf("km", "kilometro", "kilometros"),
        "mi" to listOf("mi", "milla", "millas"),
        "kg" to listOf("kg", "kilo", "kilos", "kilogramos"),
        "lb" to listOf("lb", "libra", "libras"),
        "c" to listOf("c", "°c", "ºc", "celsius", "grados"),
        "f" to listOf("f", "°f", "ºf", "fahrenheit"),
        "cm" to listOf("cm", "centimetros"),
        "in" to listOf("in", "pulgada", "pulgadas"),
        "m" to listOf("m", "metro", "metros"),
        "ft" to listOf("ft", "pie", "pies"),
        "l" to listOf("l", "litro", "litros"),
        "gal" to listOf("gal", "galon", "galones"),
    )
    private val unitLabel = mapOf(
        "km" to "km", "mi" to "millas", "kg" to "kg", "lb" to "libras", "c" to "°C", "f" to "°F",
        "cm" to "cm", "in" to "pulgadas", "m" to "m", "ft" to "pies", "l" to "litros", "gal" to "galones",
    )
    private val conversions: Map<String, (Double) -> Double> = mapOf(
        "km>mi" to { v -> v * 0.621371 }, "mi>km" to { v -> v / 0.621371 },
        "kg>lb" to { v -> v * 2.20462 }, "lb>kg" to { v -> v / 2.20462 },
        "c>f" to { v -> v * 9 / 5 + 32 }, "f>c" to { v -> (v - 32) * 5 / 9 },
        "cm>in" to { v -> v / 2.54 }, "in>cm" to { v -> v * 2.54 },
        "m>ft" to { v -> v * 3.28084 }, "ft>m" to { v -> v / 3.28084 },
        "l>gal" to { v -> v * 0.264172 }, "gal>l" to { v -> v / 0.264172 },
    )

    private fun unitOf(word: String): String? = units.entries.firstOrNull { word in it.value }?.key

    /** «10 km en millas» → «10 km = 6,21 millas». Recibe la búsqueda ya normalizada. */
    fun convert(query: String): String? {
        val m = Regex("(-?\\d+(?:\\.\\d+)?)\\s*([a-z°º]+)\\s+(?:a|en)\\s+([a-z°º]+)").find(query.replace(',', '.')) ?: return null
        val from = unitOf(m.groupValues[2]) ?: return null
        val to = unitOf(m.groupValues[3]) ?: return null
        val fn = conversions["$from>$to"] ?: return null
        val value = m.groupValues[1].toDouble()
        return "${format(value)} ${unitLabel[from]} = ${format(fn(value))} ${unitLabel[to]}"
    }
}
