package app.stocktin.data

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class YahooRequestPolicyTest {
    @Test fun cacheExpiresAndEvictsOldest() {
        var now = 0L
        val cache = SparkCache({ now }, ttlMs = 100, capacity = 2)
        cache.put("A", listOf(1.0, Double.NaN, -3.0))
        cache.put("B", listOf(2.0))
        assertEquals(listOf(1.0), cache.get("A"))
        cache.put("C", listOf(3.0))
        assertNull(cache.get("B"))
        now = 100
        assertNull(cache.get("A"))
    }

    @Test fun respectsRetryAfterAndConcurrentFailures() {
        var now = 0L
        val backoff = YahooBackoff({ now })
        backoff.recordFailure(429, "60")
        assertEquals(60_000L, backoff.remainingMs())
        backoff.recordFailure(503, null)
        backoff.recordSuccess()
        assertEquals(60_000L, backoff.remainingMs())
        now = 60_000
        backoff.recordFailure(429, null)
        assertEquals(60_000L, backoff.remainingMs())
        now = 120_000
        backoff.recordSuccess()
        backoff.recordFailure(502, null)
        assertEquals(30_000L, backoff.remainingMs())
    }

    @Test fun authenticationDoesNotTriggerBackoff() {
        val b = YahooBackoff({ 0L })
        b.recordFailure(401, "60")
        assertEquals(0L, b.remainingMs())
    }

    @Test fun onlyTrackedCryptoPreventsThrottling() {
        val saturday = ZonedDateTime.parse("2026-12-19T12:00:00-03:00")
        val a = Quote("AAPL", "Apple", 100.0, 0.0, 0.0, 100.0, "USD", "CLOSED", exchange = "NasdaqGS")
        val btc = a.copy(symbol = "BTC-USD", quoteType = "CRYPTOCURRENCY")
        val quotes = mapOf(a.symbol to a, btc.symbol to btc)
        assertTrue(MarketRefreshPolicy.allClosed(listOf(a.symbol), quotes, saturday))
        assertFalse(MarketRefreshPolicy.allClosed(listOf(a.symbol, btc.symbol), quotes, saturday))
        assertFalse(MarketRefreshPolicy.allClosed(listOf("UNKNOWN"), quotes, saturday))
        assertFalse(MarketRefreshPolicy.allClosed(listOf("GGAL.BA"), quotes, ZonedDateTime.parse("2026-12-18T12:00:00-03:00")))
    }
}
