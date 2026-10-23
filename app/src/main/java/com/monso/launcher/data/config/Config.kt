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
)

@Serializable
data class SpaceConfig(
    val id: String,
    val name: String,
    val favorites: List<String> = emptyList(),
    /** all, own o none */
    val notifications: String = "all",
    val focus: Boolean = false,
)

fun defaultSpaces(): List<SpaceConfig> = listOf(
    SpaceConfig("personal", "Personal", notifications = "all"),
    SpaceConfig("trabajo", "Trabajo", notifications = "own"),
    SpaceConfig("foco", "Concentración", notifications = "none", focus = true),
)

@Serializable
data class GoalsState(val day: String = "", val items: List<Goal> = emptyList())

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
