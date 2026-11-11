package com.monso.launcher.data.config

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Revisa una configuración que llega de un archivo (la guardada, una antigua o una copia restaurada): arregla los
 * valores imposibles sin tocar lo demás, para que un número fuera de rango no deje el inicio en blanco o haga fallar
 * a Monso.
 */
object ConfigCheck {
    private val json = Json { ignoreUnknownKeys = true }

    /** Claves que siempre lleva una copia de Monso (se guardan todas, también las que valen lo de serie). */
    private val KNOWN = setOf("spaces", "look", "home", "gestures", "onboardingDone")

    fun sanitize(c: LauncherConfig): LauncherConfig {
        val spaces = c.spaces
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
            .map { s ->
                s.copy(
                    name = s.name.ifBlank { s.id.replaceFirstChar { it.uppercase() } },
                    favorites = s.favorites.filter { it.isNotBlank() }.distinct(),
                    notifications = if (s.notifications in setOf("all", "own", "none")) s.notifications else "all",
                    widgets = s.widgets.distinct(),
                )
            }
            .ifEmpty { defaultSpaces() }
        val look = c.look.copy(
            textScale = c.look.textScale.takeIf { it.isFinite() }?.coerceIn(0.85f, 1.25f) ?: 1f,
            wallpaperDim = c.look.wallpaperDim.takeIf { it.isFinite() }?.coerceIn(0f, 0.9f) ?: 0.45f,
            alphabetSide = if (c.look.alphabetSide == "left") "left" else "right",
        )
        val wellbeing = c.wellbeing.copy(
            nightMinutes = c.wellbeing.nightMinutes.coerceIn(0, 24 * 60 - 1),
            focusMinutes = c.wellbeing.focusMinutes.coerceIn(5, 12 * 60),
            reminderHours = c.wellbeing.reminderHours.filter { it in 0..23 }.distinct().sorted(),
        )
        return c.copy(
            spaces = spaces,
            activeSpace = c.activeSpace.coerceIn(0, spaces.lastIndex),
            spaceBeforeFocus = c.spaceBeforeFocus.coerceIn(0, spaces.lastIndex),
            look = look,
            home = c.home.copy(favoritesCount = c.home.favoritesCount.coerceIn(4, 14)),
            wellbeing = wellbeing,
            hidden = c.hidden.distinct(),
            limits = c.limits.filterValues { it > 0 }.mapValues { it.value.coerceIn(5, 600) },
            routines = c.routines
                .map { r -> r.copy(days = r.days.filter { it in 1..7 }.distinct().sorted()) }
                .filter { it.days.isNotEmpty() && it.text.isNotBlank() },
            widgetHeights = c.widgetHeights.filterValues { it > 0 },
        )
    }

    /**
     * Si un texto es una copia de la configuración de Monso. Antes valía cualquier JSON: «{}» (o la copia de otra
     * app) se aceptaba y dejaba todo como recién instalado.
     */
    fun looksLikeConfig(text: String): Boolean {
        val root: JsonObject = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return false
        return root.keys.count { it in KNOWN } >= 2
    }
}
