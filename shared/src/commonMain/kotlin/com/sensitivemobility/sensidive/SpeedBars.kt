package com.sensitivemobility.sensidive

import androidx.compose.ui.graphics.Color
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

// L'histogramme de la vitesse verticale au fond de la courbe détaillée : une ligne zéro au milieu, les barres vers le haut à la
// remontée et vers le bas à la descente. Mêmes bornes et mêmes couleurs que sur Sensidive.com.

/** La descente. */
internal val SpeedDescentColor = Color(0xFF5B7FD1)

/** La remontée sous le premier seuil réglé ; au-delà, la barre prend la couleur du seuil. */
internal val SpeedCalmColor = Color(0xFF7C93A6)

/** Bornes de l'échelle, dans l'unité affichée : de −30 à +30 m/min, ou de −100 à +100 ft/min. */
internal fun speedAxisMax(imperial: Boolean): Int = if (imperial) 100 else 30

/** Graduations de l'échelle, de bas en haut, sans les deux bornes (la place du haut revient à l'unité). */
internal fun speedAxisTicks(imperial: Boolean): List<Int> {
    val step = if (imperial) 25 else 10
    val last = (speedAxisMax(imperial) - 1) / step
    return (-last..last).map { it * step }
}

/** Hauteur d'une vitesse de [rate] m/min : de −1 (bas de la courbe) à 1 (haut), coupée aux bornes de l'échelle. */
internal fun speedHeight(rate: Double, units: Units): Float =
    (units.rate.toDisplay(rate) / speedAxisMax(units.imperial)).toFloat().coerceIn(-1f, 1f)

internal fun AscentScale.speedBarColor(rate: Double): Color = if (rate < 0) SpeedDescentColor else colorFor(rate) ?: SpeedCalmColor

/** Une barre à dessiner : en pixels de [x] sur [width], pour une vitesse de [rate] m/min (positive en remontant). */
internal data class SpeedBar(val x: Float, val width: Float, val rate: Double)

/**
 * Les barres et leur couleur, recalculées seulement quand la fenêtre affichée ou la place changent : le doigt qui lit la
 * courbe la fait redessiner sans les déplacer.
 */
internal class SpeedBarsCache(private val rates: List<Double>, private val scale: AscentScale) {
    private var key: List<Float> = emptyList()
    private var bars: List<Pair<SpeedBar, Color>> = emptyList()

    /** Les paramètres sont ceux de [speedBars]. */
    fun colored(viewStart: Float, viewSpan: Float, left: Float, width: Float, gap: Float): List<Pair<SpeedBar, Color>> {
        val next = listOf(viewStart, viewSpan, left, width, gap)
        if (next != key) {
            key = next
            bars = speedBars(rates, viewStart, viewSpan, left, width, gap).map { it to scale.speedBarColor(it.rate) }
        }
        return bars
    }
}

/**
 * Les barres visibles, une par intervalle de la courbe : [rates] est le résultat de [DiveProfile.ascentRates], dont la valeur
 * `i` couvre l'intervalle de l'échantillon `i - 1` à `i`. La fenêtre affichée commence à l'échantillon [viewStart] et en couvre
 * [viewSpan], sur [width] pixels à partir de [left]. Les bords tombent sur des pixels entiers : deux barres voisines ne se
 * recouvrent pas (leur transparence s'additionnerait). Un jour de [gap] pixels sépare les barres assez larges pour le montrer.
 *
 * Sur une longue plongée, un pixel reçoit plusieurs intervalles : il garde alors sa remontée la plus rapide et sa descente la
 * plus rapide, ce qui borne le nombre de barres à dessiner. En zoomant, chaque intervalle retrouve la sienne.
 */
internal fun speedBars(rates: List<Double>, viewStart: Float, viewSpan: Float, left: Float, width: Float, gap: Float): List<SpeedBar> {
    if (rates.size < 2 || viewSpan <= 0f || width <= 0f) return emptyList()
    val perInterval = width / viewSpan
    val first = max(1, floor(viewStart).toInt() + 1)
    val last = min(rates.lastIndex, ceil(viewStart + viewSpan).toInt())
    fun x(i: Int) = left + (i - viewStart) * perInterval
    val bars = ArrayList<SpeedBar>()
    if (perInterval >= 1f) {
        val inset = if (perInterval > 4 * gap) gap / 2 else 0f
        for (i in first..last) {
            if (rates[i] == 0.0) continue
            val from = round(x(i - 1) + inset)
            bars += SpeedBar(from, max(1f, round(x(i) - inset) - from), rates[i])
        }
        return bars
    }
    var column = Float.NaN
    var up = 0.0
    var down = 0.0
    fun flush() {
        if (up > 0) bars += SpeedBar(column, 1f, up)
        if (down < 0) bars += SpeedBar(column, 1f, down)
        up = 0.0
        down = 0.0
    }
    for (i in first..last) {
        val c = floor(x(i - 1))
        if (c != column) {
            flush()
            column = c
        }
        up = max(up, rates[i])
        down = min(down, rates[i])
    }
    flush()
    return bars
}
