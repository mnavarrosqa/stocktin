package app.stocktin.data

import java.time.Instant
import java.time.ZoneId

/** El dólar en Argentina: el oficial y el contado con liqui (CCL) implícito en las acciones. */
data class DollarRates(
    /** Dólar oficial (mayorista, el que informa Yahoo como ARS=X). */
    val official: Double?,
    /** CCL: lo que vale un dólar comprando una acción acá en pesos y vendiéndola afuera en dólares. */
    val ccl: Double?,
    /** Cambio del CCL hoy, en %, si se puede calcular. */
    val cclChangePercent: Double?,
    val cclPairCount: Int = 0,
    val cclAsOf: Long? = null,
    val officialStale: Boolean = false,
    val comparableOfficial: Boolean = false,
) {
    /** Cuánto más caro está el CCL que el oficial, en %. */
    val gap: Double? get() = if (comparableOfficial && official != null && ccl != null && official > 0) (ccl / official - 1) * 100 else null
}

object Dollar {

    /** Acción local, su ADR en Nueva York y cuántas acciones locales hay en cada ADR. */
    private val PAIRS = listOf(
        Triple("GGAL.BA", "GGAL", 10.0),
        Triple("YPFD.BA", "YPF", 1.0),
        Triple("PAMP.BA", "PAM", 25.0),
        Triple("BMA.BA", "BMA", 10.0),
    )

    const val OFFICIAL = "ARS=X"

    /** Todo lo que hace falta cotizar para calcularlo. */
    val SYMBOLS: List<String> = listOf(OFFICIAL) + PAIRS.flatMap { listOf(it.first, it.second) }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else sorted[mid - 1] / 2 + sorted[mid] / 2
    }

    private val ba = ZoneId.of("America/Argentina/Buenos_Aires")
    private const val MAX_SKEW_SECONDS = 30 * 60L
    private fun day(time: Long) = Instant.ofEpochSecond(time).atZone(ba).toLocalDate()

    private data class Sample(val value: Double, val previous: Double?, val first: Long, val last: Long)

    /** Usa al menos dos pares ARS/USD de una misma fecha y ventana temporal. */
    fun rates(quotes: Map<String, Quote>, now: Long = System.currentTimeMillis()): DollarRates {
        fun usable(q: Quote?): Boolean =
            QuoteQuality.freshness(q, now) in setOf(QuoteFreshness.FRESH, QuoteFreshness.CLOSED)
        val candidates = PAIRS.mapNotNull { (local, adr, ratio) ->
            val l = quotes[local] ?: return@mapNotNull null
            val a = quotes[adr] ?: return@mapNotNull null
            if (!usable(l) || !usable(a) || l.currency != "ARS" || a.currency != "USD") return@mapNotNull null
            val first = minOf(l.time, a.time)
            val last = maxOf(l.time, a.time)
            if (last - first > MAX_SKEW_SECONDS || day(first) != day(last)) return@mapNotNull null
            val value = (l.price * ratio / a.price).takeIf(QuoteQuality::validPrice) ?: return@mapNotNull null
            val previous = l.previousClose?.takeIf(QuoteQuality::validPrice)?.let { lp ->
                a.previousClose?.takeIf(QuoteQuality::validPrice)?.let { ap -> (lp * ratio / ap).takeIf(QuoteQuality::validPrice) }
            }
            Sample(value, previous, first, last)
        }
        val latest = candidates.maxOfOrNull { it.last }
        val selected = if (latest == null) emptyList() else candidates.filter {
            latest - it.first <= MAX_SKEW_SECONDS && day(latest) == day(it.first)
        }
        val comparable = selected.takeIf { it.size >= 2 }.orEmpty()
        val ccl = median(comparable.map { it.value })
        val asOf = comparable.minOfOrNull { it.first }
        val before = if (comparable.all { it.previous != null }) median(comparable.mapNotNull { it.previous }) else null
        val official = quotes[OFFICIAL]?.takeIf { QuoteQuality.valid(it) && it.currency == "ARS" }
        val officialComparable = official != null && usable(official) && asOf != null && latest != null &&
            day(official.time) == day(asOf) && maxOf(latest, official.time) - minOf(asOf, official.time) <= MAX_SKEW_SECONDS
        return DollarRates(
            official = official?.price,
            ccl = ccl,
            cclChangePercent = if (ccl != null && before != null) (ccl / before - 1).times(100).takeIf { it.isFinite() } else null,
            cclPairCount = comparable.size,
            cclAsOf = asOf,
            officialStale = official != null && !usable(official),
            comparableOfficial = officialComparable,
        )
    }
}

/** Lo que vale la cartera cada día (por moneda), para el gráfico de su evolución. */
object PortfolioHistory {

    /** Guarda el valor de [day] (yyyy-MM-dd), pisando el de ese mismo día; se quedan los últimos 5 años. */
    fun record(history: Map<String, Map<String, Double>>, day: String, values: Map<String, Double>): Map<String, Map<String, Double>> {
        if (values.isEmpty()) return history
        val cutoff = java.time.LocalDate.parse(day).minusYears(5).toString()
        return (history + (day to values)).filterKeys { it >= cutoff }.toSortedMap()
    }

    /** Los valores de [currency] desde [from] (yyyy-MM-dd), ordenados por día. */
    fun series(history: Map<String, Map<String, Double>>, currency: String, from: String = ""): List<Pair<String, Double>> =
        history.toSortedMap().filterKeys { it >= from }.mapNotNull { (day, values) -> values[currency]?.let { day to it } }

    fun toJson(history: Map<String, Map<String, Double>>): String = org.json.JSONObject().apply {
        history.forEach { (day, values) -> put(day, org.json.JSONObject(values)) }
    }.toString()

    fun fromJson(json: String): Map<String, Map<String, Double>> {
        val o = org.json.JSONObject(json)
        return o.keys().asSequence().associateWith { day ->
            val v = o.getJSONObject(day)
            v.keys().asSequence().associateWith { v.getDouble(it) }
        }.toSortedMap()
    }
}
