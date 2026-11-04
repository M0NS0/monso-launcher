package com.monso.launcher.wellbeing

import com.monso.launcher.data.config.Goal
import com.monso.launcher.data.config.GoalRoutine
import com.monso.launcher.data.config.GoalsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GoalPlanTest {
    private val monday = LocalDate.of(2026, 11, 2)
    private val saturday = LocalDate.of(2026, 11, 7)
    private val study = GoalRoutine(1L, "Estudiar", GoalPlan.WEEKDAYS)
    private val run = GoalRoutine(2L, "Salir a correr", listOf(6, 7))

    @Test
    fun unDiaNuevo() {
        val friday = GoalsState(
            "2026-11-06",
            listOf(
                Goal(10, "Comprar pan"),
                Goal(11, "Llamar al banco", done = true),
                Goal(-5, "Estudiar", routine = 1L),
            ),
            prompted = true,
        )
        // El sábado: el pendiente de antes se queda, el cumplido y el «Estudiar» de ayer se van, y toca correr.
        val sat = GoalPlan.forDay(friday, listOf(study, run), saturday)
        assertEquals("2026-11-07", sat.day)
        assertEquals(listOf("Salir a correr", "Comprar pan"), sat.items.map { it.text })
        assertEquals(2L, sat.items.first().routine)
        assertFalse(sat.prompted)
        // El lunes toca estudiar (sin repetirlo si ya estaba escrito a mano).
        val mon = GoalPlan.forDay(GoalsState("2026-11-01", listOf(Goal(12, "estudiar"))), listOf(study), monday)
        assertEquals(listOf("estudiar"), mon.items.map { it.text })
        val mon2 = GoalPlan.forDay(GoalsState("2026-11-01", emptyList()), listOf(study, run), monday)
        assertEquals(listOf("Estudiar"), mon2.items.map { it.text })
        // El mismo día no cambia nada (quitar uno de hoy no lo vuelve a poner).
        val same = GoalsState("2026-11-02", emptyList(), prompted = true)
        assertEquals(same, GoalPlan.forDay(same, listOf(study), monday))
    }

    @Test
    fun nuevoObjetivoFijo() {
        val (state, routines) = GoalPlan.addRoutine(GoalsState("2026-11-02", listOf(Goal(1, "Comprar pan"))), emptyList(), "Leer", GoalPlan.EVERY_DAY, monday, 99L)
        assertEquals(1, routines.size)
        assertEquals(listOf("Comprar pan", "Leer"), state.items.map { it.text })
        assertEquals(99L, state.items.last().routine)
        // Si hoy no toca, se guarda para su día y hoy no aparece.
        val (sat, _) = GoalPlan.addRoutine(GoalsState("2026-11-07", emptyList()), emptyList(), "Estudiar", GoalPlan.WEEKDAYS, saturday, 7L)
        assertTrue(sat.items.isEmpty())
        // Si ya estaba hoy (escrito a mano), no se duplica: pasa a ser el fijo.
        val (dup, _) = GoalPlan.addRoutine(GoalsState("2026-11-02", listOf(Goal(3, "Estudiar"))), emptyList(), "Estudiar", GoalPlan.WEEKDAYS, monday, 8L)
        assertEquals(1, dup.items.size)
        assertEquals(8L, dup.items.single().routine)
    }

    @Test
    fun comoSeDice() {
        assertEquals("cada día", GoalPlan.describe(GoalPlan.EVERY_DAY))
        assertEquals("de lunes a viernes", GoalPlan.describe(listOf(5, 4, 3, 2, 1)))
        assertEquals("los fines de semana", GoalPlan.describe(listOf(6, 7)))
        assertEquals("los lunes y jueves", GoalPlan.describe(listOf(1, 4)))
        assertEquals("los lunes, miércoles y viernes", GoalPlan.describe(listOf(1, 3, 5)))
        assertEquals("los domingos", GoalPlan.describe(listOf(7)))
    }

    @Test
    fun cuandoLoDiceAlEscribirlo() {
        assertEquals("Estudiar" to GoalPlan.WEEKDAYS, GoalPlan.parseRepeat("estudiar todos los días de entre semana"))
        assertEquals("Estudiar" to GoalPlan.WEEKDAYS, GoalPlan.parseRepeat("Estudiar entre semana"))
        assertEquals("Estudiar" to GoalPlan.WEEKDAYS, GoalPlan.parseRepeat("estudiar de lunes a viernes"))
        assertEquals("Leer 20 páginas" to GoalPlan.EVERY_DAY, GoalPlan.parseRepeat("leer 20 páginas todos los días"))
        assertEquals("Leer" to GoalPlan.EVERY_DAY, GoalPlan.parseRepeat("leer cada día"))
        assertEquals("Salir a correr" to GoalPlan.WEEKEND, GoalPlan.parseRepeat("salir a correr los fines de semana"))
        assertEquals("Ir al gimnasio" to listOf(1, 4), GoalPlan.parseRepeat("ir al gimnasio los lunes y jueves"))
        assertEquals("Llamar a mamá" to listOf(7), GoalPlan.parseRepeat("llamar a mamá los domingos"))
        assertEquals("Ir a natación" to listOf(1, 3, 5), GoalPlan.parseRepeat("ir a natación los lunes, miércoles y viernes"))
        assertEquals("Comprar pan" to null, GoalPlan.parseRepeat("comprar pan"))
        assertNull(GoalPlan.parseRepeat("terminar el informe del lunes").second)
        assertNull(GoalPlan.parseRepeat("todos los días").second)
    }
}
