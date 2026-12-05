package com.sensitivemobility.sensidive

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpeedBarsTest {
    private val metric = Units(UnitSystem.METRIC)
    private val imperial = Units(UnitSystem.IMPERIAL)

    @Test fun `echelle metrique et imperiale`() {
        assertEquals(30, speedAxisMax(false))
        assertEquals(100, speedAxisMax(true))
        assertEquals(listOf(-20, -10, 0, 10, 20), speedAxisTicks(false))
        assertEquals(listOf(-75, -50, -25, 0, 25, 50, 75), speedAxisTicks(true))
    }

    @Test fun `la barre est coupee aux bornes`() {
        assertEquals(0.5f, speedHeight(15.0, metric))
        assertEquals(-0.5f, speedHeight(-15.0, metric))
        assertEquals(1f, speedHeight(60.0, metric))
        assertEquals(-1f, speedHeight(-60.0, metric))
        // 15 m/min font 49,2 ft/min.
        assertEquals(0.492f, speedHeight(15.0, imperial), 0.001f)
        assertEquals(1f, speedHeight(31.0, imperial))
    }

    @Test fun `couleurs de la descente puis de la remontee selon les seuils`() {
        val scale = AscentScale()
        assertEquals(SpeedDescentColor, scale.speedBarColor(-25.0))
        assertEquals(SpeedCalmColor, scale.speedBarColor(10.0))
        assertEquals(scale.colorFor(12.0), scale.speedBarColor(12.0))
        assertEquals(scale.colorFor(25.0), scale.speedBarColor(25.0))
        assertEquals(SpeedCalmColor, AscentScale(levels = emptyList()).speedBarColor(25.0))
    }

    @Test fun `une barre par intervalle, avec un jour quand elles sont larges`() {
        val bars = speedBars(listOf(0.0, -12.0, 0.0, 6.0), viewStart = 0f, viewSpan = 3f, left = 10f, width = 30f, gap = 2f)
        // L'intervalle à vitesse nulle ne dessine rien.
        assertEquals(listOf(SpeedBar(11f, 8f, -12.0), SpeedBar(31f, 8f, 6.0)), bars)
    }

    @Test fun `des barres voisines etroites se touchent sans se recouvrir`() {
        val bars = speedBars(List(101) { 5.0 }, viewStart = 0f, viewSpan = 100f, left = 0.25f, width = 150f, gap = 3f)
        assertEquals(100, bars.size)
        bars.zipWithNext().forEach { (a, b) -> assertEquals(b.x, a.x + a.width) }
        assertTrue(bars.all { it.width >= 1f })
    }

    @Test fun `plusieurs intervalles par pixel, les extremes sont gardes`() {
        val rates = listOf(0.0, 4.0, -9.0, 18.0, -2.0, 1.0, 2.0, 3.0, 7.0)
        val bars = speedBars(rates, viewStart = 0f, viewSpan = 8f, left = 0f, width = 2f, gap = 1f)
        assertEquals(
            listOf(SpeedBar(0f, 1f, 18.0), SpeedBar(0f, 1f, -9.0), SpeedBar(1f, 1f, 7.0)),
            bars,
        )
    }

    @Test fun `longue plongee, au plus deux barres par pixel`() {
        // Trois heures à un point toutes les 2 s.
        val rates = List(5401) { if (it % 2 == 0) 6.0 else -6.0 }
        val bars = speedBars(rates, viewStart = 0f, viewSpan = 5400f, left = 89.25f, width = 900f, gap = 2.6f)
        assertTrue(bars.size in 1800..1802, "${bars.size} barres")
        assertTrue(bars.all { it.width == 1f })
    }

    @Test fun `en zoomant, seuls les intervalles visibles sont rendus`() {
        val rates = List(101) { it.toDouble() }
        val bars = speedBars(rates, viewStart = 10.5f, viewSpan = 4f, left = 0f, width = 400f, gap = 1f)
        assertEquals(listOf(11.0, 12.0, 13.0, 14.0, 15.0), bars.map { it.rate })
    }

    @Test fun `courbe trop courte`() {
        assertEquals(emptyList(), speedBars(listOf(0.0), 0f, 1f, 0f, 100f, 1f))
    }
}
