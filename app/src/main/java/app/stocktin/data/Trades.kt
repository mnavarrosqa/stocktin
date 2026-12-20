package app.stocktin.data

import org.json.JSONArray
import org.json.JSONObject

/** Una compra o una venta: cuántas, a qué precio y qué día (yyyy-MM-dd). */
data class Trade(
    val id: String,
    val symbol: String,
    val date: String,
    val shares: Double,
    val price: Double,
    val buy: Boolean,
)

/** Lo que queda después de todas las operaciones de un símbolo. */
data class TradeSummary(
    /** Lo que tenés hoy (null si vendiste todo). */
    val holding: Holding?,
    /** Lo que ganaste (o perdiste) con lo que ya vendiste. */
    val realized: Double,
)

object Trades {

    /**
     * Promedio ponderado por fecha (compras antes que ventas del mismo día).
     * Un saldo inicial manual precede a las operaciones, sin inventarle una fecha.
     * El modo tolerante se conserva para mostrar historiales antiguos; los cambios
     * nuevos se validan estrictamente, sin recortar ventas.
     */
    fun summarize(
        symbol: String,
        trades: List<Trade>,
        opening: Holding? = null,
        strict: Boolean = false,
    ): TradeSummary {
        var shares = opening?.shares ?: 0.0
        var cost = opening?.cost ?: 0.0
        var realized = 0.0
        if (strict && opening != null) require(opening.symbol == symbol && shares > 0 && shares.isFinite() && cost > 0 && cost.isFinite()) {
            "Saldo inicial inválido"
        }
        trades.filter { it.symbol == symbol }.sortedWith(compareBy({ it.date }, { !it.buy })).forEach { t ->
            if (strict) {
                require(t.shares > 0 && t.shares.isFinite() && t.price > 0 && t.price.isFinite()) {
                    "Cantidad o precio inválido en una operación de $symbol"
                }
                require(runCatching { java.time.LocalDate.parse(t.date) }.isSuccess) {
                    "Fecha inválida en una operación de $symbol"
                }
            }
            if (t.buy) {
                val total = shares + t.shares
                cost = (shares / total) * cost + (t.shares / total) * t.price
                shares = total
            } else {
                // Tolera solo ruido de redondeo, no una sobreventa real.
                val tolerance = kotlin.math.abs(shares) * 1e-12
                require(!strict || t.shares <= shares + tolerance) {
                    "No tenés suficientes unidades de $symbol para la venta del ${t.date}"
                }
                val sold = minOf(t.shares, shares)
                realized += sold * (t.price - cost)
                shares -= sold
                if (shares <= tolerance) shares = 0.0
            }
            if (strict) require(shares.isFinite() && cost.isFinite() && realized.isFinite()) {
                "El resultado de la operación está fuera de rango"
            }
        }
        val holding = if (shares > 0.0) Holding(symbol, shares, cost) else null
        return TradeSummary(holding, realized)
    }

    fun toJson(trades: List<Trade>): String = JSONArray().apply {
        trades.forEach {
            put(
                JSONObject().put("id", it.id).put("symbol", it.symbol).put("date", it.date)
                    .put("shares", it.shares).put("price", it.price).put("buy", it.buy),
            )
        }
    }.toString()

    fun fromJson(json: String): List<Trade> {
        val array = JSONArray(json)
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                Trade(o.getString("id"), o.getString("symbol"), o.getString("date"), o.getDouble("shares"), o.getDouble("price"), o.getBoolean("buy"))
            }.getOrNull()
        }
    }
}
