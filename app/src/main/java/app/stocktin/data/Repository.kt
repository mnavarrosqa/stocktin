package app.stocktin.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Listas y últimas cotizaciones, guardadas en archivos de la app para que los widgets muestren
 * algo aunque no haya conexión. La app y los widgets comparten esta misma instancia.
 */
class Repository private constructor(private val context: Context) {

    private val listsFile = File(context.filesDir, "watchlists.json")
    private val quotesFile = File(context.filesDir, "quotes.json")
    private val alertsFile = File(context.filesDir, "alerts.json")
    private val holdingsFile = File(context.filesDir, "holdings.json")
    private val calendarFile = File(context.filesDir, "calendar.json")
    private val notesFile = File(context.filesDir, "notes.json")
    private val historyFile = File(context.filesDir, "history.json")
    private val tradesFile = File(context.filesDir, "trades.json")
    private val settings = Settings(context)
    private val refreshCoordinator = QuoteRefreshCoordinator(CoroutineScope(SupervisorJob() + Dispatchers.IO))

    private val userStore = UserDataStore(context.filesDir)
    private val loaded = runCatching { userStore.load() ?: userStore.loadLegacy() }
    // No pisar un archivo dañado con valores vacíos. La recuperación explícita sí está permitida.
    private val _dataReadError = MutableStateFlow(loaded.exceptionOrNull()?.let {
        "No se pudieron leer todos tus datos. Se muestran datos anteriores; recuperá una copia para volver a editarlos."
    })
    val dataReadError = _dataReadError.asStateFlow()
    private val _hasRecovery = MutableStateFlow(userStore.hasRecovery())
    val hasRecovery = _hasRecovery.asStateFlow()

    private var userData = loaded.getOrElse { fallbackLegacyData() }

    private val _lists = MutableStateFlow(userData.lists)
    val lists: StateFlow<List<Watchlist>> = _lists.asStateFlow()

    private val _quotes = MutableStateFlow(loadQuotes())
    val quotes: StateFlow<Map<String, Quote>> = _quotes.asStateFlow()

    private val _alerts = MutableStateFlow(userData.alerts)
    val alerts: StateFlow<List<Alert>> = _alerts.asStateFlow()

    private val _holdings = MutableStateFlow(userData.holdings.associateBy { it.symbol })
    val holdings: StateFlow<Map<String, Holding>> = _holdings.asStateFlow()

    private val _notes = MutableStateFlow(userData.notes)
    val notes: StateFlow<Map<String, String>> = _notes.asStateFlow()

    private val _history = MutableStateFlow(userData.history)
    val history: StateFlow<Map<String, Map<String, Double>>> = _history.asStateFlow()

    private val _trades = MutableStateFlow(userData.trades)
    val trades: StateFlow<List<Trade>> = _trades.asStateFlow()

    private val _openingHoldings = MutableStateFlow(userData.openingHoldings.associateBy { it.symbol })
    val openingHoldings = _openingHoldings.asStateFlow()

    private val _economy = MutableStateFlow(loadCalendar())
    /** La agenda económica de EE.UU. (Fed, inflación, empleo, PBI). */
    val economy: StateFlow<List<AgendaEvent>> = _economy.asStateFlow()

    private val _econ = MutableStateFlow<Map<AgendaKind, EconResult>>(emptyMap())
    /** Los últimos resultados de inflación, empleo, PBI y tasa de la Fed. */
    val econ: StateFlow<Map<AgendaKind, EconResult>> = _econ.asStateFlow()
    @Volatile private var econFetched = 0L
    private val _econLoading = MutableStateFlow(false)
    /** Se están trayendo los datos económicos. */
    val econLoading: StateFlow<Boolean> = _econLoading.asStateFlow()
    private val econLock = Mutex()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _lastRefresh = MutableStateFlow(settings.lastRefresh)
    /** Cuándo se trajeron cotizaciones por última vez (milisegundos). */
    val lastRefresh: StateFlow<Long> = _lastRefresh.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    fun list(id: String?): Watchlist? = _lists.value.firstOrNull { it.id == id } ?: _lists.value.firstOrNull()

    /** Todos los símbolos de todas las listas, sin repetir. */
    fun allSymbols(): List<String> = _lists.value.flatMap { it.symbols }.distinct()

    /** Trae las cotizaciones de [symbols] y distingue una respuesta parcial de una completa. */
    suspend fun refresh(symbols: List<String> = allSymbols()): Result<QuoteRefresh> {
        return refreshCoordinator.request(symbols.toSet(), ::refreshBatch)
    }

    private suspend fun refreshBatch(requested: Set<String>): Result<QuoteRefresh> {
        _refreshing.value = true
        return try {
            val incoming = YahooApi.quotes(requested.toList())
            val now = System.currentTimeMillis()
            val report = mergeQuotes(requested, incoming, now, markMissing = true)
            val active = (allSymbols() + _holdings.value.keys + _alerts.value.map { it.symbol }).toSet()
            if (report.complete && report.received.keys.containsAll(active)) {
                settings.lastRefresh = now
                _lastRefresh.value = now
            }
            _lastError.value = if (report.complete) null
                else "Actualización parcial: ${report.missing.size} sin respuesta"
            if (report.received.isEmpty()) Result.failure(java.io.IOException("No se recibieron cotizaciones válidas"))
            else Result.success(report)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Una caída total conserva los últimos valores pero los marca como caché.
            runCatching { mergeQuotes(requested, emptyList(), System.currentTimeMillis(), markMissing = true) }
            _lastError.value = e.message ?: "Sin conexión"
            Result.failure(e)
        } finally {
            _refreshing.value = false
        }
    }

    /** Unifica el dato recibido con la caché sin reemplazar precios por respuestas inválidas/antiguas. */
    @Synchronized
    private fun mergeQuotes(
        requested: Set<String>,
        incoming: List<Quote>,
        now: Long,
        markMissing: Boolean,
    ): QuoteRefresh {
        val old = _quotes.value
        val report = QuoteQuality.received(requested, old, incoming, now)
        val merged = QuoteQuality.merge(old, report, markMissing)
        if (merged != old) {
            // Guardar antes de publicar el nuevo estado.
            writeAtomically(quotesFile, Storage.quotesToJson(merged.values))
            _quotes.value = merged
        }
        return report
    }

    /** Cotizaciones de listas de movimientos o detalles: no alteran el estado de otros símbolos. */
    fun putQuotes(fresh: List<Quote>) {
        if (fresh.isEmpty()) return
        mergeQuotes(fresh.map { it.symbol }.toSet(), fresh, System.currentTimeMillis(), markMissing = false)
    }

    fun putQuote(quote: Quote) = putQuotes(listOf(quote))

    fun createList(name: String, symbols: List<String> = emptyList()): Watchlist {
        val list = Watchlist(UUID.randomUUID().toString().take(8), name.trim().ifEmpty { "Lista" }, symbols.distinct())
        editLists { it + list }
        return list
    }

    fun renameList(id: String, name: String) = editList(id) { it.copy(name = name.trim().ifEmpty { it.name }) }

    fun deleteList(id: String) = editLists { lists -> lists.filterNot { it.id == id }.ifEmpty { Storage.DEFAULT_LISTS } }

    fun addSymbol(listId: String, symbol: String) =
        editList(listId) { if (symbol in it.symbols) it else it.copy(symbols = it.symbols + symbol) }

    /** Deja los símbolos de la lista en el orden de [symbols] (después de arrastrar y soltar). */
    fun setOrder(listId: String, symbols: List<String>) = editList(listId) { list ->
        // Por las dudas, se conservan los que no vinieron y se descartan los que no estaban.
        val ordered = symbols.distinct().filter { it in list.symbols }
        list.copy(symbols = ordered + list.symbols.filterNot { it in ordered })
    }

    /** Vuelve a poner [symbol] en el lugar [index] (para deshacer un borrado). */
    fun insertSymbol(listId: String, symbol: String, index: Int) = editList(listId) {
        if (symbol in it.symbols) it else it.copy(symbols = it.symbols.toMutableList().apply { add(index.coerceIn(0, size), symbol) })
    }

    fun removeSymbol(listId: String, symbol: String) = editList(listId) { it.copy(symbols = it.symbols - symbol) }

    /** Mueve un símbolo [delta] lugares (negativo = para arriba). */
    fun moveSymbol(listId: String, symbol: String, delta: Int) = editList(listId) { list ->
        val from = list.symbols.indexOf(symbol)
        val to = (from + delta).coerceIn(0, list.symbols.lastIndex)
        if (from < 0 || from == to) return@editList list
        list.copy(symbols = list.symbols.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun moveList(id: String, delta: Int) = editLists { lists ->
        val from = lists.indexOfFirst { it.id == id }
        val to = (from + delta).coerceIn(0, lists.lastIndex)
        if (from < 0 || from == to) lists else lists.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun addAlert(symbol: String, target: Double, price: Double): Alert {
        val alert = Alert(UUID.randomUUID().toString().take(8), symbol, target, above = target >= price, System.currentTimeMillis())
        editAlerts { it + alert }
        return alert
    }

    /** Una señal: máximo o mínimo de 52 semanas, o cruce de la media de 200 días. */
    fun addSignalAlert(symbol: String, kind: AlertKind): Alert {
        val quote = _quotes.value[symbol]
        // Para el cruce: de qué lado de la media está hoy.
        val above = quote?.avg200?.let { quote.price >= it } ?: true
        val alert = Alert(UUID.randomUUID().toString().take(8), symbol, 0.0, above, System.currentTimeMillis(), kind)
        editAlerts { it + alert }
        return alert
    }

    /** Avisar cuando [symbol] se mueva más de [percent] % en el día. */
    fun addMoveAlert(symbol: String, percent: Double): Alert {
        val alert = Alert(
            UUID.randomUUID().toString().take(8), symbol, percent, above = true, System.currentTimeMillis(), AlertKind.DAY_MOVE,
        )
        editAlerts { it + alert }
        return alert
    }

    /** Vuelve a poner una alerta borrada (Deshacer). */
    fun restoreAlert(alert: Alert) = editAlerts { alerts -> if (alerts.any { it.id == alert.id }) alerts else alerts + alert }

    fun removeAlert(id: String) = editAlerts { alerts -> alerts.filterNot { it.id == id } }

    /**
     * Devuelve las alertas que se cumplieron con las últimas cotizaciones: las de precio se borran y
     * las de movimiento quedan marcadas para no volver a sonar hoy.
     */
    @Synchronized
    fun takeReachedAlerts(refresh: QuoteRefresh, now: Long = System.currentTimeMillis(), today: String = java.time.LocalDate.now().toString()): List<Pair<Alert, Quote>> {
        if (_dataReadError.value != null) return emptyList()
        val reached = Alerts.reachedFresh(_alerts.value, refresh, now, today)
        if (reached.isNotEmpty()) {
            val ids = reached.map { it.first.id }.toSet()
            editAlerts { alerts ->
                alerts.mapNotNull { a ->
                    when {
                        a.id !in ids -> a
                        a.kind == AlertKind.PRICE -> null
                        // El cruce de la media queda armado para el próximo cruce, del otro lado.
                        a.kind == AlertKind.MA200_CROSS -> a.copy(lastFired = today, above = !a.above)
                        else -> a.copy(lastFired = today)
                    }
                }
            }
        }
        return reached
    }

    /** Los símbolos que te importan para la agenda: los de tus listas y tu cartera. */
    fun mySymbols(): Set<String> = (allSymbols() + _holdings.value.keys).toSet()

    /** La agenda completa: la económica más los balances de tus símbolos. */
    fun agenda(): List<AgendaEvent> {
        val mine = mySymbols()
        return _economy.value + Agenda.earnings(_quotes.value.values.filter { it.symbol in mine })
    }

    /** Baja la agenda de GitHub (como mucho cada 12 horas) y la guarda para usarla sin conexión. */
    suspend fun refreshCalendar(force: Boolean = false) {
        val age = System.currentTimeMillis() - calendarFile.lastModified()
        if (!force && calendarFile.exists() && age < 12 * 60 * 60 * 1000L) return
        val text = runCatching { YahooApi.calendar() }.getOrNull() ?: return
        val events = runCatching { Agenda.parse(text) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return
        writeAtomically(calendarFile, text)
        _economy.value = events
    }

    /** Trae de FRED los últimos datos económicos (como mucho cada 3 horas). Si falla, quedan los de antes. */
    suspend fun refreshEcon(force: Boolean = false) = econLock.withLock {
        // Solo se espera 3 horas si están los cuatro datos: si faltó alguno, se vuelve a intentar.
        val complete = _econ.value.keys.containsAll(EconData.SERIES.keys)
        val elapsed = System.currentTimeMillis() - econFetched
        if (!force && elapsed < (if (complete) 3 * 60 * 60 * 1000L else 60_000L)) return@withLock
        econFetched = System.currentTimeMillis()
        _econLoading.value = true
        val since = java.time.LocalDate.now().minusYears(3).toString()
        val series = EconData.SERIES.values.flatten().associateWith { id ->
            // Un reintento por si se corta la conexión.
            runCatching { EconData.parseCsv(YahooApi.fred(id, since)) }
                .recoverCatching { EconData.parseCsv(YahooApi.fred(id, since)) }
                .getOrDefault(emptyList())
        }
        val results = listOfNotNull(
            runCatching { EconData.cpi(series.getValue("CPIAUCSL"), series.getValue("CPILFESL")) }.getOrNull(),
            runCatching { EconData.jobs(series.getValue("PAYEMS"), series.getValue("UNRATE")) }.getOrNull(),
            runCatching { EconData.gdp(series.getValue("A191RL1Q225SBEA")) }.getOrNull(),
            runCatching { EconData.fed(series.getValue("DFEDTARL"), series.getValue("DFEDTARU")) }.getOrNull(),
        )
        if (results.isNotEmpty()) _econ.value = _econ.value + results.associateBy { it.kind }
        _econLoading.value = false
    }

    /** La agenda guardada, o la que viene con la app si todavía no se bajó ninguna. */
    private fun loadCalendar(): List<AgendaEvent> =
        runCatching { Agenda.parse(calendarFile.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: runCatching { Agenda.parse(context.assets.open("calendar.json").bufferedReader().use { it.readText() }) }
                .getOrDefault(emptyList())

    /** Se publica el estado nuevo solo después de persistir toda la transacción. */
    private fun publish(data: BackupData) {
        userData = data
        _lists.value = data.lists
        _alerts.value = data.alerts
        _holdings.value = data.holdings.associateBy { it.symbol }
        _notes.value = data.notes
        _history.value = data.history
        _trades.value = data.trades
        _openingHoldings.value = data.openingHoldings.associateBy { it.symbol }
    }

    /** Llamar con el monitor del repositorio tomado. */
    private fun commitUserData(data: BackupData) {
        check(_dataReadError.value == null) { "Recuperá una copia para volver a editar tus datos" }
        if (data == userData) return
        userStore.save(data)
        publish(data)
    }

    @Synchronized
    fun setNote(symbol: String, text: String) {
        val updated = if (text.isBlank()) userData.notes - symbol else userData.notes + (symbol to text.trim())
        commitUserData(userData.copy(notes = updated))
    }

    /** Suma una compra o venta, guardando las operaciones y la posición juntas. */
    @Synchronized
    fun addTrade(trade: Trade) = commitUserData(PortfolioLedger.add(userData, trade))

    @Synchronized
    fun removeTrade(trade: Trade) = commitUserData(PortfolioLedger.remove(userData, trade))

    /** Anota lo que vale hoy la cartera (después de cada actualización). */
    @Synchronized
    fun recordHistory(refresh: QuoteRefresh, now: Long = System.currentTimeMillis()) {
        if (_dataReadError.value != null || !QuoteQuality.canRecord(userData.holdings, refresh, now)) return
        val totals = Portfolio.totals(userData.holdings, refresh.received)
        val values = totals.mapNotNull { t -> t.currency?.let { it to t.position.value } }.toMap()
        if (values.isEmpty()) return
        val updated = PortfolioHistory.record(userData.history, java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString(), values)
        if (updated != userData.history) commitUserData(userData.copy(history = updated))
    }

    @Synchronized
    fun exportBackup(): String {
        check(_dataReadError.value == null) { "No se pudieron leer todos tus datos; no se generó una copia incompleta" }
        return Backup.toJson(userData, java.time.OffsetDateTime.now().toString())
    }

    @Synchronized
    fun exportRecovery(): String = userStore.recoveryText()

    /** Reemplaza la instantánea completa, conservando una copia de recuperación de la anterior. */
    @Synchronized
    fun importBackup(data: BackupData): BackupData {
        userStore.restore(userData, data, preserveUnreadable = _dataReadError.value != null)
        publish(data)
        _dataReadError.value = null
        _hasRecovery.value = userStore.hasRecovery()
        return data
    }

    /** Solo las posiciones manuales son editables directamente. */
    @Synchronized
    fun setHolding(symbol: String, shares: Double, cost: Double) {
        require(symbol.isNotBlank() && shares.isFinite() && shares >= 0 && cost.isFinite() && (shares == 0.0 || cost > 0)) {
            "Ingresá una cantidad y un precio válidos"
        }
        require(userData.trades.none { it.symbol == symbol }) { "Editá las operaciones de esta posición" }
        val holdings = userData.holdings.filterNot { it.symbol == symbol } +
            listOfNotNull(Holding(symbol, shares, cost).takeIf { shares > 0 })
        commitUserData(userData.copy(holdings = holdings))
    }

    /** La migración antigua nunca cambia una posición calculada desde operaciones. */
    @Synchronized
    fun fixMistypedPesos(): List<Holding> {
        if (_dataReadError.value != null) return emptyList()
        val tradedSymbols = userData.trades.map { it.symbol }.toSet()
        val fixed = userData.holdings.filterNot { it.symbol in tradedSymbols }
            .mapNotNull { Portfolio.fixMistypedPesos(it, _quotes.value[it.symbol]) }
        if (fixed.isNotEmpty()) {
            val bySymbol = fixed.associateBy { it.symbol }
            commitUserData(userData.copy(holdings = userData.holdings.map { bySymbol[it.symbol] ?: it }))
        }
        return fixed
    }

    @Synchronized
    fun removeHolding(symbol: String) {
        require(userData.trades.none { it.symbol == symbol }) { "Editá las operaciones de esta posición" }
        commitUserData(userData.copy(holdings = userData.holdings.filterNot { it.symbol == symbol }))
    }

    @Synchronized
    private fun editAlerts(change: (List<Alert>) -> List<Alert>) =
        commitUserData(userData.copy(alerts = change(userData.alerts)))

    private fun editList(id: String, change: (Watchlist) -> Watchlist) =
        editLists { lists -> lists.map { if (it.id == id) change(it) else it } }

    @Synchronized
    private fun editLists(change: (List<Watchlist>) -> List<Watchlist>) =
        commitUserData(userData.copy(lists = change(userData.lists)))

    /** Solo para mostrar datos legibles en modo de recuperación; no permite editarlos. */
    private fun fallbackLegacyData(): BackupData = BackupData(
        lists = runCatching { Storage.listsFromJson(listsFile.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: Storage.DEFAULT_LISTS,
        holdings = runCatching { Portfolio.fromJson(holdingsFile.readText()) }.getOrDefault(emptyList()),
        alerts = runCatching { Alerts.fromJson(alertsFile.readText()) }.getOrDefault(emptyList()),
        notes = runCatching {
            val o = JSONObject(notesFile.readText())
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap()),
        trades = runCatching { Trades.fromJson(tradesFile.readText()) }.getOrDefault(emptyList()),
        history = runCatching { PortfolioHistory.fromJson(historyFile.readText()) }.getOrDefault(emptyMap()),
    )

    private fun loadQuotes(): Map<String, Quote> =
        runCatching { Storage.quotesFromJson(quotesFile.readText()) }.getOrDefault(emptyList()).associateBy { it.symbol }

    private fun writeAtomically(file: File, text: String) {
        UserDataStore.writeAtomically(file, text)
    }

    companion object {
        @Volatile
        private var instance: Repository? = null

        fun get(context: Context): Repository =
            instance ?: synchronized(this) { instance ?: Repository(context.applicationContext).also { instance = it } }
    }
}
