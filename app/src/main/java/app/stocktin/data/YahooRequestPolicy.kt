package app.stocktin.data

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Caché acotada de minigráficos; nunca se usa para revalidar una cotización. */
internal class SparkCache(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val ttlMs: Long = 5 * 60_000L,
    private val capacity: Int = 256,
) {
    private data class Entry(val points: List<Double>, val timestamp: Long)
    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, true)

    @Synchronized fun get(symbol: String): List<Double>? {
        val entry = entries[symbol] ?: return null
        if (clock() - entry.timestamp >= ttlMs) { entries.remove(symbol); return null }
        return entry.points
    }

    @Synchronized fun put(symbol: String, points: List<Double>) {
        val valid = points.filter(QuoteQuality::validPrice)
        if (valid.isEmpty()) return
        entries[symbol] = Entry(valid, clock())
        while (entries.size > capacity) entries.remove(entries.keys.first())
    }

    @Synchronized fun clear() = entries.clear()
}

/** Pausa común para Yahoo. No bloquea otras fuentes ni duerme un hilo de red. */
internal class YahooBackoff(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val wallClock: () -> Long = System::currentTimeMillis,
) {
    private var blockedUntil: Long? = null
    private var failures = 0

    @Synchronized fun remainingMs(): Long = blockedUntil?.let { (it - clock()).coerceAtLeast(0) } ?: 0L

    @Synchronized fun recordFailure(code: Int, retryAfter: String?) {
        if (code !in setOf(429, 500, 502, 503, 504)) return
        val now = clock()
        val active = remainingMs() > 0
        if (!active) failures = (failures + 1).coerceAtMost(5)
        val defaultDelay = minOf(300_000L, 30_000L * (1L shl (failures - 1).coerceAtLeast(0)))
        val headerDelay = retryAfter?.trim()?.let { header ->
            header.toLongOrNull()?.coerceIn(0, 86_400)?.times(1000)
                ?: runCatching {
                    (ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - wallClock()).coerceIn(0, 86_400_000)
                }.getOrNull()
        } ?: 0L
        val delay = if (active) headerDelay else maxOf(defaultDelay, headerDelay)
        blockedUntil = maxOf(blockedUntil ?: now, now + delay)
    }

    @Synchronized fun recordSuccess() {
        if (remainingMs() == 0L) { blockedUntil = null; failures = 0 }
    }
}
