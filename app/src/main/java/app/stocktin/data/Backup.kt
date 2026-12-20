package app.stocktin.data

import org.json.JSONArray
import org.json.JSONObject

/** Todo lo que cargaste a mano: listas, cartera, alertas y notas. */
data class BackupData(
    val lists: List<Watchlist>,
    val holdings: List<Holding>,
    val alerts: List<Alert>,
    val notes: Map<String, String>,
    val trades: List<Trade> = emptyList(),
    /** Lo que valía la cartera cada día, por moneda. */
    val history: Map<String, Map<String, Double>> = emptyMap(),
    /** Posición manual anterior a las operaciones, sin fecha inventada. */
    val openingHoldings: List<Holding> = emptyList(),
)

/** La copia de seguridad: un archivo JSON para guardar en el teléfono, en Drive o donde quieras. */
object Backup {

    private const val APP = "stocktin"
    private const val VERSION = 2
    const val MAX_IMPORT_BYTES = 10 * 1024 * 1024

    fun toJson(data: BackupData, exportedAt: String): String = JSONObject()
        .put("app", APP)
        .put("version", VERSION)
        .put("exportedAt", exportedAt)
        .put("lists", JSONArray(Storage.listsToJson(data.lists)))
        .put("holdings", JSONArray(Portfolio.toJson(data.holdings)))
        .put("alerts", JSONArray(Alerts.toJson(data.alerts)))
        .put("notes", JSONObject(data.notes))
        .put("trades", JSONArray(Trades.toJson(data.trades)))
        .put("history", JSONObject(PortfolioHistory.toJson(data.history)))
        .put("openingHoldings", JSONArray(Portfolio.toJson(data.openingHoldings)))
        .toString(2)

    /** Lee y valida la copia completa antes de tocar los datos locales. */
    fun fromJson(text: String): BackupData {
        val o = runCatching { JSONObject(text) }.getOrElse { error("El archivo no es una copia de Stocktin") }
        require(o.opt("app") == APP) { "El archivo no es una copia de Stocktin" }
        val version = o.opt("version") as? Number
        require(version != null && version.toDouble() in listOf(1.0, VERSION.toDouble())) {
            "La versión de la copia no es compatible con Stocktin"
        }
        val old = version.toInt() == 1
        fun array(key: String, optionalBeforeV2: Boolean = false): JSONArray =
            if (old && optionalBeforeV2 && !o.has(key)) JSONArray()
            else o.optJSONArray(key) ?: throw IllegalArgumentException("La copia está incompleta: $key")
        fun obj(key: String, optionalBeforeV2: Boolean = false): JSONObject =
            if (old && optionalBeforeV2 && !o.has(key)) JSONObject()
            else o.optJSONObject(key) ?: throw IllegalArgumentException("La copia está incompleta: $key")
        fun <T> entries(key: String, optionalBeforeV2: Boolean = false, parse: (JSONObject) -> T): List<T> {
            val arr = array(key, optionalBeforeV2)
            return (0 until arr.length()).map { i ->
                runCatching { parse(arr.getJSONObject(i)) }.getOrElse {
                    throw IllegalArgumentException("Registro inválido en $key (número ${i + 1})", it)
                }
            }
        }
        fun <T> unique(items: List<T>, key: String, id: (T) -> String): List<T> {
            require(items.map(id).distinct().size == items.size) { "Hay registros duplicados en $key" }
            return items
        }
        fun string(value: Any?, allowBlank: Boolean = false): String {
            require(value is String && (allowBlank || value.isNotBlank()))
            return value
        }
        fun number(value: Any?, positive: Boolean = false): Double {
            require(value is Number)
            val n = value.toDouble()
            require(n.isFinite() && (!positive || n > 0))
            return n
        }
        fun holding(item: JSONObject) =
            Holding(string(item.get("symbol")), number(item.get("shares"), true), number(item.get("cost"), true))
        fun day(value: Any?): String = string(value).also { java.time.LocalDate.parse(it) }
        fun flag(value: Any?): Boolean {
            require(value is Boolean)
            return value
        }
        val lists = unique(entries("lists") { item ->
            val symbols = item.getJSONArray("symbols")
            val names = (0 until symbols.length()).map { string(symbols.get(it)) }
            require(names.distinct().size == names.size)
            Watchlist(string(item.get("id")), string(item.get("name")), names)
        }, "listas", Watchlist::id)
        require(lists.isNotEmpty()) { "La copia no contiene ninguna lista" }

        val holdings = unique(entries("holdings", parse = ::holding), "cartera", Holding::symbol)
        val alerts = unique(entries("alerts") { item ->
            val kind = if (old && !item.has("kind")) AlertKind.PRICE
                else AlertKind.valueOf(string(item.get("kind")))
            val target = number(item.get("target"))
            require(if (kind == AlertKind.PRICE || kind == AlertKind.DAY_MOVE) target > 0 else target >= 0)
            val created = number(item.get("created")).also { require(it >= 0 && it == kotlin.math.floor(it)) }.toLong()
            Alert(
                string(item.get("id")), string(item.get("symbol")), target, flag(item.get("above")), created, kind,
                if (item.has("lastFired") && !item.isNull("lastFired")) day(item.get("lastFired")) else null,
            )
        }, "alertas", Alert::id)
        val notes = obj("notes").let { n -> n.keys().asSequence().associateWith { key -> string(n.get(key), allowBlank = true) } }
        val trades = unique(entries("trades", optionalBeforeV2 = true) { item ->
            Trade(
                string(item.get("id")), string(item.get("symbol")), day(item.get("date")),
                number(item.get("shares"), true), number(item.get("price"), true), flag(item.get("buy")),
            )
        }, "operaciones", Trade::id)
        val history = obj("history", optionalBeforeV2 = true).let { h ->
            h.keys().asSequence().associateWith { date ->
                day(date)
                val values = h.getJSONObject(date)
                values.keys().asSequence().associateWith { number(values.get(it)) }
            }
        }
        val opening = unique(entries("openingHoldings", optionalBeforeV2 = true, parse = ::holding), "saldo inicial", Holding::symbol)
        require(opening.all { base -> trades.any { it.symbol == base.symbol } }) { "Hay saldos iniciales sin operaciones" }
        // Las copias antiguas pueden tener operaciones históricas inconsistentes. No se recalculan
        // ni se descartan durante una importación; toda operación nueva sí se valida.
        return BackupData(lists, holdings, alerts, notes, trades, history, opening)
    }

    /** Limita memoria: incluso proveedores de archivos que no informan su tamaño. */
    fun readImport(input: java.io.InputStream): BackupData {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(out.size() + count <= MAX_IMPORT_BYTES) { "La copia supera los 10 MB" }
            out.write(buffer, 0, count)
        }
        return fromJson(out.toByteArray().decodeToString(throwOnInvalidSequence = true))
    }

    /** "3 listas, 5 posiciones, 2 alertas y 4 notas". */
    fun summary(data: BackupData): String {
        fun n(count: Int, one: String, many: String) = "$count ${if (count == 1) one else many}"
        val parts = listOf(
            n(data.lists.size, "lista", "listas"),
            n(data.holdings.size, "posición", "posiciones"),
            n(data.alerts.size, "alerta", "alertas"),
            n(data.notes.size, "nota", "notas"),
        ) + listOfNotNull(
            data.trades.size.takeIf { it > 0 }?.let { n(it, "operación", "operaciones") },
            data.history.size.takeIf { it > 0 }?.let { n(it, "día de historial", "días de historial") },
        )
        return parts.dropLast(1).joinToString(", ") + " y " + parts.last()
    }
}
