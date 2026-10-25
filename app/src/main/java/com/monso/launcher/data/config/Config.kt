package com.monso.launcher.data.config

import kotlinx.serialization.Serializable

/** Toda la configuración del launcher, guardada como JSON. */
@Serializable
data class LauncherConfig(
    val version: Int = 1,
    val onboardingDone: Boolean = false,
    val look: LookConfig = LookConfig(),
    val home: HomeConfig = HomeConfig(),
    val gestures: GestureConfig = GestureConfig(),
    val spaces: List<SpaceConfig> = defaultSpaces(),
    val activeSpace: Int = 0,
    val focusUntil: Long = 0L,
    val hidden: List<String> = emptyList(),
    val renamed: Map<String, String> = emptyMap(),
    /** Estilo de icono por app: original, mono, letter, dot. */
    val iconOverrides: Map<String, String> = emptyMap(),
    val goals: GoalsState = GoalsState(),
    val weather: WeatherConfig = WeatherConfig(),
    /** Aperturas por app en seis franjas de cuatro horas, para las sugerencias. */
    val launchStats: Map<String, List<Int>> = emptyMap(),
    val ai: AiConfig = AiConfig(),
    val wellbeing: WellbeingConfig = WellbeingConfig(),
    /** Minutos al día por paquete; al pasarlos, Monso avisa. */
    val limits: Map<String, Int> = emptyMap(),
    /** Espacio al que volver cuando termina la concentración. */
    val spaceBeforeFocus: Int = 0,
    /** Altura elegida para cada widget, en dp. */
    val widgetHeights: Map<Int, Int> = emptyMap(),
)

@Serializable
data class AiConfig(
    /** none, local (en el móvil, gratis), anthropic o gemini */
    val provider: String = "none",
    val anthropicModel: String = "claude-haiku-5-5",
    val anthropicAgentModel: String = "claude-sonnet-5-5",
    val geminiModel: String = "gemini-3.6-flash",
    val geminiAgentModel: String = "gemini-3.8-flash",
    /** voice (solo si le hablo), always o never */
    val speak: String = "voice",
    /** Resumen de avisos con IA en el inicio */
    val summary: Boolean = true,
    /** Enviar capturas de pantalla cuando Monso usa otras apps */
    val screenshots: Boolean = true,
    /** Apps que Monso nunca lee ni toca, además de los bancos y pagos que detecta solo. */
    val protectedApps: List<String> = emptyList(),
    /** Abrir Monso diciendo «Oye Monso» (reconocimiento dentro del móvil). */
    val wakeWord: Boolean = false,
    /** Seguir escuchando con la pantalla apagada (gasta más batería). */
    val wakeScreenOff: Boolean = false,
    /** Cómo suena «Oye Monso» con tu voz, aprendido al enseñárselo (huellas fonéticas). */
    val wakeLearned: List<String> = emptyList(),
    /** Al oír «Oye Monso» encima de otra app, contestar en una burbuja sin taparla (en vez de abrir Monso). */
    val wakeBubble: Boolean = true,
    /** Conversación seguida: tras contestar por voz, vuelve a escuchar hasta que le das las gracias o callas. */
    val conversation: Boolean = true,
    /** Escucha continua en la conversación: el micrófono no se cierra entre frases y se le puede interrumpir. */
    val liveListening: Boolean = true,
    /** Descargar el cerebro del móvil también con datos móviles (si no, solo con wifi). */
    val brainMobileData: Boolean = false,
    /**
     * Tener el cerebro del móvil siempre listo: se carga al abrir Monso y se queda en la memoria media hora (contesta
     * antes). Si no, se carga solo cuando hace falta y se libera al poco de terminar, para que el móvil vaya fluido.
     */
    val brainKeep: Boolean = false,
)

@Serializable
data class WellbeingConfig(
    /** Preguntar los objetivos con el primer desbloqueo del día */
    val morningPrompt: Boolean = true,
    /** Recordar los objetivos pendientes a estas horas */
    val reminderHours: List<Int> = listOf(13, 18),
    val reminders: Boolean = true,
    val nightSummary: Boolean = true,
    val focusMinutes: Int = 60,
    /** Activar No molestar del sistema durante la concentración */
    val focusDnd: Boolean = true,
    /** Recordar un objetivo pendiente tras un rato en apps de ocio */
    val leisureNudge: Boolean = true,
    val leisureApps: List<String> = listOf(
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.google.android.youtube",
        "com.netflix.mediaclient",
        "com.twitter.android",
        "com.facebook.katana",
        "com.reddit.frontpage",
        "tv.twitch.android.app",
    ),
)

@Serializable
data class LookConfig(
    /** warm, amoled, graphite, leather o wallpaper */
    val background: String = "warm",
    val accent: Long = 0xFFE9C857,
    /** hanken, figtree, atkinson, sora o system */
    val font: String = "hanken",
    /** condensed, bold, geo, matrix o stacked */
    val clock: String = "condensed",
    /** mono, original, dot o none */
    val icons: String = "mono",
    /** Paquete del pack de iconos de terceros (solo con el estilo «original»); vacío = ninguno. */
    val iconPack: String = "",
    val textScale: Float = 1f,
    /** compact, normal o airy */
    val density: String = "normal",
    /** right o left */
    val alphabetSide: String = "right",
    val haptics: Boolean = true,
)

@Serializable
data class HomeConfig(
    val showEvent: Boolean = true,
    val showWeather: Boolean = true,
    val showMusic: Boolean = true,
    val showGoals: Boolean = true,
    val showSummary: Boolean = true,
    val showSuggestions: Boolean = true,
    val favoritesCount: Int = 7,
    val clock24h: Boolean = true,
)

@Serializable
data class GestureConfig(
    /** shade, monso o none */
    val swipeDown: String = "shade",
    /** camera, dialer, monso, none o app:<clave> */
    val swipeLeft: String = "camera",
    val swipeRight: String = "dialer",
    /** Doble toque en un hueco del inicio: lock (bloquear pantalla), monso o none */
    val doubleTap: String = "none",
)

@Serializable
data class SpaceConfig(
    val id: String,
    val name: String,
    val favorites: List<String> = emptyList(),
    /** all, own o none */
    val notifications: String = "all",
    val focus: Boolean = false,
    /** Widgets de otras apps puestos en este espacio (ids del sistema). */
    val widgets: List<Int> = emptyList(),
)

fun defaultSpaces(): List<SpaceConfig> = listOf(
    SpaceConfig("personal", "Personal", notifications = "all"),
    SpaceConfig("trabajo", "Trabajo", notifications = "own"),
    SpaceConfig("foco", "Concentración", notifications = "none", focus = true),
)

@Serializable
data class GoalsState(
    val day: String = "",
    val items: List<Goal> = emptyList(),
    /** Ya se ha preguntado por los objetivos de hoy */
    val prompted: Boolean = false,
)

@Serializable
data class Goal(val id: Long, val text: String, val done: Boolean = false)

@Serializable
data class WeatherConfig(
    /** location, city u off */
    val mode: String = "location",
    val city: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
)
