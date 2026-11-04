package com.monso.launcher.ui.theme

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun T(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 15.sp,
    color: Color = Color.Unspecified,
    weight: FontWeight = FontWeight.Normal,
    family: FontFamily? = null,
    maxLines: Int = Int.MAX_VALUE,
    spacing: TextUnit = TextUnit.Unspecified,
    align: TextAlign = TextAlign.Start,
    lineHeight: TextUnit = TextUnit.Unspecified,
    scale: Boolean = true,
) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = if (color == Color.Unspecified) c.paper else color,
            fontSize = if (scale) size * t.scale else size,
            fontWeight = weight,
            fontFamily = family ?: t.ui,
            letterSpacing = spacing,
            textAlign = align,
            lineHeight = lineHeight,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Etiqueta en letra matricial, al estilo Nothing. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val c = LocalMonso.current
    T(
        text = text.uppercase(),
        modifier = modifier,
        size = 12.sp,
        color = if (color == Color.Unspecified) c.muted else color,
        family = LocalMonsoType.current.dot,
        weight = FontWeight.Bold,
        spacing = 0.8.sp,
        maxLines = 1,
        scale = false,
    )
}

@Composable
fun Glyph(vector: ImageVector, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = rememberVectorPainter(vector),
        contentDescription = null,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
fun GlyphButton(
    glyph: String,
    description: String,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    size: Dp = 40.dp,
    onClick: () -> Unit,
) {
    val c = LocalMonso.current
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Glyph(Glyphs.get(glyph), if (tint == Color.Unspecified) c.muted else tint, 20.dp)
    }
}

/** Botón con forma de píldora y contorno. */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    accent: Boolean = false,
    glyph: String? = null,
    onClick: () -> Unit,
) {
    val c = LocalMonso.current
    val shape = RoundedCornerShape(50)
    val base = modifier.clip(shape)
    val styled = if (selected) base.background(c.accent) else base.border(1.dp, if (accent) c.accent else c.line, shape)
    Row(
        styled.clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = when {
            selected -> c.onAccent
            accent -> c.accent
            else -> c.paper
        }
        if (glyph != null) {
            Glyph(Glyphs.get(glyph), color, 15.dp)
            Spacer(Modifier.width(6.dp))
        }
        T(text, size = 13.sp, color = color, weight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

/** Opciones de las que solo puede elegirse una. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <V> Choice(options: List<Pair<V, String>>, selected: V, onSelect: (V) -> Unit) {
    FlowRow(
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        for ((value, label) in options) {
            Pill(label, selected = value == selected) { onSelect(value) }
        }
    }
}

@Composable
fun ToggleRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    val c = LocalMonso.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            T(title, size = 15.sp)
            if (subtitle != null) T(subtitle, size = 12.sp, color = c.muted)
        }
        Box(
            Modifier
                .size(width = 42.dp, height = 24.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (checked) c.accent else Color.Transparent)
                .border(1.dp, if (checked) c.accent else c.line, RoundedCornerShape(12.dp))
                .padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(18.dp).clip(CircleShape).background(if (checked) c.onAccent else c.muted))
        }
    }
}

@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    val c = LocalMonso.current
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Label(title)
        Spacer(Modifier.height(10.dp))
        content()
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(1.dp).background(c.line))
    }
}

/** Píldora con borde discontinuo, como una costura: para objetivos pendientes. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StitchChip(text: String, done: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, repeats: Boolean = false) {
    val c = LocalMonso.current
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .clip(shape)
            .then(if (done) Modifier.background(c.ink3) else Modifier)
            .drawBehind {
                if (!done) {
                    drawRoundRect(
                        color = c.accent.copy(alpha = 0.6f),
                        cornerRadius = CornerRadius(size.height / 2, size.height / 2),
                        style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f))),
                    )
                }
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(11.dp)
                .clip(CircleShape)
                .then(if (done) Modifier.background(c.accent) else Modifier.border(1.5.dp, c.accent, CircleShape)),
        )
        Spacer(Modifier.width(7.dp))
        T(text, size = 13.sp, color = if (done) c.muted else c.paper, maxLines = 1)
        if (repeats) {
            Spacer(Modifier.width(5.dp))
            Glyph(Glyphs.get("repeat"), c.muted, 12.dp)
        }
    }
}
