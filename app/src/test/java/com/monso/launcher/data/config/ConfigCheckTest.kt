package com.monso.launcher.data.config

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigCheckTest {
    private val json = Json { encodeDefaults = true }

    @Test
    fun loNormalNoCambia() {
        val c = LauncherConfig()
        assertEquals(c, ConfigCheck.sanitize(c))
    }

    @Test
    fun espacioActivoFueraDeRango() {
        val c = ConfigCheck.sanitize(LauncherConfig(activeSpace = 7, spaceBeforeFocus = -2))
        assertEquals(2, c.activeSpace)
        assertEquals(0, c.spaceBeforeFocus)
    }

    @Test
    fun sinEspaciosVuelvenLosDeSerie() {
        val c = ConfigCheck.sanitize(LauncherConfig(spaces = emptyList(), activeSpace = 1))
        assertEquals(listOf("personal", "trabajo", "foco"), c.spaces.map { it.id })
        assertEquals(1, c.activeSpace)
    }

    @Test
    fun favoritasRepetidasYValoresImposibles() {
        val c = ConfigCheck.sanitize(
            LauncherConfig(
                spaces = listOf(SpaceConfig("personal", "", favorites = listOf("a", "b", "a", ""), notifications = "raro")),
                home = HomeConfig(favoritesCount = 40),
                look = LookConfig(textScale = Float.NaN, wallpaperDim = 3f, alphabetSide = "arriba"),
                wellbeing = WellbeingConfig(nightMinutes = 5000, focusMinutes = 0, reminderHours = listOf(18, 25, 13, 18)),
                limits = mapOf("x" to 0, "y" to 9000),
                routines = listOf(GoalRoutine(1, "Estudiar", listOf(9, 1, 1, 3)), GoalRoutine(2, "Nada", listOf(8))),
            ),
        )
        assertEquals(listOf("a", "b"), c.spaces[0].favorites)
        assertEquals("Personal", c.spaces[0].name)
        assertEquals("all", c.spaces[0].notifications)
        assertEquals(14, c.home.favoritesCount)
        assertEquals(1f, c.look.textScale)
        assertEquals(0.9f, c.look.wallpaperDim)
        assertEquals("right", c.look.alphabetSide)
        assertEquals(24 * 60 - 1, c.wellbeing.nightMinutes)
        assertEquals(5, c.wellbeing.focusMinutes)
        assertEquals(listOf(13, 18), c.wellbeing.reminderHours)
        assertEquals(mapOf("y" to 600), c.limits)
        assertEquals(listOf(GoalRoutine(1, "Estudiar", listOf(1, 3))), c.routines)
    }

    @Test
    fun soloSeRestauranCopiasDeMonso() {
        assertTrue(ConfigCheck.looksLikeConfig(json.encodeToString(LauncherConfig.serializer(), LauncherConfig())))
        assertFalse(ConfigCheck.looksLikeConfig("{}"))
        assertFalse(ConfigCheck.looksLikeConfig("""{"nombre": "otra app", "version": 3}"""))
        assertFalse(ConfigCheck.looksLikeConfig("[1, 2, 3]"))
        assertFalse(ConfigCheck.looksLikeConfig("no es json"))
    }
}
