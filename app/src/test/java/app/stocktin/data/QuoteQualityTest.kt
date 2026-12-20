package app.stocktin.data

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class QuoteQualityTest {
    private val now = Instant.parse("2026-12-18T17:00:00Z").toEpochMilli()
    private val today = "2026-12-18"
    private fun q(symbol: String = "A", price: Double = 100.0, time: Long = now / 1000 - 60, state: String = "REGULAR") =
        Quote(symbol, symbol, price, 1.0, 1.0, 99.0, "USD", state, time = time, receivedAt = now)
    private fun report(vararg rows: Quote) = QuoteQuality.received(setOf("A", "B"), emptyMap(), rows.toList(), now)
    private fun alert(symbol: String = "A", created: Long = now - 120_000L) =
        Alert(symbol, symbol, 90.0, true, created)

    @Test fun emptyChartDoesNotInventZero() {
        val chart = YahooParser.parseChart("""{"chart":{"result":[{"meta":{"symbol":"A"},"timestamp":[],"indicators":{"quote":[{"close":[]}]}}]}}""")
        assertNull(YahooParser.quoteFromChart(chart))
    }

    @Test fun rejectsInvalidAndNonPositivePrices() {
        val response = """{"quoteResponse":{"result":[{"symbol":"ZERO","regularMarketPrice":0},{"symbol":"ABSENT"},{"symbol":"NAN","regularMarketPrice":"NaN"},{"symbol":"NEG","regularMarketPrice":-2},{"symbol":"OK","regularMarketPrice":10}]}}"""
        assertEquals(listOf("OK"), YahooParser.parseQuotes(response).map { it.symbol })
        assertFalse(QuoteQuality.valid(q(price = Double.POSITIVE_INFINITY)))
    }

    @Test fun chartFallbackUsesRegularPointAndTimestampNotPost() {
        val chart = YahooParser.parseChart("""{"chart":{"result":[{"meta":{"symbol":"A","regularMarketTime":900,"currentTradingPeriod":{"regular":{"start":100,"end":400}}},"timestamp":[110,200,450],"indicators":{"quote":[{"close":[10,20,30]}]}}]}}""")
        val quote = requireNotNull(YahooParser.quoteFromChart(chart))
        assertEquals(20.0, quote.price, 0.0)
        assertEquals(200L, quote.time)
        assertEquals(30.0, quote.extPrice!!, 0.0)
    }

    @Test fun chartWithOnlyPostAndNoRegularPriceIsMissing() {
        val chart = YahooParser.parseChart("""{"chart":{"result":[{"meta":{"symbol":"A","currentTradingPeriod":{"regular":{"start":100,"end":400}}},"timestamp":[450],"indicators":{"quote":[{"close":[30]}]}}]}}""")
        assertNull(YahooParser.quoteFromChart(chart))
    }

    @Test fun partialRefreshPreservesCacheAndMarksMissingSymbol() {
        val old = mapOf("A" to q("A", 80.0), "B" to q("B", 70.0))
        val partial = QuoteQuality.received(setOf("A", "B"), old, listOf(q("A", 100.0)), now)
        assertFalse(partial.complete)
        assertEquals(setOf("B"), partial.missing)
        val merged = QuoteQuality.merge(old, partial)
        assertEquals(100.0, merged.getValue("A").price, 0.0)
        assertEquals(70.0, merged.getValue("B").price, 0.0)
        assertTrue(merged.getValue("B").refreshFailed)
        assertEquals(QuoteFreshness.STALE, QuoteQuality.freshness(merged["B"], now))
        assertEquals("1 sin actualizar", QuoteQuality.coverage(listOf("A", "B"), merged, now).warning)
    }

    @Test fun partialDoesNotChangeUnrequestedSymbolOrAcceptUnexpectedResponse() {
        val old = mapOf("B" to q("B"))
        val partial = QuoteQuality.received(setOf("A"), old, listOf(q("X")), now)
        assertTrue(partial.received.isEmpty())
        assertEquals(old, QuoteQuality.merge(old, partial))
    }

    @Test fun olderAndFuturePricesCannotReplaceNewerCache() {
        val old = mapOf("A" to q("A"))
        val response = QuoteQuality.received(setOf("A", "B"), old,
            listOf(q("A", time = now / 1000 - 200), q("B", time = now / 1000 + 500)), now)
        assertTrue(response.received.isEmpty())
    }

    @Test fun successfulRecoveryClearsFailureAndRoundTripsMetadata() {
        val old = mapOf("A" to q("A").copy(refreshFailed = true))
        val success = QuoteQuality.received(setOf("A"), old, listOf(q("A", 110.0)), now)
        val merged = QuoteQuality.merge(old, success)
        val restored = Storage.quotesFromJson(Storage.quotesToJson(merged.values)).single()
        assertFalse(restored.refreshFailed)
        assertEquals(now, restored.receivedAt)
        assertEquals(QuoteFreshness.FRESH, QuoteQuality.freshness(restored, now))
        assertEquals(QuoteFreshness.STALE, QuoteQuality.freshness(restored.copy(receivedAt = 0), now))
    }

    @Test fun closedMarketIsNotTheSameAsStaleOpenMarket() {
        val oldTime = now / 1000 - 86400
        assertEquals(QuoteFreshness.CLOSED, QuoteQuality.freshness(q(time = oldTime, state = "CLOSED"), now))
        assertEquals(QuoteFreshness.STALE, QuoteQuality.freshness(q(time = oldTime), now))
        assertEquals(QuoteFreshness.STALE, QuoteQuality.freshness(q(time = oldTime, state = "CLOSED").copy(refreshFailed = true), now))
        assertEquals(QuoteFreshness.MISSING, QuoteQuality.freshness(null, now))
    }

    @Test fun onlyReceivedRecentPricesMayTriggerAlerts() {
        val partial = report(q("A"), q("B", time = now / 1000 - 86400, state = "CLOSED"))
        assertEquals(listOf("A"), Alerts.reachedFresh(listOf(alert("A"), alert("B"), alert("X")), partial, now, today, ZoneOffset.UTC).map { it.first.id })
        assertTrue(Alerts.reachedFresh(listOf(alert(created = now)), partial, now, today, ZoneOffset.UTC).isEmpty())
        assertTrue(Alerts.reachedFresh(listOf(alert()), report(q(time = 0)), now, today, ZoneOffset.UTC).isEmpty())
    }

    @Test fun incompleteOrStalePortfolioNeverProducesDailyHistory() {
        val holdings = listOf(Holding("A", 1.0, 10.0), Holding("B", 1.0, 10.0))
        assertFalse(QuoteQuality.canRecord(holdings, report(q("A")), now, ZoneOffset.UTC))
        assertFalse(QuoteQuality.canRecord(holdings, report(q("A"), q("B", time = now / 1000 - 86400, state = "CLOSED")), now, ZoneOffset.UTC))
        assertFalse(QuoteQuality.canRecord(holdings, report(q("A"), q("B").copy(currency = null)), now, ZoneOffset.UTC))
        assertTrue(QuoteQuality.canRecord(holdings, report(q("A"), q("B")), now, ZoneOffset.UTC))
    }

    @Test fun legacyArtificialZeroIsNotLoadedOrCounted() {
        val legacy = """[{"symbol":"A","name":"A","price":0,"change":0,"changePercent":0}]"""
        assertTrue(Storage.quotesFromJson(legacy).isEmpty())
        assertTrue(Portfolio.totals(listOf(Holding("A", 1.0, 10.0)), mapOf("A" to q(price = 0.0))).isEmpty())
    }
}
