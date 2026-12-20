package app.stocktin.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class YahooApiCacheTest {
    @Test fun onlySparksAreCachedAndFallbackNeedsNewChart() = runBlocking {
        var price = 100.0
        var fullAvailable = true
        var chartAvailable = true
        var fullCalls = 0
        var chartCalls = 0
        YahooApi.fakeResponses = { url ->
            when {
                url.contains("getcrumb") -> "test"
                url.contains("/v7/finance/quote") -> {
                    fullCalls++
                    if (!fullAvailable) throw IOException("no quote")
                    """{"quoteResponse":{"result":[{"symbol":"AAA","regularMarketPrice":$price,"regularMarketChange":1.0,"regularMarketChangePercent":1.0,"regularMarketTime":1761595200,"currency":"USD","marketState":"REGULAR"}]}}"""
                }
                url.contains("/v8/finance/chart") -> {
                    chartCalls++
                    if (!chartAvailable) throw IOException("no chart")
                    """{"chart":{"result":[{"meta":{"symbol":"AAA","currency":"USD","regularMarketPrice":98.0,"regularMarketTime":1761595200,"chartPreviousClose":97.0},"timestamp":[1761594900,1761595200],"indicators":{"quote":[{"close":[97.5,98.0]}]}}]}}"""
                }
                else -> ""
            }
        }
        try {
            val first = YahooApi.quotes(listOf("AAA", "AAA")).single()
            assertEquals(100.0, first.price, 0.0)
            assertEquals(listOf(97.5, 98.0), first.spark)
            price = 101.0
            val second = YahooApi.quotes(listOf("AAA")).single()
            assertEquals(101.0, second.price, 0.0)
            assertEquals(first.spark, second.spark)
            assertEquals(2, fullCalls)
            assertEquals(1, chartCalls)
            fullAvailable = false
            assertEquals(98.0, YahooApi.quotes(listOf("AAA")).single().price, 0.0)
            chartAvailable = false
            assertTrue(runCatching { YahooApi.quotes(listOf("AAA")) }.isFailure)
            assertEquals(3, chartCalls)
        } finally {
            YahooApi.fakeResponses = null
        }
    }
}
