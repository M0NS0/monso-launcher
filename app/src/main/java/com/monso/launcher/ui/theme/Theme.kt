package com.monso.launcher.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.monso.launcher.R
import com.monso.launcher.data.config.LookConfig

/** Paleta: negro cálido, bordes marcados y un amarillo suave solo para lo importante. */
@Immutable
data class MonsoColors(
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val line: Color,
    val paper: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val wallpaper: Boolean,
    val light: Boolean,
)

fun mix(a: Color, b: Color, t: Float): Color =
    Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)

private fun onAccentFor(c: Color): Color = if (c.luminance() > 0.5f) Color(0xFF171300) else Color(0xFFEFEBE1)

fun colorsFor(look: LookConfig): MonsoColors {
    val accent = Color(look.accent)
    val onAccent = onAccentFor(accent)
    return when (look.background) {
        "amoled" -> MonsoColors(
            Color(0xFF000000), Color(0xFF0D0D0C), Color(0xFF1A1A18), Color(0xFF34332E),
            Color(0xFFEFEBE1), Color(0xFF94908A), accent, onAccent, wallpaper = false, light = false,
        )
        "graphite" -> MonsoColors(
            Color(0xFF17181B), Color(0xFF1E2024), Color(0xFF292B30), Color(0xFF42454C),
            Color(0xFFECEEF1), Color(0xFF9AA0A8), accent, onAccent, wallpaper = false, light = false,
        )
        "leather" -> MonsoColors(
            accent, mix(accent, Color.Black, 0.06f), mix(accent, Color.Black, 0.13f), mix(accent, Color.Black, 0.28f),
            Color(0xFF141100), mix(accent, Color.Black, 0.62f), Color(0xFF141100), accent, wallpaper = false, light = true,
        )
        "wallpaper" -> MonsoColors(
            Color(0x73000000), Color(0xCC141412), Color(0xE6201F1C), Color(0x66EFEBE1),
            Color(0xFFF5F2EA), Color(0xFFCDC8BE), accent, onAccent, wallpaper = true, light = false,
        )
        else -> MonsoColors(
            Color(0xFF0B0B0A), Color(0xFF141412), Color(0xFF201F1C), Color(0xFF3A3832),
            Color(0xFFEFEBE1), Color(0xFF97928A), accent, onAccent, wallpaper = false, light = false,
        )
    }
}

@Immutable
data class MonsoType(
    val ui: FontFamily,
    val clock: FontFamily,
    val clockWeight: FontWeight,
    val clockSize: Float,
    val stackedClock: Boolean,
    val dot: FontFamily,
    val scale: Float,
    val iconPack: String = "",
)

val Hanken = FontFamily(
    Font(R.font.hanken_grotesk, FontWeight.Normal),
    Font(R.font.hanken_grotesk, FontWeight.Medium),
    Font(R.font.hanken_grotesk, FontWeight.SemiBold),
    Font(R.font.hanken_grotesk, FontWeight.Bold),
)
val Figtree = FontFamily(
    Font(R.font.figtree, FontWeight.Normal),
    Font(R.font.figtree, FontWeight.Medium),
    Font(R.font.figtree, FontWeight.SemiBold),
    Font(R.font.figtree, FontWeight.Bold),
)
val Atkinson = FontFamily(
    Font(R.font.atkinson_next, FontWeight.Normal),
    Font(R.font.atkinson_next, FontWeight.Medium),
    Font(R.font.atkinson_next, FontWeight.SemiBold),
    Font(R.font.atkinson_next, FontWeight.Bold),
)
val Sora = FontFamily(
    Font(R.font.sora, FontWeight.ExtraLight),
    Font(R.font.sora, FontWeight.Light),
    Font(R.font.sora, FontWeight.Normal),
    Font(R.font.sora, FontWeight.Medium),
    Font(R.font.sora, FontWeight.SemiBold),
)
val SofiaCondensed = FontFamily(
    Font(R.font.sofia_sans_condensed, FontWeight.ExtraLight),
    Font(R.font.sofia_sans_condensed, FontWeight.Light),
    Font(R.font.sofia_sans_condensed, FontWeight.Normal),
    Font(R.font.sofia_sans_condensed, FontWeight.Medium),
    Font(R.font.sofia_sans_condensed, FontWeight.Bold),
)
val Doto = FontFamily(Font(R.font.doto, FontWeight.Bold))

fun typeFor(look: LookConfig): MonsoType {
    val ui = when (look.font) {
        "figtree" -> Figtree
        "atkinson" -> Atkinson
        "sora" -> Sora
        "system" -> FontFamily.SansSerif
        else -> Hanken
    }
    val scale = look.textScale.coerceIn(0.85f, 1.25f)
    val pack = look.iconPack
    return when (look.clock) {
        "bold" -> MonsoType(ui, SofiaCondensed, FontWeight.Bold, 92f, false, Doto, scale, pack)
        "geo" -> MonsoType(ui, Sora, FontWeight.ExtraLight, 68f, false, Doto, scale, pack)
        "matrix" -> MonsoType(ui, Doto, FontWeight.Bold, 64f, false, Doto, scale, pack)
        "stacked" -> MonsoType(ui, SofiaCondensed, FontWeight.Medium, 62f, true, Doto, scale, pack)
        else -> MonsoType(ui, SofiaCondensed, FontWeight.Light, 92f, false, Doto, scale, pack)
    }
}

val LocalMonso = staticCompositionLocalOf { colorsFor(LookConfig()) }
val LocalMonsoType = staticCompositionLocalOf { typeFor(LookConfig()) }

@Composable
fun MonsoTheme(look: LookConfig, content: @Composable () -> Unit) {
    val colors = remember(look.background, look.accent) { colorsFor(look) }
    val type = remember(look.font, look.clock, look.textScale, look.iconPack) { typeFor(look) }
    CompositionLocalProvider(LocalMonso provides colors, LocalMonsoType provides type, content = content)
}
