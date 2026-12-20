package app.stocktin.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** Una sola petición en vuelo; los consumidores comparten los símbolos que se superponen. */
internal class QuoteRefreshCoordinator(private val scope: CoroutineScope) {
    private data class Flight(val symbols: Set<String>, val result: Deferred<Result<QuoteRefresh>>)
    private val lock = Mutex()
    private var current: Flight? = null

    suspend fun request(requested: Set<String>, fetch: suspend (Set<String>) -> Result<QuoteRefresh>): Result<QuoteRefresh> {
        if (requested.isEmpty()) return Result.success(QuoteRefresh(requested, emptyMap()))
        val received = mutableMapOf<String, Quote>()
        var pending = requested
        var error: Throwable? = null
        while (pending.isNotEmpty()) {
            val flight = lock.withLock {
                current?.takeUnless { it.result.isCompleted } ?: run {
                    val batch = pending
                    val result = scope.async(start = CoroutineStart.LAZY) {
                        try { fetch(batch) }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { Result.failure(e) }
                    }
                    Flight(batch, result).also { current = it; result.start() }
                }
            }
            val result = flight.result.await()
            val covered = pending intersect flight.symbols
            if (covered.isNotEmpty()) {
                result.onSuccess { report -> received.putAll(report.received.filterKeys { it in covered }) }
                    .onFailure { error = it }
                pending = pending - covered
            }
            lock.withLock { if (current === flight) current = null }
        }
        return if (received.isEmpty()) Result.failure(error ?: IOException("No se recibieron cotizaciones válidas"))
            else Result.success(QuoteRefresh(requested, received))
    }
}
