package app.stocktin.data

import java.time.LocalDate

/** Cambios de cartera puros: si una operación no es válida no cambia ningún estado. */
object PortfolioLedger {
    fun add(data: BackupData, trade: Trade, today: LocalDate = LocalDate.now()): BackupData {
        require(trade.id.isNotBlank() && trade.symbol.isNotBlank()) { "Operación inválida" }
        require(data.trades.none { it.id == trade.id }) { "La operación ya existe" }
        require(trade.shares.isFinite() && trade.shares > 0 && trade.price.isFinite() && trade.price > 0) {
            "Ingresá una cantidad y un precio válidos"
        }
        val date = runCatching { LocalDate.parse(trade.date) }.getOrElse { throw IllegalArgumentException("Fecha inválida") }
        require(!date.isAfter(today)) { "No se pueden cargar operaciones con fecha futura" }
        val hasTrades = data.trades.any { it.symbol == trade.symbol }
        require(!hasTrades || isConsistent(trade.symbol, data.trades,
            data.openingHoldings.firstOrNull { it.symbol == trade.symbol },
            data.holdings.firstOrNull { it.symbol == trade.symbol })) {
            "La posición anterior de ${trade.symbol} no coincide con sus operaciones. Revisalas antes de agregar otra."
        }
        val opening = if (!hasTrades) {
            // La primera operación parte del saldo que el usuario ya tenía.
            data.openingHoldings.filterNot { it.symbol == trade.symbol } +
                data.holdings.filter { it.symbol == trade.symbol }
        } else data.openingHoldings
        return recalculate(data, trade.symbol, data.trades + trade, opening)
    }

    fun remove(data: BackupData, trade: Trade): BackupData {
        if (data.trades.none { it == trade }) return data
        return recalculate(data, trade.symbol, data.trades.filterNot { it.id == trade.id }, data.openingHoldings)
    }

    /** Detecta discrepancias históricas sin corregir a ciegas la posición guardada. */
    fun isConsistent(symbol: String, trades: List<Trade>, opening: Holding?, holding: Holding?): Boolean {
        val calculated = try {
            Trades.summarize(symbol, trades, opening, strict = true).holding
        } catch (_: IllegalArgumentException) { return false }
        if (holding == null || calculated == null) return holding == calculated
        fun near(a: Double, b: Double) = kotlin.math.abs(a - b) <= 1e-9 * maxOf(kotlin.math.abs(a), kotlin.math.abs(b))
        return near(holding.shares, calculated.shares) && near(holding.cost, calculated.cost)
    }

    fun inconsistentSymbols(data: BackupData): List<String> = data.trades.map { it.symbol }.distinct().filter { symbol ->
        !isConsistent(symbol, data.trades, data.openingHoldings.firstOrNull { it.symbol == symbol },
            data.holdings.firstOrNull { it.symbol == symbol })
    }

    private fun recalculate(data: BackupData, symbol: String, trades: List<Trade>, opening: List<Holding>): BackupData {
        val base = opening.firstOrNull { it.symbol == symbol }
        val holding = Trades.summarize(symbol, trades, base, strict = true).holding
        return data.copy(
            trades = trades,
            holdings = data.holdings.filterNot { it.symbol == symbol } + listOfNotNull(holding),
            // Si se borró la última operación vuelve a ser una posición manual editable.
            openingHoldings = if (trades.none { it.symbol == symbol }) opening.filterNot { it.symbol == symbol } else opening,
        )
    }
}
