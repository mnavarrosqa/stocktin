package app.stocktin.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.stocktin.data.AgendaEvent
import app.stocktin.data.Backup
import app.stocktin.data.BackupData
import app.stocktin.data.AgendaInfo
import app.stocktin.data.Alert
import app.stocktin.data.AlertKind
import app.stocktin.data.Chart
import app.stocktin.data.Dollar
import app.stocktin.data.Format
import app.stocktin.data.ChartCompare
import app.stocktin.data.CompanyInfo
import app.stocktin.data.ChartRange
import app.stocktin.data.MARKET_SYMBOLS
import app.stocktin.data.Movers
import app.stocktin.data.Quote
import app.stocktin.data.STRIP_SYMBOLS
import app.stocktin.data.NewsItem
import app.stocktin.data.SortMode
import app.stocktin.data.Trade
import app.stocktin.data.SuggestedList
import app.stocktin.data.Repository
import app.stocktin.data.SearchResult
import app.stocktin.data.Settings
import app.stocktin.data.YahooApi
import app.stocktin.update.Release
import app.stocktin.update.Updater
import app.stocktin.widget.RefreshScheduler
import app.stocktin.widget.Widgets
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Pestañas de la barra de abajo. */
enum class Tab(val label: String) {
    LISTS("Listas"),
    MARKETS("Mercados"),
    PORTFOLIO("Cartera"),
    SETTINGS("Ajustes"),
}

/** Pantallas que se abren encima de las pestañas. */
sealed interface Screen {
    data object Search : Screen
    data class Detail(val symbol: String) : Screen
}

sealed interface UpdateState {
    val release: Release

    data class Available(override val release: Release) : UpdateState
    /** Bajando el APK; [progress] es null mientras no se sabe el tamaño. */
    data class Downloading(override val release: Release, val progress: Float?) : UpdateState
    /** Bajada: Android está mostrando "¿Actualizar Stocktin?". */
    data class Installing(override val release: Release) : UpdateState
}

/** Un aviso abajo de la pantalla, con un botón opcional (por ejemplo, Deshacer). */
data class Message(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null)

data class ChartState(
    val symbol: String,
    val range: ChartRange = ChartRange.DAY,
    val chart: Chart? = null,
    val loading: Boolean = true,
    val error: String? = null,
    /** El índice de referencia en el mismo rango, si se está comparando. */
    val benchmark: Chart? = null,
    /** En 1D, el mismo día con pre-apertura y post-cierre. */
    val extended: Chart? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = Repository.get(app)
    private val settings = Settings(app)
    private val updater = Updater(app)
    val isQa = !updater.supportsSelfUpdate

    val lists = repository.lists
    val quotes = repository.quotes
    val alerts = repository.alerts
    val holdings = repository.holdings
    val econ = repository.econ
    val notes = repository.notes
    val history = repository.history
    val trades = repository.trades

    val openingHoldings = repository.openingHoldings
    val dataReadError = repository.dataReadError
    val hasRecovery = repository.hasRecovery

    /** No mostrar éxito ni cerrar un editor si no se pudo guardar. */
    private inline fun <T> userEdit(block: () -> T): T? =
        try {
            block()
        } catch (e: Exception) {
            showMessage(editError(e))
            null
        }

    private fun editError(e: Exception): String =
        if (e is IllegalArgumentException || e is IllegalStateException) e.message ?: "No se pudo guardar el cambio"
        else "No se pudo guardar el cambio. Tus datos anteriores quedaron intactos."

    fun addTrade(symbol: String, date: String, shares: Double, price: Double, buy: Boolean): String? {
        return try {
            repository.addTrade(Trade(java.util.UUID.randomUUID().toString().take(8), symbol, date, shares, price, buy))
            ensureQuotes(listOf(symbol))
            widgetsChanged()
            null
        } catch (e: Exception) {
            editError(e)
        }
    }

    fun removeTrade(trade: Trade): String? {
        return try {
            repository.removeTrade(trade)
            widgetsChanged()
            _message.value = Message("Operación borrada", "Deshacer") {
                if (userEdit { repository.addTrade(trade) } != null) widgetsChanged()
            }
            null
        } catch (e: Exception) {
            editError(e)
        }
    }

    fun setNote(symbol: String, text: String) {
        userEdit { repository.setNote(symbol, text) }
    }

    /** Escribe la copia de seguridad en el archivo que eligió el usuario. */
    fun exportBackup(uri: android.net.Uri, recovery: Boolean = false) {
        viewModelScope.launch {
            runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val text = if (recovery) repository.exportRecovery() else repository.exportBackup()
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }
            }.onSuccess { showMessage("Copia guardada. Guardala en Drive o mandátela para no perderla.") }
                .onFailure { showMessage(it.message ?: "No se pudo guardar la copia") }
        }
    }

    private val _backupPreview = MutableStateFlow<BackupData?>(null)
    val backupPreview = _backupPreview.asStateFlow()
    private val _backupBusy = MutableStateFlow(false)
    val backupBusy = _backupBusy.asStateFlow()

    /** Valida y muestra los conteos antes de pedir confirmación. */
    fun prepareBackup(uri: android.net.Uri) {
        if (_backupBusy.value) return
        _backupPreview.value = null
        _backupBusy.value = true
        viewModelScope.launch {
            try {
                _backupPreview.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)!!.use(Backup::readImport)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(e.message ?: "No se pudo leer la copia")
            } finally {
                _backupBusy.value = false
            }
        }
    }

    fun cancelBackup() {
        if (!_backupBusy.value) _backupPreview.value = null
    }

    fun confirmBackup() {
        val preview = _backupPreview.value ?: return
        if (_backupBusy.value) return
        _backupBusy.value = true
        viewModelScope.launch {
            try {
                val data = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { repository.importBackup(preview) }
                _backupPreview.value = null
                selectList(data.lists.first().id)
                widgetsChanged()
                refresh(quiet = true)
                showMessage("Listo: recuperamos ${Backup.summary(data)}")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(e.message ?: "No se pudo recuperar la copia")
                _backupPreview.value = null
            } finally {
                _backupBusy.value = false
            }
        }
    }
    val econLoading = repository.econLoading

    fun retryEcon() {
        viewModelScope.launch { repository.refreshEcon(force = true) }
    }

    /** Lo que viene: la Fed, datos de EE.UU. y balances de tus símbolos. */
    val agenda: StateFlow<List<AgendaEvent>> =
        combine(repository.economy, repository.quotes, repository.lists, repository.holdings) { _, _, _, _ -> repository.agenda() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, repository.agenda())

    private val _agendaNotifications = MutableStateFlow(settings.agendaNotifications)
    val agendaNotifications: StateFlow<Boolean> = _agendaNotifications.asStateFlow()

    private val _eventNews = MutableStateFlow<Pair<String, List<NewsItem>?>?>(null)
    /** Las noticias del evento de la agenda que está abierto (la búsqueda y sus resultados). */
    val eventNews: StateFlow<Pair<String, List<NewsItem>?>?> = _eventNews.asStateFlow()

    /** Al abrir un evento de la agenda: sus noticias y las cotizaciones de lo que conviene mirar. */
    fun openEvent(event: AgendaEvent) {
        viewModelScope.launch { repository.refreshEcon() }
        val query = AgendaInfo.newsQuery(event)
        val symbols = AgendaInfo.watch(event).map { it.first }
        viewModelScope.launch { repository.refresh(symbols) }
        if (_eventNews.value?.first == query && _eventNews.value?.second != null) return
        _eventNews.value = query to null
        viewModelScope.launch {
            _eventNews.value = query to runCatching { YahooApi.news(query) }.getOrDefault(emptyList())
        }
    }

    fun setAgendaNotifications(enabled: Boolean) {
        settings.agendaNotifications = enabled
        _agendaNotifications.value = enabled
    }
    val refreshing = repository.refreshing
    val lastRefresh = repository.lastRefresh
    val lastError = repository.lastError

    private val _currentList = MutableStateFlow(repository.list(settings.currentList)?.id ?: "")
    val currentList: StateFlow<String> = _currentList.asStateFlow()

    private val _tab = MutableStateFlow(Tab.LISTS)
    val tab: StateFlow<Tab> = _tab.asStateFlow()

    /** Pantallas abiertas encima de la pestaña (vacía = solo la pestaña). */
    private val _stack = MutableStateFlow<List<Screen>>(emptyList())
    val screen: StateFlow<List<Screen>> = _stack.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val _results = MutableStateFlow<List<SearchResult>>(emptyList())
    val results: StateFlow<List<SearchResult>> = _results.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()
    private var searchJob: Job? = null

    private val _chart = MutableStateFlow<ChartState?>(null)
    val chart: StateFlow<ChartState?> = _chart.asStateFlow()
    private var chartJob: Job? = null

    private val _showValue = MutableStateFlow(settings.showChangeValue)
    val showValue: StateFlow<Boolean> = _showValue.asStateFlow()

    private val _refreshMinutes = MutableStateFlow(settings.refreshMinutes)
    val refreshMinutes: StateFlow<Int> = _refreshMinutes.asStateFlow()

    private val _saveBattery = MutableStateFlow(settings.saveBatteryWhenClosed)
    val saveBattery: StateFlow<Boolean> = _saveBattery.asStateFlow()

    private val _autoCheckUpdates = MutableStateFlow(!isQa && settings.autoCheckUpdates)
    val autoCheckUpdates: StateFlow<Boolean> = _autoCheckUpdates.asStateFlow()

    private val _update = MutableStateFlow<UpdateState?>(null)
    val update: StateFlow<UpdateState?> = _update.asStateFlow()

    private val _checkingUpdates = MutableStateFlow(false)
    val checkingUpdates: StateFlow<Boolean> = _checkingUpdates.asStateFlow()

    /** Mostrar el aviso de versión nueva (solo la primera vez que se encuentra). */
    private val _lastUpdateCheck = MutableStateFlow(settings.lastUpdateCheck)
    val lastUpdateCheck: StateFlow<Long> = _lastUpdateCheck.asStateFlow()

    /** Novedades de la versión recién instalada, para mostrarlas una vez. */
    private val _whatsNew = MutableStateFlow<Release?>(null)
    val whatsNew: StateFlow<Release?> = _whatsNew.asStateFlow()

    /** Historial de versiones (null mientras carga). */
    private val _releases = MutableStateFlow<List<Release>?>(null)
    val releases: StateFlow<List<Release>?> = _releases.asStateFlow()

    private val _themeMode = MutableStateFlow(settings.themeMode)
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _dynamicColor = MutableStateFlow(settings.dynamicColor)
    val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()

    private var downloadJob: Job? = null

    private val _updateDialog = MutableStateFlow(false)
    val updateDialog: StateFlow<Boolean> = _updateDialog.asStateFlow()

    val installedVersion: String = runCatching { updater.installedVersionName }.getOrDefault("")

    private val _message = MutableStateFlow<Message?>(null)
    val message: StateFlow<Message?> = _message.asStateFlow()

    private val _sortMode = MutableStateFlow(SortMode.from(settings.sortMode))
    val sortMode: StateFlow<SortMode> = _sortMode.asStateFlow()

    /** Noticias del símbolo abierto (null mientras cargan). */
    private val _news = MutableStateFlow<Pair<String, List<NewsItem>?>?>(null)
    val news: StateFlow<Pair<String, List<NewsItem>?>?> = _news.asStateFlow()
    private var newsJob: Job? = null

    /** Las que más suben, bajan o se operan hoy (vacío mientras cargan). */
    private val _movers = MutableStateFlow<Map<Movers, List<Quote>>>(emptyMap())
    val movers: StateFlow<Map<Movers, List<Quote>>> = _movers.asStateFlow()

    private val _moversKind = MutableStateFlow(Movers.GAINERS)
    val moversKind: StateFlow<Movers> = _moversKind.asStateFlow()

    /** La hora, para las cuentas regresivas (se renueva cada pocos segundos). */
    private val _now = MutableStateFlow(System.currentTimeMillis())
    val now: StateFlow<Long> = _now.asStateFlow()

    private val _trending = MutableStateFlow<List<String>>(emptyList())
    val trending: StateFlow<List<String>> = _trending.asStateFlow()

    private val _recent = MutableStateFlow(settings.recentSearches)
    val recent: StateFlow<List<String>> = _recent.asStateFlow()

    /** La app está a la vista (entre onStart y onStop). */
    @Volatile
    private var foreground = false

    /** Al volver a la app se actualiza enseguida, sin esperar la próxima vuelta del ciclo. */
    fun setForeground(visible: Boolean) {
        foreground = visible
        // Si se volvió del instalador sin actualizar (se canceló), se puede volver a intentar.
        val state = _update.value
        if (visible && state is UpdateState.Installing) _update.value = UpdateState.Available(state.release)
        if (visible && System.currentTimeMillis() - lastAttempt > LIVE_REFRESH_MS) {
            refresh(quiet = true)
        }
    }

    private var lastAttempt = 0L

    init {
        RefreshScheduler.schedule(app)
        viewModelScope.launch { repository.refreshCalendar() }
        // Con las cotizaciones guardadas ya se pueden corregir los promedios en pesos mal leídos.
        fixMistypedPesos()
        dataReadError.value?.let(::showMessage)
        if (!isQa) {
            afterUpdate()
            if (settings.autoCheckUpdates && System.currentTimeMillis() - settings.lastUpdateCheck > UPDATE_CHECK_INTERVAL_MS) {
                checkForUpdates(manual = false)
            }
        }
        // Con la app a la vista, los precios se actualizan solos cada medio minuto.
        viewModelScope.launch {
            while (isActive) {
                if (foreground && System.currentTimeMillis() - lastAttempt > LIVE_REFRESH_MS) {
                    refresh(quiet = true)
                }
                _now.value = System.currentTimeMillis()
                delay(5_000)
            }
        }
    }

    fun refresh(quiet: Boolean = false) {
        lastAttempt = System.currentTimeMillis()
        if (quiet && refreshing.value) return
        val markets = _tab.value == Tab.MARKETS
        val extra = STRIP_SYMBOLS.map { it.first } + if (markets) MARKET_SYMBOLS + Dollar.SYMBOLS else emptyList()
        if (markets) loadMovers(_moversKind.value)
        viewModelScope.launch {
            val result = Widgets.refresh(getApplication(), extra = extra)
            if (!quiet) {
                if (result.isFailure) showMessage("No se pudo actualizar. Revisá la conexión.")
                else result.getOrNull()?.takeIf { !it.complete }?.let {
                    showMessage("Actualización parcial: ${it.missing.size} símbolos sin cotización nueva")
                }
            }
            fixMistypedPesos()
        }
    }

    fun refreshMarkets() {
        viewModelScope.launch { repository.refresh((MARKET_SYMBOLS + Dollar.SYMBOLS).distinct()) }
        loadMovers(_moversKind.value)
    }

    fun setMoversKind(kind: Movers) {
        _moversKind.value = kind
        if (_movers.value[kind] == null) loadMovers(kind)
    }

    private val moversAttempts = mutableMapOf<Movers, Long>()
    private val moversLoading = mutableSetOf<Movers>()

    private fun loadMovers(kind: Movers) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (kind in moversLoading || moversAttempts[kind]?.let { now - it < 120_000 } == true) return
        moversAttempts[kind] = now
        moversLoading.add(kind)
        viewModelScope.launch {
            try {
                val list = YahooApi.movers(kind)
                _movers.update { it + (kind to list) }
                repository.putQuotes(list)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { /* conservar los últimos movimientos */ }
            finally { moversLoading.remove(kind) }
        }
    }

    // Navegación

    fun selectTab(tab: Tab) {
        _tab.value = tab
        _stack.value = emptyList()
        if (tab == Tab.MARKETS) viewModelScope.launch { repository.refreshEcon() }
        if (tab == Tab.MARKETS && ((MARKET_SYMBOLS + Dollar.SYMBOLS).any { repository.quotes.value[it] == null } || _movers.value.isEmpty())) {
            refreshMarkets()
        }
    }

    fun open(screen: Screen) {
        // Un detalle reemplaza al anterior en vez de apilarse (en pantallas anchas se ve al lado).
        _stack.update { stack -> (if (screen is Screen.Detail) stack.filterNot { it is Screen.Detail } else stack) + screen }
        if (screen is Screen.Detail) loadDetail(screen.symbol)
        if (screen is Screen.Search) {
            _query.value = ""
            _results.value = emptyList()
            if (_trending.value.isEmpty()) loadTrending()
        }
    }

    /** Vuelve atrás; devuelve false si ya estaba en el inicio. */
    fun back(): Boolean {
        val stack = _stack.value
        if (stack.isEmpty()) {
            if (_tab.value == Tab.LISTS) return false
            _tab.value = Tab.LISTS
            return true
        }
        _stack.value = stack.dropLast(1)
        (stack.dropLast(1).lastOrNull() as? Screen.Detail)?.let { loadDetail(it.symbol) }
        return true
    }

    /** Desde un widget: abre el detalle de [symbol] encima de las listas. */
    fun openFromWidget(symbol: String) {
        _tab.value = Tab.LISTS
        _stack.value = emptyList()
        open(Screen.Detail(symbol))
    }

    // Listas

    fun selectList(id: String) {
        _currentList.value = id
        settings.currentList = id
    }

    fun createList(name: String) {
        val list = userEdit { repository.createList(name) } ?: return
        selectList(list.id)
        widgetsChanged()
    }

    /** Al abrir una lista sugerida: se traen sus cotizaciones para mostrarla. */
    fun previewSuggested(list: SuggestedList) = ensureQuotes(list.symbols)

    /** Trae las cotizaciones que todavía no hay (por ejemplo, la de un CEDEAR). */
    fun ensureQuotes(symbols: List<String>) {
        val missing = symbols.filter { repository.quotes.value[it] == null }
        if (missing.isNotEmpty()) viewModelScope.launch { repository.refresh(missing) }
    }

    /** Arma una lista sugerida y la abre. */
    fun addSuggested(list: SuggestedList) {
        val created = userEdit { repository.createList(list.name, list.symbols) } ?: return
        selectList(created.id)
        widgetsChanged()
        viewModelScope.launch { repository.refresh(list.symbols) }
        showMessage("Listo: armamos \"${list.name}\" con ${list.symbols.size} símbolos")
    }

    fun renameList(id: String, name: String) {
        if (userEdit { repository.renameList(id, name) } == null) return
        widgetsChanged()
    }

    fun deleteList(id: String) {
        if (userEdit { repository.deleteList(id) } == null) return
        if (_currentList.value == id) selectList(repository.lists.value.first().id)
        widgetsChanged()
    }

    fun moveList(id: String, delta: Int) { userEdit { repository.moveList(id, delta) } }

    fun toggleSymbol(symbol: String, listId: String = _currentList.value) {
        val list = repository.list(listId) ?: return
        if (symbol in list.symbols) {
            removeSymbol(symbol, list.id)
        } else {
            if (userEdit { repository.addSymbol(list.id, symbol) } == null) return
            rememberSearch(symbol)
            if (repository.quotes.value[symbol] == null) {
                viewModelScope.launch { repository.refresh(listOf(symbol)) }
            }
            _message.value = Message("$symbol agregado a ${list.name}", "Deshacer") {
                if (userEdit { repository.removeSymbol(list.id, symbol) } != null) widgetsChanged()
            }
            widgetsChanged()
        }
    }

    /** Saca [symbol] de la lista, con la opción de deshacerlo. */
    fun removeSymbol(symbol: String, listId: String = _currentList.value) {
        val list = repository.list(listId) ?: return
        val index = list.symbols.indexOf(symbol).takeIf { it >= 0 } ?: return
        if (userEdit { repository.removeSymbol(list.id, symbol) } == null) return
        _message.value = Message("$symbol quitado de ${list.name}", "Deshacer") {
            if (userEdit { repository.insertSymbol(list.id, symbol, index) } != null) widgetsChanged()
        }
        widgetsChanged()
    }

    /** Nuevo orden de la lista actual, arrastrando y soltando: pasa a orden personalizado. */
    fun setOrder(symbols: List<String>) {
        if (userEdit { repository.setOrder(_currentList.value, symbols) } == null) return
        setSortMode(SortMode.CUSTOM)
        widgetsChanged()
    }

    fun setSortMode(mode: SortMode) {
        settings.sortMode = mode.name
        _sortMode.value = mode
    }

    /** Guarda [symbol] entre las búsquedas recientes. */
    fun rememberSearch(symbol: String) {
        val updated = (listOf(symbol) + _recent.value.filterNot { it == symbol }).take(8)
        settings.recentSearches = updated
        _recent.value = updated
    }

    fun clearRecent() {
        settings.recentSearches = emptyList()
        _recent.value = emptyList()
    }

    private fun loadTrending() {
        viewModelScope.launch {
            val symbols = runCatching { YahooApi.trending() }.getOrDefault(emptyList())
            _trending.value = symbols
            repository.refresh(symbols.filter { repository.quotes.value[it] == null })
        }
    }

    fun moveSymbol(symbol: String, delta: Int) {
        if (userEdit { repository.moveSymbol(_currentList.value, symbol, delta) } == null) return
        widgetsChanged()
    }

    private fun widgetsChanged() {
        viewModelScope.launch { Widgets.updateAll(getApplication()) }
    }

    // Búsqueda

    fun setQuery(text: String) {
        _query.value = text
        searchJob?.cancel()
        if (text.isBlank()) {
            _results.value = emptyList()
            _searching.value = false
            return
        }
        searchJob = viewModelScope.launch {
            delay(300)
            _searching.value = true
            val found = runCatching { YahooApi.search(text) }.getOrElse { emptyList() }
            // Si mientras tanto se escribió otra cosa, este resultado ya no va.
            ensureActive()
            _results.value = found
            _searching.value = false
        }
    }

    // Detalle

    fun setRange(range: ChartRange) {
        val symbol = _chart.value?.symbol ?: return
        loadChart(symbol, range)
    }

    private fun loadDetail(symbol: String) {
        if (_news.value?.first != symbol) {
            newsJob?.cancel()
            _news.value = symbol to null
            newsJob = viewModelScope.launch {
                val items = runCatching { YahooApi.news(symbol) }.getOrDefault(emptyList())
                ensureActive()
                _news.value = symbol to items
            }
        }
        loadChart(symbol, _chart.value?.takeIf { it.symbol == symbol }?.range ?: ChartRange.DAY)
        loadCompany(symbol)
        if (repository.quotes.value[symbol] == null) {
            viewModelScope.launch { repository.refresh(listOf(symbol)) }
        }
    }

    /** Lo que se sabe de la empresa abierta en el detalle (null mientras carga o si no hay). */
    private val _company = MutableStateFlow<Pair<String, CompanyInfo?>?>(null)
    val company: StateFlow<Pair<String, CompanyInfo?>?> = _company.asStateFlow()
    private var companyJob: Job? = null

    private fun loadCompany(symbol: String) {
        if (_company.value?.first == symbol) return
        companyJob?.cancel()
        _company.value = symbol to null
        // Solo acciones: los índices, monedas y cripto no tienen perfil ni balances.
        if (symbol.any { it in "^=" } || symbol.endsWith("-USD")) return
        companyJob = viewModelScope.launch {
            val info = runCatching { YahooApi.company(symbol) }.getOrNull()
            ensureActive()
            _company.value = symbol to info
        }
    }

    private val _candles = MutableStateFlow(settings.candles)
    val candles: StateFlow<Boolean> = _candles.asStateFlow()
    private val _averages = MutableStateFlow(settings.averages)
    val averages: StateFlow<Boolean> = _averages.asStateFlow()

    fun setCandles(enabled: Boolean) {
        settings.candles = enabled
        _candles.value = enabled
    }

    fun setAverages(enabled: Boolean) {
        settings.averages = enabled
        _averages.value = enabled
    }

    private val _compare = MutableStateFlow(false)
    /** Comparar el gráfico del detalle con su índice (S&P 500 o Merval). */
    val compare: StateFlow<Boolean> = _compare.asStateFlow()

    fun setCompare(enabled: Boolean) {
        _compare.value = enabled
        val state = _chart.value ?: return
        loadChart(state.symbol, state.range)
    }

    private fun loadChart(symbol: String, range: ChartRange) {
        chartJob?.cancel()
        val old = _chart.value?.takeIf { it.symbol == symbol && it.range == range }
        _chart.value = ChartState(symbol, range, chart = old?.chart, benchmark = old?.benchmark, extended = old?.extended)
        val benchmark = ChartCompare.benchmarkFor(symbol)?.first?.takeIf { _compare.value }
        chartJob = viewModelScope.launch {
            val other = benchmark?.let { async { runCatching { YahooApi.chart(it, range) }.getOrNull() } }
            val extended = if (range == ChartRange.DAY) async { runCatching { YahooApi.chartExtended(symbol) }.getOrNull() } else null
            val loaded = runCatching { YahooApi.chart(symbol, range) }
            // Si se cambió de rango o de símbolo mientras cargaba, este pedido se descarta: sin esto,
            // el pedido viejo podía pisar al nuevo con un "No se pudo cargar el gráfico".
            ensureActive()
            _chart.value = loaded.fold(
                onSuccess = { ChartState(symbol, range, it, loading = false, benchmark = other?.await(), extended = extended?.await()) },
                onFailure = { ChartState(symbol, range, null, loading = false, error = "No se pudo cargar el gráfico") },
            )
        }
    }

    /** Por qué no se pudo hablar con GitHub, sin echarle la culpa a la conexión si no es eso. */
    private fun updateError(error: Throwable): String = when (error) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException ->
            "No se pudo buscar actualizaciones: no hay conexión con GitHub."
        is app.stocktin.update.Updater.RateLimited ->
            "GitHub está limitando las consultas. Probá de nuevo en un rato."
        else -> "No se pudo buscar actualizaciones (${error.message ?: "error de GitHub"})."
    }

    // Ajustes

    fun setShowValue(value: Boolean) {
        settings.showChangeValue = value
        _showValue.value = value
    }

    fun setRefreshMinutes(minutes: Int) {
        settings.refreshMinutes = minutes
        _refreshMinutes.value = minutes
        RefreshScheduler.schedule(getApplication())
    }

    fun setSaveBattery(enabled: Boolean) {
        settings.saveBatteryWhenClosed = enabled
        _saveBattery.value = enabled
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        if (isQa) return
        settings.autoCheckUpdates = enabled
        _autoCheckUpdates.value = enabled
    }

    /** Crea una alerta para cuando [symbol] llegue a [target] (sube o baja según el precio de ahora). */
    fun addAlert(symbol: String, target: Double) {
        val price = repository.quotes.value[symbol]?.price ?: return
        val alert = userEdit { repository.addAlert(symbol, target, price) } ?: return
        showMessage("Te avisamos cuando $symbol ${if (alert.above) "suba" else "baje"} a ${Format.price(target)}")
    }

    fun addSignalAlert(symbol: String, kind: AlertKind) {
        if (userEdit { repository.addSignalAlert(symbol, kind) } == null) return
        showMessage(
            when (kind) {
                AlertKind.YEAR_HIGH -> "Te avisamos cuando $symbol toque su máximo del año"
                AlertKind.YEAR_LOW -> "Te avisamos cuando $symbol toque su mínimo del año"
                else -> "Te avisamos cuando $symbol cruce su media de 200 días"
            },
        )
    }

    fun addMoveAlert(symbol: String, percent: Double) {
        if (userEdit { repository.addMoveAlert(symbol, percent) } == null) return
        showMessage("Te avisamos cuando $symbol se mueva más de ${Format.percent(percent).removePrefix("+")} en un día")
    }

    fun removeAlert(alert: Alert) {
        if (userEdit { repository.removeAlert(alert.id) } == null) return
        _message.value = Message("Alerta de ${alert.symbol} borrada", "Deshacer") {
            userEdit { repository.restoreAlert(alert) }
            Unit
        }
    }

    private val _appLock = MutableStateFlow(settings.appLock)
    /** Pedir huella o PIN al abrir. */
    val appLock: StateFlow<Boolean> = _appLock.asStateFlow()

    fun setAppLock(enabled: Boolean) {
        settings.appLock = enabled
        _appLock.value = enabled
        showMessage(if (enabled) "Listo: Stocktin va a pedir tu huella o PIN al abrir" else "Stocktin ya no pide huella al abrir")
    }

    private val _hideBalance = MutableStateFlow(settings.hideBalance)
    /** El saldo de la cartera está oculto. */
    val hideBalance: StateFlow<Boolean> = _hideBalance.asStateFlow()

    fun toggleHideBalance() {
        settings.hideBalance = !_hideBalance.value
        _hideBalance.value = settings.hideBalance
        widgetsChanged()
    }

    /** Avisa si se corrigió algún precio promedio en pesos que se había leído mal. */
    private fun fixMistypedPesos() {
        // Una sola vez, cuando ya hay cotización de todo lo que está en pesos: después, un promedio
        // mucho más bajo que el precio puede ser simplemente una compra de hace muchos años.
        if (settings.pesosFixed) return
        val quotes = repository.quotes.value
        if (repository.holdings.value.keys.any { it.endsWith(".BA") && quotes[it] == null }) return
        if (dataReadError.value != null) return
        val fixed = userEdit { repository.fixMistypedPesos() } ?: return
        settings.pesosFixed = true
        if (fixed.isEmpty()) return
        showMessage(
            "Corregimos el precio promedio de " + fixed.joinToString { "${it.symbol} (${Format.pesos(it.cost)})" } +
                ": se había leído mal el punto de miles",
        )
    }

    fun setHolding(symbol: String, shares: Double, cost: Double): Boolean {
        if (userEdit { repository.setHolding(symbol, shares, cost) } == null) return false
        ensureQuotes(listOf(symbol))
        widgetsChanged()
        return true
    }

    fun removeHolding(symbol: String): Boolean {
        val old = repository.holdings.value[symbol] ?: return false
        if (userEdit { repository.removeHolding(symbol) } == null) return false
        widgetsChanged()
        _message.value = Message("$symbol salió de tu cartera", "Deshacer") {
            if (userEdit { repository.setHolding(old.symbol, old.shares, old.cost) } != null) widgetsChanged()
        }
        return true
    }

    fun showMessage(text: String) {
        _message.value = Message(text)
    }

    fun messageShown() {
        _message.value = null
    }

    // Actualizaciones de la app

    fun checkForUpdates(manual: Boolean) {
        if (isQa || _checkingUpdates.value) return
        _checkingUpdates.value = true
        viewModelScope.launch {
            runCatching { updater.checkForUpdate() }
                .onSuccess { release ->
                    settings.lastUpdateCheck = System.currentTimeMillis()
                    _lastUpdateCheck.value = settings.lastUpdateCheck
                    when {
                        release == null -> if (manual) showMessage("Ya tenés la última versión")
                        else -> {
                            _update.value = UpdateState.Available(release)
                            if (!manual) _updateDialog.value = true
                        }
                    }
                }
                .onFailure { if (manual) showMessage(updateError(it)) }
            _checkingUpdates.value = false
        }
    }

    /**
     * Baja la versión nueva y se la pasa al instalador de Android. Devuelve qué abrir antes: el
     * permiso para instalar apps la primera vez, o el navegador si la descarga falla de entrada.
     */
    fun installUpdate(): android.content.Intent? {
        if (isQa) return null
        val state = _update.value as? UpdateState.Available ?: return null
        _updateDialog.value = false
        if (!updater.canInstall()) {
            showMessage("Permití que Stocktin instale apps y volvé a tocar Actualizar")
            return updater.installPermissionIntent()
        }
        val release = state.release
        viewModelScope.launch {
            _update.value = UpdateState.Downloading(release, null)
            runCatching {
                val apk = updater.download(release) { p -> _update.value = UpdateState.Downloading(release, p) }
                _update.value = UpdateState.Installing(release)
                updater.install(apk)
            }.onFailure {
                _update.value = UpdateState.Available(release)
                showMessage("No se pudo descargar la actualización. Revisá la conexión y probá de nuevo.")
            }
        }
        return null
    }

    /** Después de actualizar: borra el APK bajado y prepara las novedades de esta versión. */
    private fun afterUpdate() {
        val installed = runCatching { updater.installedVersionCode }.getOrDefault(0)
        updater.clearDownloads()
        val seen = settings.lastSeenVersion
        if (seen == 0) {
            // Primera vez que se abre: no hay novedades que mostrar.
            settings.lastSeenVersion = installed
        } else if (installed > seen) {
            settings.lastSeenVersion = installed
            viewModelScope.launch { _whatsNew.value = runCatching { updater.release(installed) }.getOrNull() }
        }
    }

    fun dismissWhatsNew() {
        _whatsNew.value = null
    }

    fun loadReleases() {
        if (isQa || _releases.value != null) return
        viewModelScope.launch {
            _releases.value = runCatching { updater.releases() }.getOrElse {
                showMessage("No se pudo cargar el historial de versiones")
                null
            }
        }
    }

    fun setThemeMode(mode: String) {
        settings.themeMode = mode
        _themeMode.value = mode
    }

    fun setDynamicColor(enabled: Boolean) {
        settings.dynamicColor = enabled
        _dynamicColor.value = enabled
    }

    fun dismissUpdateDialog() {
        _updateDialog.value = false
    }

    private companion object {
        const val UPDATE_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val LIVE_REFRESH_MS = 30_000L
    }
}
