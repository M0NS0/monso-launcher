package com.monso.launcher.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Iconos de trazo fino para la interfaz (los de las apps son los suyos). */
object Glyphs {
    private val cache = HashMap<String, ImageVector>()

    fun get(name: String): ImageVector = synchronized(cache) {
        cache.getOrPut(name) { build(name, paths[name] ?: paths.getValue("spark")) }
    }

    private fun build(name: String, data: List<String>): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
        for (d in data) {
            builder.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return builder.build()
    }

    private fun circle(cx: Float, cy: Float, r: Float): String =
        "M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0"

    private fun rect(x: Float, y: Float, w: Float, h: Float, rx: Float): String {
        val iw = w - 2 * rx
        val ih = h - 2 * rx
        return "M${x + rx},$y h$iw a$rx,$rx 0 0 1 $rx,$rx v$ih a$rx,$rx 0 0 1 ${-rx},$rx h${-iw} a$rx,$rx 0 0 1 ${-rx},${-rx} v${-ih} a$rx,$rx 0 0 1 $rx,${-rx} z"
    }

    private val paths: Map<String, List<String>> by lazy {
        mapOf(
            "chat" to listOf("M5 5h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-9l-5 4v-4H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z"),
            "camera" to listOf("M4 8h3l1.5-2h7L17 8h3v11H4z", circle(12f, 13.5f, 3.5f)),
            "mail" to listOf(rect(3f, 5.5f, 18f, 13f, 1.5f), "M3.5 7l8.5 6 8.5-6"),
            "music" to listOf("M9 18V6.5l10-2V16", circle(6.5f, 18f, 2.5f), circle(16.5f, 16f, 2.5f)),
            "pin" to listOf("M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 0 1 13 0c0 5.4-6.5 11-6.5 11z", circle(12f, 10f, 2.3f)),
            "calendar" to listOf(rect(4f, 5.5f, 16f, 14.5f, 1.5f), "M4 10h16M8.5 3.5v4M15.5 3.5v4"),
            "phone" to listOf("M7 3.5h2.5l1.8 4.6-2 1.3a11 11 0 0 0 5.3 5.3l1.3-2 4.6 1.8V17a2 2 0 0 1-2 2A15.5 15.5 0 0 1 5 5.5a2 2 0 0 1 2-2z"),
            "gear" to listOf(circle(12f, 12f, 3f), "M12 3v2.5M12 18.5V21M3 12h2.5M18.5 12H21M5.6 5.6l1.8 1.8M16.6 16.6l1.8 1.8M5.6 18.4l1.8-1.8M16.6 7.4l1.8-1.8"),
            "clock" to listOf(circle(12f, 12f, 8.5f), "M12 7.5V12l3 2"),
            "globe" to listOf(circle(12f, 12f, 8.5f), "M3.5 12h17M12 3.5c2.5 2.6 3.6 5.3 3.6 8.5s-1.1 5.9-3.6 8.5c-2.5-2.6-3.6-5.3-3.6-8.5S9.5 6.1 12 3.5z"),
            "calc" to listOf(rect(5.5f, 3f, 13f, 18f, 2f), "M8.5 7h7M9 12h.01M12 12h.01M15 12h.01M9 15.5h.01M12 15.5h.01M15 15.5h.01"),
            "spark" to listOf("M12 3.5l1.9 6.6 6.6 1.9-6.6 1.9-1.9 6.6-1.9-6.6L3.5 12l6.6-1.9z"),
            "users" to listOf(circle(9f, 8.5f, 3f), "M3.5 19a5.5 5.5 0 0 1 11 0M15.5 5.6a3 3 0 0 1 0 5.8M17 19a5.5 5.5 0 0 0-2.5-4.6"),
            "search" to listOf(circle(11f, 11f, 6.5f), "M20 20l-4.2-4.2"),
            "mic" to listOf(rect(9f, 3.5f, 6f, 11f, 3f), "M5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v2.5"),
            "sliders" to listOf("M4 7h10M18 7h2M4 17h4M12 17h8", circle(16f, 7f, 2f), circle(10f, 17f, 2f)),
            "help" to listOf(circle(12f, 12f, 8.5f), "M9.8 9.5a2.3 2.3 0 0 1 4.4.9c0 1.6-2.2 2-2.2 3.4M12 16.8h.01"),
            "x" to listOf("M6 6l12 12M18 6L6 18"),
            "sun" to listOf(circle(12f, 12f, 4f), "M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"),
            "moon" to listOf("M19 14.5A7.5 7.5 0 0 1 9.5 5a7.5 7.5 0 1 0 9.5 9.5z"),
            "cloud" to listOf("M7.5 18.5h9a4 4 0 0 0 .6-7.95A5.5 5.5 0 0 0 6.6 11 3.75 3.75 0 0 0 7.5 18.5z"),
            "cloudsun" to listOf("M8 6.5a3.5 3.5 0 0 1 6.2 1.3", "M7.5 19h9a3.5 3.5 0 0 0 .4-7 5 5 0 0 0-9.6 1A3 3 0 0 0 7.5 19z"),
            "rain" to listOf("M7.5 15h9a3.5 3.5 0 0 0 .4-7 5 5 0 0 0-9.6 1A3 3 0 0 0 7.5 15z", "M9 18l-1 2M13 18l-1 2M17 18l-1 2"),
            "snow" to listOf("M7.5 15h9a3.5 3.5 0 0 0 .4-7 5 5 0 0 0-9.6 1A3 3 0 0 0 7.5 15z", "M9 18.5h.01M12 20.5h.01M15 18.5h.01"),
            "check" to listOf("M5 12.5l4.5 4.5L19 7.5"),
            "plus" to listOf("M12 5v14M5 12h14"),
            "minus" to listOf(circle(12f, 12f, 8.5f), "M8 12h8"),
            "reply" to listOf("M10 7L4.5 12 10 17", "M5 12h9a5 5 0 0 1 5 5v1"),
            "chevron" to listOf("M9 6l6 6-6 6"),
            "back" to listOf("M15 6l-6 6 6 6"),
            "bolt" to listOf("M13 3L5 13.5h6L10 21l8-10.5h-6z"),
            "eyeoff" to listOf("M3 3l18 18", "M10.6 6.1A9.8 9.8 0 0 1 12 6c5 0 8.5 4.2 9.5 6-.5.9-1.6 2.4-3.1 3.7M6.6 7.6C4.6 8.9 3.2 10.8 2.5 12c1 1.8 4.5 6 9.5 6 1.5 0 2.8-.4 4-1"),
            "edit" to listOf("M4 20h4L19 9l-4-4L4 16z"),
            "info" to listOf(circle(12f, 12f, 8.5f), "M12 11v5M12 8h.01"),
            "trash" to listOf("M5 7h14M9 7V5h6v2M7 7l1 12h8l1-12"),
            "briefcase" to listOf(rect(4f, 7f, 16f, 12f, 1.5f), "M9 7V5h6v2M4 12h16"),
            "layers" to listOf("M12 4l8.5 4.5L12 13 3.5 8.5z", "M3.5 12.5L12 17l8.5-4.5M3.5 16.5L12 21l8.5-4.5"),
            "wifi" to listOf("M3 9a13 13 0 0 1 18 0M6 12.5a8.5 8.5 0 0 1 12 0M9 16a4 4 0 0 1 6 0M12 19.5h.01"),
            "bt" to listOf("M7 7l10 10-5 4V3l5 4L7 17"),
            "battery" to listOf(rect(3f, 7f, 16f, 10f, 2f), "M21.5 10.5v3"),
            "sound" to listOf("M4 9.5h3.5L12 5.5v13l-4.5-4H4z", "M16 9a4 4 0 0 1 0 6M18.5 6.5a7.5 7.5 0 0 1 0 11"),
            "display" to listOf(rect(3f, 4f, 18f, 13f, 1.5f), "M8 20.5h8M12 17v3.5"),
            "apps" to listOf("M5 5h4v4H5zM15 5h4v4h-4zM5 15h4v4H5zM15 15h4v4h-4z"),
            "plane" to listOf("M10.5 13.5L3.5 16v-2l7-4.5V5a1.5 1.5 0 0 1 3 0v4.5l7 4.5v2l-7-2.5V18l2 1.5v1.5l-3.5-1-3.5 1v-1.5l2-1.5z"),
            "signal" to listOf("M5 19v-3M10 19v-6M15 19V9M20 19V5"),
            "storage" to listOf(rect(4f, 4f, 16f, 16f, 2f), "M4 13h16M8 16.5h.01"),
            "up" to listOf("M12 19V5M6 11l6-6 6 6"),
            "down" to listOf("M12 5v14M6 13l6 6 6-6"),
            "side" to listOf("M4 12h16M8 8l-4 4 4 4M16 8l4 4-4 4"),
            "two" to listOf("M8 20V9M13 20V7", "M17 11l3 3-3 3"),
            "edge" to listOf("M18 3.5v17", "M8 9l3 3-3 3"),
            "hold" to listOf(circle(12f, 12f, 3f), circle(12f, 12f, 7.5f)),
            "target" to listOf(circle(12f, 12f, 8.5f), circle(12f, 12f, 4.5f), "M12 12h.01"),
            "shield" to listOf("M12 3.5l7 3v5.5c0 4.2-3 7.5-7 8.5-4-1-7-4.3-7-8.5V6.5z"),
            "home" to listOf("M4 11l8-6.5 8 6.5V20H4z", "M10 20v-5h4v5"),
            "photo" to listOf(rect(3.5f, 5f, 17f, 14f, 1.5f), "M4 16l5-5 4 4 2.5-2.5L20 17", circle(15.5f, 9f, 1.4f)),
            "play" to listOf("M7.5 5v14l11-7z"),
            "pause" to listOf("M8.5 5.5v13M15.5 5.5v13"),
            "prev" to listOf("M18 6v12l-8.5-6zM6 6v12"),
            "next" to listOf("M6 6v12l8.5-6zM18 6v12"),
            "timer" to listOf(circle(12f, 13f, 7.5f), "M12 9v4l2.5 1.5M9.5 2.5h5"),
            "repeat" to listOf("M4.5 11V9.5A3 3 0 0 1 7.5 6.5H18", "M15.5 4l2.5 2.5-2.5 2.5", "M19.5 13v1.5a3 3 0 0 1-3 3H6", "M8.5 20L6 17.5 8.5 15"),
            "hourglass" to listOf("M7 3.5h10M7 20.5h10", "M8 3.5c0 4 4 5 4 8.5s-4 4.5-4 8.5M16 3.5c0 4-4 5-4 8.5s4 4.5 4 8.5"),
            "link" to listOf("M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1", "M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1"),
            "speaker" to listOf("M4 9.5h3.5L12 5.5v13l-4.5-4H4z", "M16 9a4 4 0 0 1 0 6M18.5 6.5a7.5 7.5 0 0 1 0 11"),
            "lock" to listOf(rect(5f, 10.5f, 14f, 10f, 2f), "M8 10.5V8a4 4 0 0 1 8 0v2.5"),
            "key" to listOf(circle(8f, 15f, 3.5f), "M10.5 12.5L20 3M16 7l2.5 2.5M14 9l2 2"),
            "chart" to listOf("M4 20h16", "M7 16v-4M12 16V7M17 16v-7"),
            "hand" to listOf("M8 13V6.5a1.5 1.5 0 0 1 3 0V12M11 11V5a1.5 1.5 0 0 1 3 0v6M14 11V6.5a1.5 1.5 0 0 1 3 0V14c0 3.5-2.5 6.5-6 6.5-2.4 0-4.2-1.3-5.4-3.3L4 14.6a1.4 1.4 0 0 1 2.3-1.6L8 15"),
        )
    }
}
