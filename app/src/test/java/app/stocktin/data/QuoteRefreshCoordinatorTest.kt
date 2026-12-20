package app.stocktin.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class QuoteRefreshCoordinatorTest {
    private fun report(symbols: Set<String>) = Result.success(QuoteRefresh(symbols, symbols.associateWith {
        Quote(it, it, 10.0, 0.0, 0.0, 10.0, "USD", "REGULAR")
    }))

    @Test fun overlappingRequestsShareOneFlight() = runBlocking {
        withTimeout(5000) {
            val coordinator = QuoteRefreshCoordinator(this)
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val calls = mutableListOf<Set<String>>()
            val fetch: suspend (Set<String>) -> Result<QuoteRefresh> = { symbols ->
                calls.add(symbols)
                started.complete(Unit)
                release.await()
                report(symbols)
            }
            val a = async { coordinator.request(setOf("A", "B"), fetch) }
            started.await()
            val b = async(start = CoroutineStart.UNDISPATCHED) { coordinator.request(setOf("B", "C"), fetch) }
            val same = async(start = CoroutineStart.UNDISPATCHED) { coordinator.request(setOf("A"), fetch) }
            release.complete(Unit)
            assertEquals(setOf("A", "B"), a.await().getOrThrow().received.keys)
            assertEquals(setOf("B", "C"), b.await().getOrThrow().received.keys)
            assertEquals(setOf("A"), same.await().getOrThrow().received.keys)
            assertEquals(listOf(setOf("A", "B"), setOf("C")), calls)
        }
    }

    @Test fun cancellationOfConsumerDoesNotCancelSharedRequest() = runBlocking {
        withTimeout(5000) {
            val coordinator = QuoteRefreshCoordinator(this)
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            var calls = 0
            val fetch: suspend (Set<String>) -> Result<QuoteRefresh> = {
                calls++
                started.complete(Unit)
                release.await()
                report(it)
            }
            val a = async { coordinator.request(setOf("A"), fetch) }
            started.await()
            val b = async(start = CoroutineStart.UNDISPATCHED) { coordinator.request(setOf("A"), fetch) }
            a.cancel()
            release.complete(Unit)
            assertTrue(b.await().getOrThrow().complete)
            assertEquals(1, calls)
        }
    }

    @Test fun sharedFailureIsNotRepeated() = runBlocking {
        withTimeout(5000) {
            val coordinator = QuoteRefreshCoordinator(this)
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            var calls = 0
            val fetch: suspend (Set<String>) -> Result<QuoteRefresh> = {
                calls++
                started.complete(Unit)
                release.await()
                Result.failure(IOException("offline"))
            }
            val a = async { coordinator.request(setOf("A"), fetch) }
            started.await()
            val b = async(start = CoroutineStart.UNDISPATCHED) { coordinator.request(setOf("A"), fetch) }
            release.complete(Unit)
            assertTrue(a.await().isFailure)
            assertTrue(b.await().isFailure)
            assertEquals(1, calls)
        }
    }
}
