package app.stocktin.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

class MarketHoursTest {

    private val ny = ZoneId.of("America/New_York")
    private val ba = ZoneId.of("America/Argentina/Buenos_Aires")
    private fun nyAt(day: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, ny)
    private fun baAt(day: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, ba)

    @Test
    fun `sesiones de wall street con la nocturna`() {
        // Martes 8 de diciembre.
        assertEquals(MarketHours.Phase.OVERNIGHT, MarketHours.status(nyAt(8, 2)).phase)
        assertEquals(MarketHours.Phase.PRE, MarketHours.status(nyAt(8, 5)).phase)
        assertEquals(MarketHours.Phase.OPEN, MarketHours.status(nyAt(8, 10)).phase)
        assertEquals(MarketHours.Phase.POST, MarketHours.status(nyAt(8, 17)).phase)
        assertEquals(MarketHours.Phase.BREAK, MarketHours.status(nyAt(8, 20, 30)).phase)
        assertEquals(MarketHours.Phase.OVERNIGHT, MarketHours.status(nyAt(8, 22)).phase)
        // El viernes a la noche no hay sesión nocturna; vuelve el domingo a las 21.
        assertEquals(MarketHours.Phase.CLOSED, MarketHours.status(nyAt(11, 22)).phase)
        assertEquals(MarketHours.Phase.CLOSED, MarketHours.status(nyAt(12, 12)).phase)
        assertEquals(MarketHours.Phase.CLOSED, MarketHours.status(nyAt(13, 20)).phase)
        assertEquals(MarketHours.Phase.OVERNIGHT, MarketHours.status(nyAt(13, 21, 30)).phase)
        assertEquals(MarketHours.Phase.OVERNIGHT, MarketHours.status(nyAt(14, 3)).phase)
    }

    @Test
    fun `la nocturna no cuenta como activa porque yahoo no tiene precios`() {
        assertFalse(MarketHours.isUsActive(nyAt(8, 23)))
        assertTrue(MarketHours.isUsActive(nyAt(8, 19)))
    }

    @Test
    fun `proxima apertura y proxima nocturna`() {
        val overnight = MarketHours.status(nyAt(8, 23))
        assertEquals(9, overnight.next.dayOfMonth)
        assertEquals(9, overnight.next.hour)
        assertEquals(30, overnight.next.minute)
        assertEquals(nyAt(8, 21), MarketHours.nextOvernight(nyAt(8, 20, 30)))
        // Del viernes salta al domingo.
        assertEquals(DayOfWeek.SUNDAY, MarketHours.nextOvernight(nyAt(11, 22)).dayOfWeek)
    }

    private fun quote(symbol: String, state: String, time: ZonedDateTime) = Quote(
        symbol = symbol, name = symbol, price = 1.0, change = 0.0, changePercent = 0.0,
        previousClose = 1.0, currency = "ARS", marketState = state, time = time.toEpochSecond(),
    )

    @Test
    fun `byma abre de 10 30 a 18`() {
        assertFalse(BymaHours.isOpen(baAt(8, 10, 29)))
        assertTrue(BymaHours.isOpen(baAt(8, 10, 30)))
        assertTrue(BymaHours.isOpen(baAt(8, 17, 59)))
        assertFalse(BymaHours.isOpen(baAt(8, 18)))
        assertFalse(BymaHours.isOpen(baAt(12, 12)))
        assertTrue(BymaHours.yahooFrozen(baAt(8, 17, 20)))
        assertFalse(BymaHours.yahooFrozen(baAt(8, 16, 50)))
        assertEquals(baAt(9, 10, 30), BymaHours.nextOpen(baAt(8, 18, 30)))
        assertEquals(baAt(14, 10, 30), BymaHours.nextOpen(baAt(11, 19)))
    }

    @Test
    fun `cedear entre las 17 y las 18 sigue abierto`() {
        val now = baAt(8, 17, 30)
        val cedear = quote("MSFT.BA", "CLOSED", baAt(8, 17, 0))
        assertEquals("Abierto hasta las 18 · precio de las 17", BymaHours.label(cedear, now))
        // Antes de las 17, lo que diga Yahoo.
        assertNull(BymaHours.label(cedear, baAt(8, 16, 30)))
        // De EE.UU., nada que corregir.
        assertNull(BymaHours.label(quote("MSFT", "CLOSED", baAt(8, 17, 0)), now))
        // Feriado: el último precio es de otro día.
        assertNull(BymaHours.label(quote("MSFT.BA", "CLOSED", baAt(7, 17, 0)), now))
    }

    @Test
    fun `feriado en byma`() {
        assertTrue(BymaHours.holiday(quote("^MERV", "CLOSED", baAt(7, 17)), baAt(8, 13)))
        assertFalse(BymaHours.holiday(quote("^MERV", "REGULAR", baAt(8, 12, 55)), baAt(8, 13)))
        // Antes de que Yahoo empiece a publicar no se sabe.
        assertFalse(BymaHours.holiday(quote("^MERV", "CLOSED", baAt(7, 17)), baAt(8, 10, 45)))
    }
}
