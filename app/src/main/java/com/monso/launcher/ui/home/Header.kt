package com.monso.launcher.ui.home

import android.os.SystemClock
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.delay
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monso.launcher.data.apps.AppEntry
import com.monso.launcher.data.calendar.CalEvent
import com.monso.launcher.data.calendar.EventWhen
import com.monso.launcher.data.config.Goal
import com.monso.launcher.data.media.NowPlaying
import com.monso.launcher.data.notifications.NotifItem
import com.monso.launcher.ui.theme.StitchChip
import com.monso.launcher.data.weather.WeatherNow
import com.monso.launcher.data.weather.weatherGlyph
import com.monso.launcher.data.weather.weatherLabel
import com.monso.launcher.ui.theme.Glyph
import com.monso.launcher.ui.theme.GlyphButton
import com.monso.launcher.ui.theme.Glyphs
import com.monso.launcher.ui.theme.Label
import com.monso.launcher.ui.theme.LocalMonso
import com.monso.launcher.ui.theme.LocalMonsoType
import com.monso.launcher.ui.theme.Pill
import com.monso.launcher.ui.theme.T
import com.monso.launcher.wellbeing.DayUsage
import com.monso.launcher.wellbeing.formatMinutes
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val spanish: Locale = Locale.forLanguageTag("es-ES")

/** Barra superior: Personalizar a la izquierda y el selector de espacio a la derecha. */
@Composable
fun TopBar(
    spaceName: String,
    spaceCount: Int,
    activeIndex: Int,
    focusMinutesLeft: Int?,
    onCustomize: () -> Unit,
    onSpace: () -> Unit,
) {
    val c = LocalMonso.current
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphButton("sliders", "Personalizar", onClick = onCustomize)
        Spacer(Modifier.weight(1f))
        val shape = RoundedCornerShape(50)
        Row(
            Modifier
                .clip(shape)
                .border(1.dp, c.line, shape)
                .clickable(onClick = onSpace)
                .padding(start = 12.dp, end = 11.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(if (focusMinutesLeft != null) "$spaceName · $focusMinutesLeft min" else spaceName, color = c.paper)
            Spacer(Modifier.width(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(spaceCount) { i ->
                    Box(Modifier.size(5.dp).clip(CircleShape).background(if (i == activeIndex) c.accent else c.line))
                }
            }
        }
    }
}

@Composable
fun ClockBlock(
    now: Long,
    use24h: Boolean,
    weather: WeatherNow?,
    showWeather: Boolean,
    onClock: () -> Unit,
    onWeather: () -> Unit,
) {
    val c = LocalMonso.current
    val t = LocalMonsoType.current
    val time = remember(now) { LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault()) }
    val hour = if (use24h) "%02d".format(time.hour) else (if (time.hour % 12 == 0) 12 else time.hour % 12).toString()
    val minute = "%02d".format(time.minute)
    val day = time.format(DateTimeFormatter.ofPattern("EEEE", spanish)).replaceFirstChar { it.titlecase(spanish) }
    val date = time.format(DateTimeFormatter.ofPattern("d MMM", spanish)).replace(".", "")
    val clockStyle = TextStyle(
        color = c.paper,
        fontFamily = t.clock,
        fontWeight = t.clockWeight,
        fontSize = t.clockSize.sp,
        lineHeight = (t.clockSize * 0.92f).sp,
    )
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
        Box(
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClock,
            ),
        ) {
            if (t.stackedClock) {
                Column {
                    BasicText(hour, style = clockStyle)
                    BasicText(minute, style = clockStyle.copy(color = c.muted))
                }
            } else {
                BasicText(
                    buildAnnotatedString {
                        append(hour)
                        withStyle(SpanStyle(color = c.accent)) { append(":") }
                        append(minute)
                        // Con el reloj de 12 horas, «a. m.» o «p. m.» en pequeño (antes no se sabía si eran las 8 de la
                        // mañana o de la tarde).
                        if (!use24h) {
                            withStyle(SpanStyle(color = c.muted, fontSize = (t.clockSize * 0.2f).sp, fontFamily = t.ui, fontWeight = FontWeight.Medium)) {
                                append(if (time.hour < 12) " a. m." else " p. m.")
                            }
                        }
                    },
                    style = clockStyle,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 10.dp)) {
            T(day, size = 15.sp, weight = FontWeight.SemiBold, maxLines = 1)
            T(date, size = 14.sp, color = c.muted, maxLines = 1)
            if (showWeather && weather != null) {
                Row(
                    Modifier
                        .padding(top = 2.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onWeather,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(Glyphs.get(weatherGlyph(weather.code, weather.isDay)), c.muted, 16.dp)
                    Spacer(Modifier.width(5.dp))
                    T("${weather.temp}°", size = 14.sp, weight = FontWeight.SemiBold)
                    T("  ${weather.max}° / ${weather.min}°", size = 13.sp, color = c.muted, maxLines = 1)
                }
            }
        }
    }
}

fun weatherDescription(weather: WeatherNow): String = weatherLabel(weather.code)

@Composable
fun EventRow(event: CalEvent, now: Long, onClick: () -> Unit) {
    val c = LocalMonso.current
    val start = LocalDateTime.ofInstant(Instant.ofEpochMilli(event.begin), ZoneId.systemDefault())
    val relative = EventWhen.relative(event.begin, event.end, now)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(Glyphs.get("calendar"), c.muted, 16.dp)
        Spacer(Modifier.width(8.dp))
        T("%02d:%02d".format(start.hour, start.minute), size = 14.sp, weight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        T(event.title, size = 14.sp, color = c.muted, maxLines = 1, modifier = Modifier.weight(1f))
        if (relative.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            T(relative, size = 13.sp, color = if (event.begin - now < 60 * 60_000L) c.accent else c.muted, maxLines = 1)
        }
    }
}

/** Lo que suena ahora, con controles. Solo aparece cuando hay música. */
@Composable
fun MusicCard(now: NowPlaying, onOpen: () -> Unit, onPrevious: () -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit) {
    val c = LocalMonso.current
    val shape = RoundedCornerShape(16.dp)
    // Por dónde va la canción: una línea fina abajo que avanza cada segundo mientras suena (y se para con Monso oculto).
    val progress by produceState(now.progressAt(SystemClock.elapsedRealtime()), now) {
        while (true) {
            value = now.progressAt(SystemClock.elapsedRealtime())
            if (!now.playing || value == null) break
            delay(1_000L)
            withFrameNanos { }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clip(shape)
            .drawBehind {
                val p = progress ?: return@drawBehind
                val h = 2.dp.toPx()
                drawRect(c.line, topLeft = Offset(0f, size.height - h), size = Size(size.width, h))
                drawRect(c.accent, topLeft = Offset(0f, size.height - h), size = Size(size.width * p, h))
            }
            .border(1.dp, c.line, shape)
            .clickable(onClick = onOpen)
            .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val art = now.art
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(c.ink3),
            contentAlignment = Alignment.Center,
        ) {
            if (art != null) {
                Image(art.asImageBitmap(), contentDescription = null, modifier = Modifier.size(34.dp), contentScale = ContentScale.Crop)
            } else {
                Glyph(Glyphs.get("music"), c.accent, 16.dp)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            T(now.title, size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1)
            if (now.artist.isNotBlank()) T(now.artist, size = 12.sp, color = c.muted, maxLines = 1)
        }
        GlyphButton("prev", "Anterior", size = 36.dp, tint = c.paper, onClick = onPrevious)
        GlyphButton(if (now.playing) "pause" else "play", if (now.playing) "Pausar" else "Reproducir", size = 36.dp, tint = c.paper, onClick = onPlayPause)
        GlyphButton("next", "Siguiente", size = 36.dp, tint = c.paper, onClick = onNext)
    }
}

/**
 * Objetivos del día en la cabecera: tocar para marcar, mantener para quitarlo o hacer que se repita, + para añadir uno
 * (en una tarjeta con el teclado ya abierto).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalsRow(goals: List<Goal>, onToggle: (Goal) -> Unit, onHold: (Goal) -> Unit, onAdd: () -> Unit) {
    val c = LocalMonso.current
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) {
            Label(if (goals.isEmpty()) "Objetivos" else "Objetivos ${goals.count { it.done }}/${goals.size}")
        }
        goals.forEach { goal ->
            StitchChip(goal.text, goal.done, onClick = { onToggle(goal) }, onLongClick = { onHold(goal) }, repeats = goal.routine != null)
        }
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .border(1.dp, c.line, CircleShape)
                .clickable(onClick = onAdd)
                .semantics { contentDescription = "Añadir un objetivo" },
            contentAlignment = Alignment.Center,
        ) {
            Glyph(Glyphs.get("plus"), c.muted, 14.dp)
        }
    }
}

/** Tiempo de pantalla de hoy en una línea (bienestar digital); tocarla abre el detalle en Bienestar. */
@Composable
fun UsageRow(usage: DayUsage?, hasAccess: Boolean, appLabel: (String) -> String, onClick: () -> Unit) {
    val c = LocalMonso.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(Glyphs.get("hourglass"), c.muted, 16.dp)
        Spacer(Modifier.width(8.dp))
        when {
            !hasAccess -> T("Tiempo de pantalla: toca para activarlo", size = 14.sp, color = c.muted, maxLines = 1)
            usage == null -> T("Tiempo de pantalla…", size = 14.sp, color = c.muted, maxLines = 1)
            else -> {
                T("${formatMinutes(usage.totalMinutes)} hoy", size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1)
                T("  ·  ${usage.unlocks} desbloqueos", size = 13.sp, color = c.muted, maxLines = 1)
                Spacer(Modifier.weight(1f))
                usage.apps.firstOrNull { it.minutes > 0 }?.let { top ->
                    T(
                        "${appLabel(top.packageName)} ${formatMinutes(top.minutes)}",
                        size = 13.sp,
                        color = c.muted,
                        maxLines = 1,
                        modifier = Modifier.widthIn(max = 150.dp).padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

/** Resumen de avisos: lo importante primero; el resto solo suma. */
@Composable
fun SummaryCard(
    connected: Boolean,
    focusActive: Boolean,
    important: List<NotifItem>,
    otherCount: Int,
    aiSummary: String?,
    appLabel: (NotifItem) -> String,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpen: (NotifItem) -> Unit,
    onClearAll: () -> Unit,
    onEnableAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalMonso.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, c.line, shape)
            .clickable(onClick = if (connected) onToggle else onEnableAccess)
            .padding(horizontal = 13.dp, vertical = 11.dp),
    ) {
        when {
            !connected -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(Glyphs.get("spark"), c.accent, 14.dp)
                    Spacer(Modifier.width(8.dp))
                    Label("Avisos")
                }
                T("Activa el acceso a notificaciones para ver aquí lo importante.", size = 14.sp, color = c.muted, modifier = Modifier.padding(top = 6.dp))
            }
            focusActive -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(Glyphs.get("moon"), c.muted, 14.dp)
                    Spacer(Modifier.width(8.dp))
                    Label("Avisos en pausa")
                }
                T("${important.size + otherCount} avisos esperando. Te los enseño al terminar.", size = 14.sp, color = c.muted, modifier = Modifier.padding(top = 6.dp))
            }
            important.isEmpty() && otherCount == 0 -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(Glyphs.get("spark"), c.accent, 14.dp)
                    Spacer(Modifier.width(8.dp))
                    Label("Avisos")
                }
                T("Nada pendiente. Estás al día.", size = 14.sp, color = c.muted, modifier = Modifier.padding(top = 6.dp))
            }
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(Glyphs.get("spark"), c.accent, 14.dp)
                    Spacer(Modifier.width(8.dp))
                    val head = if (aiSummary != null) "Resumen" else "Avisos"
                    Label(if (important.isEmpty()) head else "$head · ${important.size} importante" + if (important.size == 1) "" else "s")
                    Spacer(Modifier.weight(1f))
                    T(if (expanded) "Menos" else "Ver todo", size = 13.sp)
                }
                if (!expanded) {
                    val line = aiSummary ?: important.take(2).joinToString("  ·  ") { "${it.title}: ${it.text}" }
                        .ifEmpty { "$otherCount avisos sin importancia" }
                    T(line, size = 14.sp, maxLines = 2, modifier = Modifier.padding(top = 6.dp))
                } else {
                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (aiSummary != null) T(aiSummary, size = 14.sp, color = c.paper)
                        important.take(6).forEach { n ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpen(n) }
                                    .padding(vertical = 2.dp),
                            ) {
                                T(appLabel(n), size = 12.sp, color = c.muted, maxLines = 1, modifier = Modifier.width(76.dp))
                                T("${n.title}: ${n.text}", size = 14.sp, maxLines = 2, modifier = Modifier.weight(1f))
                            }
                        }
                        if (otherCount > 0) T("Y $otherCount avisos más sin importancia.", size = 13.sp, color = c.muted)
                        Row(Modifier.padding(top = 2.dp)) {
                            Pill("Marcar todo como leído", glyph = "check", onClick = onClearAll)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SuggestionsRow(apps: List<AppEntry>, label: (AppEntry) -> String, iconStyle: (AppEntry) -> String, onLaunch: (AppEntry) -> Unit) {
    if (apps.isEmpty()) return
    val c = LocalMonso.current
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(Glyphs.get("spark"), c.accent, 12.dp)
        Spacer(Modifier.width(5.dp))
        Label("Ahora")
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            apps.forEach { app ->
                val shape = RoundedCornerShape(50)
                Row(
                    Modifier
                        .clip(shape)
                        .border(1.dp, c.line, shape)
                        .clickable { onLaunch(app) }
                        .padding(start = 4.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val style = iconStyle(app)
                    if (style != "none") {
                        AppIcon(app, style, 22.dp, label = label(app))
                        Spacer(Modifier.width(6.dp))
                    }
                    T(label(app), size = 13.sp, maxLines = 1)
                }
            }
        }
    }
}
