package com.monso.launcher.ui.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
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
    /** Granulado de piel por encima del fondo (los de cuero): 0 sin textura. */
    val grain: Float = 0f,
)

fun mix(a: Color, b: Color, t: Float): Color =
    Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)

private fun onAccentFor(c: Color): Color = if (c.luminance() > 0.5f) Color(0xFF171300) else Color(0xFFEFEBE1)

private val LIGHT_TEXT = Color(0xFFEFEBE1)
private val DARK_TEXT = Color(0xFF1C1A16)

/** Los fondos que se pueden elegir, con su nombre. */
val BACKGROUNDS = listOf(
    "warm" to "Negro cálido",
    "amoled" to "Negro puro",
    "graphite" to "Grafito",
    "navy" to "Azul noche",
    "forest" to "Verde bosque",
    "wine" to "Burdeos",
    "paper" to "Papel",
    "leather" to "Cuero amarillo",
    "leather_black" to "Cuero negro",
    "leather_brown" to "Cuero marrón",
    "custom" to "Color propio",
    "wallpaper" to "Mi fondo de pantalla",
)

/** Un fondo oscuro a partir de su color: superficies algo más claras, bordes y texto claro. */
private fun darkFrom(base: Color, accent: Color, grain: Float = 0f): MonsoColors = MonsoColors(
    base, mix(base, Color.White, 0.04f), mix(base, Color.White, 0.09f), mix(base, Color.White, 0.20f),
    LIGHT_TEXT, mix(LIGHT_TEXT, base, 0.40f), accent, onAccentFor(accent), wallpaper = false, light = false, grain = grain,
)

/**
 * Un fondo claro: texto oscuro y el acento oscurecido si hace falta, para que se lea encima (un amarillo claro sobre
 * papel apenas se ve).
 */
private fun lightFrom(base: Color, accent: Color, grain: Float = 0f): MonsoColors {
    val readable = if (accent.luminance() > 0.35f) mix(accent, DARK_TEXT, 0.45f) else accent
    return MonsoColors(
        base, mix(base, Color.Black, 0.04f), mix(base, Color.Black, 0.09f), mix(base, Color.Black, 0.22f),
        DARK_TEXT, mix(DARK_TEXT, base, 0.45f), readable, onAccentFor(readable), wallpaper = false, light = true, grain = grain,
    )
}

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
        "navy" -> darkFrom(Color(0xFF0E1522), accent)
        "forest" -> darkFrom(Color(0xFF0E1813), accent)
        "wine" -> darkFrom(Color(0xFF1C0E12), accent)
        "paper" -> lightFrom(Color(0xFFF2EEE5), accent)
        // El cuero amarillo es siempre el del POCO (antes tomaba el color de acento y, con otros acentos, quedaba
        // un fondo de un color raro y plano): mostaza con granulado de piel, letras y detalles en marrón muy oscuro.
        "leather" -> {
            val base = Color(0xFFE2AE36)
            val ink = Color(0xFF241A04)
            MonsoColors(
                base, mix(base, Color.Black, 0.05f), mix(base, Color.Black, 0.11f), mix(base, ink, 0.32f),
                ink, mix(ink, base, 0.42f), ink, base, wallpaper = false, light = true, grain = 0.85f,
            )
        }
        "leather_black" -> darkFrom(Color(0xFF1A1917), accent, grain = 1f)
        "leather_brown" -> darkFrom(Color(0xFF583922), accent, grain = 0.9f).copy(paper = Color(0xFFF3E6D3), muted = Color(0xFFC9AE8F))
        "custom" -> {
            val base = Color(look.customBackground)
            if (base.luminance() > 0.4f) lightFrom(base, accent) else darkFrom(base, accent)
        }
        "wallpaper" -> {
            val dim = look.wallpaperDim.coerceIn(0f, 0.9f)
            MonsoColors(
                Color.Black.copy(alpha = dim), Color(0xCC141412), Color(0xE6201F1C), Color(0x66EFEBE1),
                Color(0xFFF5F2EA), Color(0xFFCDC8BE), accent, onAccent, wallpaper = true, light = false,
            )
        }
        else -> MonsoColors(
            Color(0xFF0B0B0A), Color(0xFF141412), Color(0xFF201F1C), Color(0xFF3A3832),
            Color(0xFFEFEBE1), Color(0xFF97928A), accent, onAccent, wallpaper = false, light = false,
        )
    }
}

/** El granulado de piel, cargado una sola vez. */
private var grainBitmap: ImageBitmap? = null

/**
 * Fondo de una superficie de Monso: su color y, en los fondos de cuero, el granulado de piel encima (mezclado con «luz
 * suave», así sirve para cualquier color). [grain]: la fuerza del granulado (la del fondo elegido, salvo que se diga).
 */
@Composable
fun Modifier.monsoSurface(color: Color, grain: Float = LocalMonso.current.grain): Modifier {
    if (grain <= 0f || color.alpha < 1f) return this.background(color)
    val resources = LocalContext.current.resources
    val brush = remember {
        val bitmap = grainBitmap ?: ImageBitmap.imageResource(resources, R.drawable.grano_cuero).also { grainBitmap = it }
        ShaderBrush(ImageShader(bitmap, TileMode.Repeated, TileMode.Repeated))
    }
    return this.drawBehind {
        drawRect(color)
        drawRect(brush, alpha = grain.coerceIn(0f, 1f), blendMode = BlendMode.Softlight)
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

// Un archivo por grosor: con las fuentes variables, Android las dibujaba todas con el grosor normal (y los relojes
// «Condensado» y «Grueso» salían iguales).
val Hanken = FontFamily(
    Font(R.font.hanken_400, FontWeight.Normal),
    Font(R.font.hanken_500, FontWeight.Medium),
    Font(R.font.hanken_600, FontWeight.SemiBold),
    Font(R.font.hanken_700, FontWeight.Bold),
)
val Figtree = FontFamily(
    Font(R.font.figtree_400, FontWeight.Normal),
    Font(R.font.figtree_500, FontWeight.Medium),
    Font(R.font.figtree_600, FontWeight.SemiBold),
    Font(R.font.figtree_700, FontWeight.Bold),
)
val Atkinson = FontFamily(
    Font(R.font.atkinson_400, FontWeight.Normal),
    Font(R.font.atkinson_500, FontWeight.Medium),
    Font(R.font.atkinson_600, FontWeight.SemiBold),
    Font(R.font.atkinson_700, FontWeight.Bold),
)
val Sora = FontFamily(
    Font(R.font.sora_200, FontWeight.ExtraLight),
    Font(R.font.sora_300, FontWeight.Light),
    Font(R.font.sora_400, FontWeight.Normal),
    Font(R.font.sora_500, FontWeight.Medium),
    Font(R.font.sora_600, FontWeight.SemiBold),
)
val SofiaCondensed = FontFamily(
    Font(R.font.sofia_condensed_200, FontWeight.ExtraLight),
    Font(R.font.sofia_condensed_300, FontWeight.Light),
    Font(R.font.sofia_condensed_400, FontWeight.Normal),
    Font(R.font.sofia_condensed_500, FontWeight.Medium),
    Font(R.font.sofia_condensed_700, FontWeight.Bold),
    Font(R.font.sofia_condensed_900, FontWeight.Black),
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
        "bold" -> MonsoType(ui, SofiaCondensed, FontWeight.Black, 92f, false, Doto, scale, pack)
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
    val colors = remember(look.background, look.accent, look.customBackground, look.wallpaperDim) { colorsFor(look) }
    val type = remember(look.font, look.clock, look.textScale, look.iconPack) { typeFor(look) }
    CompositionLocalProvider(LocalMonso provides colors, LocalMonsoType provides type, content = content)
}
