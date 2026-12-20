package app.stocktin.data

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class PortfolioLedgerTest {
    private val today = LocalDate.parse("2026-12-19")
    private val initial = BackupData(Storage.DEFAULT_LISTS, emptyList(), emptyList(), emptyMap())
    private val manual = initial.copy(holdings = listOf(Holding("AAPL", 10.0, 100.0)))
    private fun trade(id: String, shares: Double, price: Double, buy: Boolean = true, date: String = "2026-12-18") =
        Trade(id, "AAPL", date, shares, price, buy)

    @Test fun `primera compra conserva saldo manual y calcula promedio`() {
        val result = PortfolioLedger.add(manual, trade("a", 2.0, 120.0), today)
        assertEquals(manual.holdings, result.openingHoldings)
        assertEquals(12.0, result.holdings.single().shares, 1e-9)
        assertEquals(103.333333333, result.holdings.single().cost, 1e-8)
    }

    @Test fun `primera venta conserva saldo manual y calcula ganancia`() {
        val sale = trade("a", 2.0, 120.0, false)
        val result = PortfolioLedger.add(manual, sale, today)
        assertEquals(Holding("AAPL", 8.0, 100.0), result.holdings.single())
        assertEquals(40.0, Trades.summarize("AAPL", result.trades, result.openingHoldings.single()).realized, 1e-9)
    }

    @Test fun `borrar ultima compra sin saldo inicial quita posicion y deshacer la recupera`() {
        val purchase = trade("a", 5.0, 100.0)
        val added = PortfolioLedger.add(initial, purchase, today)
        val removed = PortfolioLedger.remove(added, purchase)
        assertEquals(initial, removed)
        assertEquals(added, PortfolioLedger.add(removed, purchase, today))
    }

    @Test fun `borrar ultima operacion con saldo inicial recupera la posicion manual`() {
        val sale = trade("a", 10.0, 120.0, false)
        val sold = PortfolioLedger.add(manual, sale, today)
        assertTrue(sold.holdings.isEmpty())
        assertEquals(manual, PortfolioLedger.remove(sold, sale))
    }

    @Test fun `sobreventa y venta antes de compra se rechazan`() {
        assertThrows(IllegalArgumentException::class.java) {
            PortfolioLedger.add(manual, trade("a", 11.0, 120.0, false), today)
        }
        val added = PortfolioLedger.add(initial, trade("a", 10.0, 100.0), today)
        assertThrows(IllegalArgumentException::class.java) {
            PortfolioLedger.add(added, trade("b", 1.0, 120.0, false, "2026-12-17"), today)
        }
    }

    @Test fun `borrar compra necesaria para una venta se rechaza`() {
        val purchase = trade("a", 5.0, 100.0)
        val added = PortfolioLedger.add(initial, purchase, today)
        val sold = PortfolioLedger.add(added, trade("b", 5.0, 120.0, false), today)
        assertThrows(IllegalArgumentException::class.java) { PortfolioLedger.remove(sold, purchase) }
    }

    @Test fun `rechaza fechas futuras ids duplicados y numeros invalidos`() {
        val purchase = trade("a", 5.0, 100.0)
        val added = PortfolioLedger.add(initial, purchase, today)
        listOf(purchase, trade("b", 1.0, 10.0, date = "2026-12-20"),
            trade("b", -1.0, 10.0), trade("b", Double.NaN, 10.0), trade("b", 1.0, Double.POSITIVE_INFINITY)).forEach {
            assertThrows(IllegalArgumentException::class.java) { PortfolioLedger.add(added, it, today) }
        }
    }

    @Test fun `saldo inicial sobrevive backup y vuelta`() {
        val result = PortfolioLedger.add(manual, trade("a", 2.0, 120.0), today)
        val restored = Backup.fromJson(Backup.toJson(result, "2026-12-19T00:00:00Z"))
        assertEquals(result, restored)
        assertEquals(manual, PortfolioLedger.remove(restored, restored.trades.single()))
    }

    @Test fun `mismo dia conserva regla compras antes que ventas`() {
        val added = PortfolioLedger.add(manual, trade("a", 5.0, 100.0), today)
        val sold = PortfolioLedger.add(added, trade("b", 15.0, 120.0, false), today)
        assertTrue(sold.holdings.isEmpty())
    }
    @Test fun `discrepancia antigua se conserva y bloquea nueva operacion hasta revisar`() {
        val purchase = trade("a", 2.0, 120.0)
        val old = manual.copy(trades = listOf(purchase))
        assertEquals(listOf("AAPL"), PortfolioLedger.inconsistentSymbols(old))
        assertThrows(IllegalArgumentException::class.java) {
            PortfolioLedger.add(old, trade("b", 1.0, 120.0), today)
        }
        assertEquals(old, Backup.fromJson(Backup.toJson(old, "2026-12-19T00:00:00Z")))
    }
}
