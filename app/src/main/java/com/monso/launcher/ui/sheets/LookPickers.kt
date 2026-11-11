package com.monso.launcher.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.monso.launcher.data.config.LookConfig
import com.monso.launcher.ui.theme.BACKGROUNDS
import com.monso.launcher.ui.theme.Glyph
import com.monso.launcher.ui.theme.GlyphButton
import com.monso.launcher.ui.theme.Glyphs
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.T
import com.monso.launcher.ui.theme.colorsFor
import com.monso.launcher.ui.theme.monsoSurface
import com.monso.launcher.ui.theme.typeFor
import kotlin.math.roundToInt

/** Colores de acento ya hechos (y «Otro…» para elegir cualquiera). */
val ACCENTS = listOf(
    0xFFE9C857 to "Amarillo POCO",
    0xFFFFD21F to "Amarillo vivo",
    0xFFF2A93B to "Ámbar",
    0xFFF08F6E to "Coral",
    0xFFE5636B to "Rojo",
    0xFFF29CC2 to "Rosa",
    0xFFB9A2F2 to "Lila",
    0xFF94C2F0 to "Cielo",
    0xFF5B8DEF to "Azul",
    0xFF6FD3D0 to "Turquesa",
    0xFF8FCFB0 to "Menta",
    0xFFD7E36A to "Lima",
    0xFFE6DCC6 to "Hueso",
    0xFFF5F5F2 to "Blanco",
)

/** Los fondos como muestras pequeñas de cómo queda el inicio con cada uno. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackgroundPicker(look: LookConfig, onSelect: (String) -> Unit, onEditCustom: () -> Unit) {
    val c = LocalMonso.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BACKGROUNDS.forEach { (id, name) ->
            val palette = remember(id, look.accent, look.customBackground) { colorsFor(look.copy(background = id, wallpaperDim = 0.35f)) }
            val clock = remember(look.clock) { typeFor(look) }
            val selected = look.background == id
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier
                    .width(74.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { if (id == "custom" && selected) onEditCustom() else onSelect(id) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(width = 74.dp, height = 96.dp)
                        .clip(shape)
                        .then(
                            if (id == "wallpaper") {
                                Modifier
                                    .background(Brush.linearGradient(listOf(Color(0xFF35566F), Color(0xFF9C6B45), Color(0xFF2D3B2C))))
                                    .background(Color.Black.copy(alpha = 0.35f))
                            } else {
                                Modifier.monsoSurface(palette.ink, palette.grain)
                            },
                        )
                        .border(if (selected) 2.dp else 1.dp, if (selected) c.paper else c.line, shape)
                        .padding(9.dp),
                ) {
                    Column {
                        BasicText(
                            "12:30",
                            style = TextStyle(color = palette.paper, fontFamily = clock.clock, fontWeight = clock.clockWeight, fontSize = 19.sp),
                        )
                        Box(Modifier.padding(top = 7.dp).size(34.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(palette.paper.copy(alpha = 0.85f)))
                        Box(Modifier.padding(top = 5.dp).size(26.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(palette.muted))
                        Box(Modifier.padding(top = 5.dp).size(18.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(palette.accent))
                    }
                    when (id) {
                        "custom" -> Glyph(Glyphs.get("edit"), palette.paper, 14.dp, Modifier.align(Alignment.BottomEnd))
                        "wallpaper" -> Glyph(Glyphs.get("photo"), Color.White, 14.dp, Modifier.align(Alignment.BottomEnd))
                    }
                }
                T(
                    name,
                    size = 11.sp,
                    color = if (selected) c.paper else c.muted,
                    weight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    align = TextAlign.Center,
                    lineHeight = 13.sp,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
        }
    }
}

/** Muestras de acento y, al final, «Otro…» para elegir cualquier color. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccentSwatches(selected: Long, onSelect: (Long) -> Unit, onCustom: () -> Unit) {
    val c = LocalMonso.current
    val custom = ACCENTS.none { it.first == selected }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ACCENTS.forEach { (value, _) ->
            Swatch(Color(value), value == selected) { onSelect(value) }
        }
        // «Otro…»: un círculo con todos los tonos (o el color propio, si es el elegido).
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .border(2.dp, if (custom) c.paper else Color.Transparent, CircleShape)
                .clickable(onClick = onCustom)
                .padding(4.dp)
                .clip(CircleShape)
                .background(if (custom) SolidBrushOf(Color(selected)) else HUE_SWEEP),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(Glyphs.get(if (custom) "edit" else "plus"), if (custom && Color(selected).toArgb().luma() > 0.5f) Color(0xFF171300) else Color.White, 15.dp)
        }
    }
}

@Composable
private fun Swatch(color: Color, on: Boolean, onClick: () -> Unit) {
    val c = LocalMonso.current
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .border(2.dp, if (on) c.paper else Color.Transparent, CircleShape)
            .clickable(onClick = onClick)
            .padding(4.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Glyph(Glyphs.get("check"), if (color.toArgb().luma() > 0.5f) Color(0xFF171300) else Color.White, 16.dp)
    }
}

private fun Int.luma(): Float = ColorUtils.calculateLuminance(this).toFloat()

private fun SolidBrushOf(color: Color): Brush = Brush.linearGradient(listOf(color, color))

private val HUE_SWEEP: Brush = Brush.sweepGradient(
    listOf(Color(0xFFFF4D4D), Color(0xFFFFD24D), Color(0xFF6BE06B), Color(0xFF4DD2FF), Color(0xFF6B6BFF), Color(0xFFFF4DFF), Color(0xFFFF4D4D)),
)

private val HUE_TRACK: Brush = Brush.horizontalGradient(
    listOf(Color(0xFFFF4D4D), Color(0xFFFFD24D), Color(0xFF6BE06B), Color(0xFF4DD2FF), Color(0xFF6B6BFF), Color(0xFFFF4DFF), Color(0xFFFF4D4D)),
)

/** Un deslizador sencillo (0 a 1): se toca o se arrastra. [track]: el dibujo de la barra (si no, la del tema). */
@Composable
fun MonsoSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, track: Brush? = null) {
    val c = LocalMonso.current
    var width by remember { mutableIntStateOf(1) }
    val change by rememberUpdatedState(onChange)
    val thumb = 26.dp
    val thumbPx = with(LocalDensity.current) { thumb.toPx() }
    fun at(x: Float) = ((x - thumbPx / 2) / (width - thumbPx).coerceAtLeast(1f)).coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .onSizeChanged { width = it.width }
            .pointerInput(Unit) { detectTapGestures { change(at(it.x)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { pointer, _ ->
                    pointer.consume()
                    change(at(pointer.position.x))
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val bar = RoundedCornerShape(6.dp)
        Box(
            Modifier
                .padding(horizontal = thumb / 2)
                .fillMaxWidth()
                .height(12.dp)
                .clip(bar)
                .then(if (track != null) Modifier.background(track) else Modifier.background(c.ink3))
                .border(1.dp, c.line, bar),
        ) {
            if (track == null) Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(12.dp).background(c.accent))
        }
        Box(
            Modifier
                .offset { IntOffset(((width - thumbPx) * value.coerceIn(0f, 1f)).roundToInt(), 0) }
                .size(thumb)
                .clip(CircleShape)
                .background(c.paper)
                .border(3.dp, c.ink2, CircleShape),
        )
    }
}

/** Elegir un color cualquiera: tono, intensidad y claridad, con una muestra de cómo queda. */
@Composable
fun ColorPickerSheet(title: String, initial: Long, onDone: (Long) -> Unit, onDismiss: () -> Unit) {
    val c = LocalMonso.current
    val start = remember { FloatArray(3).also { ColorUtils.colorToHSL(initial.toInt(), it) } }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var saturation by remember { mutableFloatStateOf(start[1]) }
    var lightness by remember { mutableFloatStateOf(start[2]) }
    val color = Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, lightness)))
    SheetScaffold(onDismiss = onDismiss, heightFraction = 0.66f) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            T(title, size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            GlyphButton("x", "Cerrar", onClick = LocalSheetDismiss.current ?: onDismiss)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            val shape = RoundedCornerShape(16.dp)
            Box(
                Modifier.fillMaxWidth().height(70.dp).clip(shape).background(color).border(1.dp, c.line, shape),
                contentAlignment = Alignment.Center,
            ) {
                T("Así queda", size = 15.sp, weight = FontWeight.SemiBold, color = if (color.toArgb().luma() > 0.5f) Color(0xFF171300) else Color.White)
            }
            Spacer(Modifier.height(16.dp))
            Label("Tono")
            MonsoSlider(hue / 360f, { hue = it * 360f }, track = HUE_TRACK)
            Label("Intensidad")
            MonsoSlider(
                saturation,
                { saturation = it },
                track = Brush.horizontalGradient(
                    listOf(Color(ColorUtils.HSLToColor(floatArrayOf(hue, 0f, lightness))), Color(ColorUtils.HSLToColor(floatArrayOf(hue, 1f, lightness)))),
                ),
            )
            Label("Claridad")
            MonsoSlider(
                lightness,
                { lightness = it },
                track = Brush.horizontalGradient(
                    listOf(Color.Black, Color(ColorUtils.HSLToColor(floatArrayOf(hue, saturation, 0.5f))), Color.White),
                ),
            )
            Spacer(Modifier.height(18.dp))
            val button = RoundedCornerShape(26.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(button)
                    .background(c.accent)
                    .clickable { onDone(color.toArgb().toLong() and 0xFFFFFFFFL) },
                contentAlignment = Alignment.Center,
            ) {
                T("Usar este color", size = 16.sp, weight = FontWeight.SemiBold, color = c.onAccent)
            }
        }
    }
}

/** Los estilos de reloj, cada uno con la hora dibujada tal como se verá. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClockPicker(look: LookConfig, onSelect: (String) -> Unit) {
    val c = LocalMonso.current
    val styles = listOf("condensed" to "Condensado", "bold" to "Grueso", "geo" to "Geométrico", "matrix" to "Matricial", "stacked" to "Apilado")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        styles.forEach { (id, name) ->
            val type = remember(id) { typeFor(look.copy(clock = id)) }
            val selected = look.clock == id
            val shape = RoundedCornerShape(14.dp)
            Column(
                Modifier.width(104.dp).clip(RoundedCornerShape(10.dp)).clickable { onSelect(id) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .clip(shape)
                        .border(if (selected) 2.dp else 1.dp, if (selected) c.paper else c.line, shape),
                    contentAlignment = Alignment.Center,
                ) {
                    val style = TextStyle(
                        color = c.paper,
                        fontFamily = type.clock,
                        fontWeight = type.clockWeight,
                        fontSize = (type.clockSize * if (type.stackedClock) 0.3f else 0.4f).sp,
                        lineHeight = (type.clockSize * 0.3f).sp,
                    )
                    if (type.stackedClock) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            BasicText("12", style = style)
                            BasicText("30", style = style.copy(color = c.muted))
                        }
                    } else {
                        BasicText("12:30", style = style)
                    }
                }
                T(
                    name,
                    size = 12.sp,
                    color = if (selected) c.paper else c.muted,
                    weight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
        }
    }
}
