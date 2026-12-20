package app.stocktin.ui

import kotlin.math.abs

/** Geometría independiente de Compose: posición desde el inicio lógico (también en RTL). */
internal data class ElasticNavBounds(val start: Float, val width: Float) {
    val end: Float get() = start + width

    fun covers(center: Float): Boolean = center >= start && center <= end
}

/**
 * Dos muelles animan la misma posición de pestaña con velocidades diferentes.
 * Al separarse ensanchan la pastilla sin superar 1,75 veces su tamaño normal.
 * El centro puede rebotar, pero el indicador siempre queda dentro de la pista.
 */
internal fun elasticNavBounds(
    first: Float,
    second: Float,
    tabWidth: Float,
    gap: Float,
    count: Int,
): ElasticNavBounds {
    val step = tabWidth + gap
    val track = tabWidth * count + gap * (count - 1)
    val stretch = (abs(first - second) * step).coerceAtMost(tabWidth * 0.75f)
    val width = (tabWidth + stretch).coerceAtMost(track)
    val center = ((first + second) / 2f) * step + tabWidth / 2f
    val start = (center - width / 2f).coerceIn(0f, (track - width).coerceAtLeast(0f))
    return ElasticNavBounds(start, width)
}
