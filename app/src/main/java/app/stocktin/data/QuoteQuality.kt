package app.stocktin.data

import java.time.Instant
import java.time.ZoneId

enum class QuoteFreshness { FRESH, CLOSED, STALE, MISSING }

/** Una petición puede tener éxito parcial. received contiene solo respuestas válidas de esa petición. */
data class QuoteRefresh(val requested: Set<String>, val received: Map<String, Quote>) {
    val missing: Set<String> get() = requested - received.keys
    val complete: Boolean get() = missing.isEmpty()
}

data class QuoteCoverage(val missing: Int, val stale: Int, val closed: Int, val latestReceipt: Long) {
    val warning: String? = when {
        missing > 0 && stale > 0 -> "$missing sin precio · $stale en caché"
        missing > 0 -> "$missing sin cotización"
        stale > 0 -> "$stale sin actualizar"
        else -> null
    }
}

/** Reglas conservadoras para acciones, ETFs, índices, monedas y cripto; no inventa precios. */
object QuoteQuality {
    private const val MAX_MARKET_AGE_MS = 30 * 60 * 1000L
    private const val MAX_RECEIPT_AGE_MS = 2 * 60 * 60 * 1000L
    private const val FUTURE_TOLERANCE_MS = 60_000L

    fun validPrice(price: Double): Boolean = price.isFinite() && price > 0
    fun valid(q: Quote): Boolean =
        q.symbol.isNotBlank() && validPrice(q.price) && q.change.isFinite() && q.changePercent.isFinite()

    private fun marketAgeOk(q: Quote, now: Long): Boolean =
        q.time > 0 && q.time <= (now + FUTURE_TOLERANCE_MS) / 1000 &&
            q.time >= (now - MAX_MARKET_AGE_MS) / 1000

    fun freshness(q: Quote?, now: Long = System.currentTimeMillis()): QuoteFreshness {
        if (q == null || !valid(q)) return QuoteFreshness.MISSING
        if (q.refreshFailed || q.receivedAt <= 0 || q.receivedAt > now + FUTURE_TOLERANCE_MS ||
            q.receivedAt < now - MAX_RECEIPT_AGE_MS || q.time <= 0 ||
            q.time > (now + FUTURE_TOLERANCE_MS) / 1000) return QuoteFreshness.STALE
        if (!q.isOpen && q.marketState in setOf("CLOSED", "PRE", "POST", "PREPRE", "POSTPOST")) {
            return QuoteFreshness.CLOSED
        }
        return if (marketAgeOk(q, now)) QuoteFreshness.FRESH else QuoteFreshness.STALE
    }

    fun coverage(symbols: Collection<String>, quotes: Map<String, Quote>, now: Long = System.currentTimeMillis()): QuoteCoverage {
        val unique = symbols.toSet()
        val states = unique.map { freshness(quotes[it], now) }
        return QuoteCoverage(
            states.count { it == QuoteFreshness.MISSING },
            states.count { it == QuoteFreshness.STALE },
            states.count { it == QuoteFreshness.CLOSED },
            unique.mapNotNull { quotes[it]?.receivedAt?.takeIf { t -> t > 0 && t <= now + FUTURE_TOLERANCE_MS } }.maxOrNull() ?: 0L,
        )
    }

    /** Omite respuestas de otros símbolos, inválidas, futuras o anteriores a una cotización conocida. */
    fun received(requested: Set<String>, previous: Map<String, Quote>, incoming: List<Quote>, now: Long): QuoteRefresh {
        val accepted = incoming.filter { q ->
            q.symbol in requested && valid(q) && q.time <= (now + FUTURE_TOLERANCE_MS) / 1000 &&
                q.time >= (previous[q.symbol]?.time?.takeIf { it <= (now + FUTURE_TOLERANCE_MS) / 1000 } ?: 0L)
        }.groupBy { it.symbol }.mapValues { (_, rows) ->
            rows.maxBy { it.time }.copy(receivedAt = now, refreshFailed = false)
        }
        return QuoteRefresh(requested, accepted)
    }

    /** Conserva la caché de símbolos ausentes, con estado explícito de fallo. */
    fun merge(previous: Map<String, Quote>, report: QuoteRefresh, markMissing: Boolean = true): Map<String, Quote> {
        val merged = previous.toMutableMap()
        if (markMissing) report.missing.forEach { symbol ->
            previous[symbol]?.let { merged[symbol] = it.copy(refreshFailed = true) }
        }
        report.received.forEach { (symbol, q) ->
            val before = previous[symbol]
            val withEarnings = if (q.earningsTime == null) q.copy(earningsTime = before?.earningsTime, earningsEstimate = before?.earningsEstimate == true) else q
            val withSpark = if (withEarnings.spark.isEmpty()) withEarnings.copy(spark = before?.spark.orEmpty()) else withEarnings
            merged[symbol] = if (withSpark.avg200 == null && before != null) {
                withSpark.copy(pe = before.pe, eps = before.eps, dividendYield = before.dividendYield, avg50 = before.avg50, avg200 = before.avg200)
            } else withSpark
        }
        return merged
    }

    /** No usar una cotización de ayer ni una vieja aunque se haya recibido otra vez ahora. */
    fun eligibleForAlert(q: Quote, alert: Alert, now: Long): Boolean =
        valid(q) && !q.refreshFailed && marketAgeOk(q, now) && q.time >= alert.created / 1000 &&
            q.receivedAt > 0 && q.receivedAt <= now + FUTURE_TOLERANCE_MS &&
            q.receivedAt >= now - MAX_MARKET_AGE_MS

    /** El histórico diario solo se escribe con todas las posiciones y fecha de mercado de hoy. */
    fun canRecord(holdings: Collection<Holding>, refresh: QuoteRefresh, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return holdings.isNotEmpty() && holdings.all { holding ->
            val q = refresh.received[holding.symbol] ?: return@all false
            q.currency?.isNotBlank() == true &&
                freshness(q, now) in setOf(QuoteFreshness.FRESH, QuoteFreshness.CLOSED) &&
                Instant.ofEpochSecond(q.time).atZone(zone).toLocalDate() == day
        }
    }
}
