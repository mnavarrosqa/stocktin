package app.stocktin.data

import java.time.ZonedDateTime

/** Solo reducir frecuencia cuando todos los símbolos usados son de mercados conocidos y cerrados. */
internal object MarketRefreshPolicy {
    private val usExchanges = setOf("NYQ", "NMS", "NGM", "NCM", "ASE", "PCX", "BTS", "DJI", "SNP", "NasdaqGS", "NasdaqGM", "NasdaqCM", "NYSE", "NYSEArca", "NYSE American", "NYSE American LLC", "Cboe US", "SNP", "Nasdaq", "S&P Index")
    fun allClosed(symbols: Collection<String>, quotes: Map<String, Quote>, now: ZonedDateTime): Boolean =
        symbols.all { symbol ->
            val q = quotes[symbol]
            when {
                q?.quoteType == "CRYPTOCURRENCY" -> false
                symbol.endsWith(".BA") || symbol == "^MERV" -> !BymaHours.isOpen(now)
                q != null && q.exchange != null && q.exchange in usExchanges && q.currency == "USD" -> !MarketHours.isUsActive(now)
                // Monedas, cripto sin metadatos y mercados desconocidos: no asumir cierre.
                else -> false
            }
        }
}
