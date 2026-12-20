package app.stocktin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stocktin.data.Cedears
import app.stocktin.data.Chart
import app.stocktin.data.BymaHours
import app.stocktin.data.ChartCompare
import app.stocktin.data.aroundTheClock
import app.stocktin.data.CompanyInfo
import app.stocktin.data.ChartRange
import app.stocktin.data.ExtSegment
import app.stocktin.data.ExtendedHours
import app.stocktin.data.ExtSession
import app.stocktin.data.Format
import app.stocktin.data.Holding
import app.stocktin.data.LocalListing
import app.stocktin.data.NewsItem
import app.stocktin.data.Portfolio
import app.stocktin.data.Quote
import app.stocktin.data.QuoteQuality
import app.stocktin.data.QuoteFreshness
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Detalle de un símbolo. En el teléfono ocupa toda la pantalla; en pantallas anchas va en el panel
 * derecho ([inPane]). Medio plegado (modo mesa), el gráfico queda arriba y los datos abajo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(viewModel: MainViewModel, symbol: String, inPane: Boolean = false, bottomPadding: Dp = 0.dp) {
    val quotes by viewModel.quotes.collectAsState()
    val chartState by viewModel.chart.collectAsState()
    val lists by viewModel.lists.collectAsState()
    val quote = quotes[symbol]
    val refreshing by viewModel.refreshing.collectAsState()
    val state = chartState?.takeIf { it.symbol == symbol }
    var selected by remember(symbol, state?.range) { mutableStateOf<Int?>(null) }
    var listMenu by remember { mutableStateOf(false) }
    var alertSheet by remember(symbol) { mutableStateOf(false) }
    val allAlerts by viewModel.alerts.collectAsState()
    val comparing by viewModel.compare.collectAsState()
    val candles by viewModel.candles.collectAsState()
    val averages by viewModel.averages.collectAsState()
    val alerts = allAlerts.filter { it.symbol == symbol }
    val holdings by viewModel.holdings.collectAsState()
    val notes by viewModel.notes.collectAsState()
    val trades by viewModel.trades.collectAsState()
    val openingHoldings by viewModel.openingHoldings.collectAsState()
    val companyState by viewModel.company.collectAsState()
    val company = companyState?.takeIf { it.first == symbol }?.second
    var noteEditor by remember(symbol) { mutableStateOf(false) }
    val holding = holdings[symbol]
    // Qué se está cargando en la hoja de la posición: 0 = acciones, 1 = CEDEARs (null = cerrada).
    var holdingSheet by remember(symbol) { mutableStateOf<Int?>(null) }
    val local = Cedears.localFor(symbol, quote)
    val inAnyList = lists.any { symbol in it.symbols }
    val fold = rememberFoldingFeature()
    val tabletop = fold?.isTabletop == true

    val background = if (inPane) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
    // En el panel de la derecha, el panel ya deja lugar para la barra de estado.
    val insets = if (inPane) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets
    Scaffold(
        containerColor = background,
        contentWindowInsets = insets,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = background),
                windowInsets = if (inPane) WindowInsets(0) else TopAppBarDefaults.windowInsets,
                navigationIcon = {
                    IconButton(onClick = { viewModel.back() }) {
                        Icon(if (inPane) Icons.Filled.Close else Icons.AutoMirrored.Filled.ArrowBack, if (inPane) "Cerrar" else "Volver")
                    }
                },
                title = { Text(symbol, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    if (quote != null) {
                        IconButton(onClick = { alertSheet = true }) {
                            BadgedBox(badge = { if (alerts.isNotEmpty()) Badge { Text("${alerts.size}") } }) {
                                Icon(Icons.Filled.Notifications, "Nueva alerta de precio")
                            }
                        }
                    }
                    Box {
                        if (inPane || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360) {
                            IconButton(onClick = { listMenu = true }) {
                                Icon(if (inAnyList) Icons.Filled.Check else Icons.Filled.Add,
                                    if (inAnyList) "En tus listas" else "Agregar a listas",
                                    tint = MaterialTheme.colorScheme.primary)
                            }
                        } else {
                            FilledTonalButton(onClick = { listMenu = true }, modifier = Modifier.padding(end = 8.dp)) {
                                Icon(if (inAnyList) Icons.Filled.Check else Icons.Filled.Add, null)
                                Spacer(Modifier.width(6.dp))
                                Text(if (inAnyList) "En tus listas" else "Agregar")
                            }
                        }
                        DropdownMenu(expanded = listMenu, onDismissRequest = { listMenu = false }) {
                            lists.forEach { list ->
                                DropdownMenuItem(
                                    text = { Text(list.name) },
                                    leadingIcon = { Checkbox(checked = symbol in list.symbols, onCheckedChange = null) },
                                    onClick = { viewModel.toggleSymbol(symbol, list.id) },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (noteEditor) {
            NoteDialog(symbol, notes[symbol].orEmpty(), onSave = { viewModel.setNote(symbol, it) }, onDismiss = { noteEditor = false })
        }
        val sheet = holdingSheet
        if (sheet != null && quote != null) {
            val targets = listOfNotNull(
                HoldingTarget(symbol, "Acciones", quote.price, holding, quote.currency),
                local?.let { HoldingTarget(it.symbol, it.label, quotes[it.symbol]?.price, holdings[it.symbol], "ARS") },
            )
            HoldingSheet(
                title = symbol,
                targets = targets,
                initial = sheet,
                onSelect = { viewModel.ensureQuotes(listOf(it.symbol)) },
                onSave = { target, shares, cost -> viewModel.setHolding(target, shares, cost) },
                onRemove = { viewModel.removeHolding(it) },
                onDismiss = { holdingSheet = null },
                trades = trades,
                openingHoldings = openingHoldings,
                onAddTrade = viewModel::addTrade,
                onRemoveTrade = viewModel::removeTrade,
            )
        }
        if (alertSheet && quote != null) {
            NewAlertSheet(
                symbol = symbol,
                price = quote.price,
                onCreate = { viewModel.addAlert(symbol, it) },
                onCreateMove = { viewModel.addMoveAlert(symbol, it) },
                onCreateSignal = { viewModel.addSignalAlert(symbol, it) },
                onDismiss = { alertSheet = false },
            )
        }
        if (quote == null || !QuoteQuality.valid(quote)) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (refreshing || state?.loading == true) CircularProgressIndicator()
                else Text("Sin cotización disponible", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        val chart = state?.chart
        val prices = chart?.prices.orEmpty()
        val range = state?.range ?: ChartRange.DAY
        // En las cripto, el 1D son las últimas 24 horas: se compara contra su comienzo.
        val baseline = if (range == ChartRange.DAY && chart?.aroundTheClock != true) quote.previousClose ?: chart?.previousClose else prices.firstOrNull()
        val benchmark = ChartCompare.benchmarkFor(symbol)
        val (before, after) = state?.extended?.takeIf { range == ChartRange.DAY }
            ?.let { extended -> chart?.let { ExtendedHours.split(it, extended) } } ?: (null to null)
        val start = baseline ?: prices.firstOrNull()
        val overlay = if (comparing && chart != null && start != null) {
            state?.benchmark?.let { other -> ChartCompare.overlay(chart, start, other, if (range == ChartRange.DAY) other.previousClose else null) }
                ?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        val top: @Composable (Dp) -> Unit = { chartHeight ->
            Header(quote, prices, chart?.timestamps.orEmpty(), range, baseline, selected)
            Spacer(Modifier.height(12.dp))
            ChartBlock(
                prices = prices,
                baseline = baseline,
                loading = state?.loading != false,
                error = state?.error,
                selected = selected,
                onSelect = { selected = it },
                height = chartHeight,
                compare = overlay,
                candles = candles,
                averages = averages,
                chart = chart,
                marks = trades.filter { it.symbol == symbol || it.symbol == local?.symbol }.map { t ->
                    java.time.LocalDate.parse(t.date).atTime(12, 0).atZone(java.time.ZoneId.of("America/New_York")).toEpochSecond() to t.buy
                },
                timestamps = chart?.timestamps.orEmpty(),
                range = range,
                before = before,
                after = after,
            )
            RangeSelector(range) { viewModel.setRange(it) }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = candles, onClick = { viewModel.setCandles(!candles) }, label = { Text("Velas") })
                FilterChip(selected = averages, onClick = { viewModel.setAverages(!averages) }, label = { Text("Medias 50/200") })
            }
            if (averages && prices.size < 50) {
                Text(
                    "Para las medias hacen falta más datos: probá con 1A o 5A.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            } else if (averages) {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("— Media 50", style = MaterialTheme.typography.labelMedium, color = Color(0xFFE0A100))
                    if (prices.size >= 200) Text("— Media 200", style = MaterialTheme.typography.labelMedium, color = Color(0xFF7E57C2))
                }
            }
            if (benchmark != null && prices.size >= 2 && start != null) {
                CompareRow(
                    symbol = symbol,
                    benchmarkName = benchmark.second,
                    enabled = comparing,
                    symbolPercent = ChartCompare.percent(prices, start, selected),
                    benchmarkPercent = overlay?.let { ChartCompare.percent(it, start, selected) },
                    onToggle = { viewModel.setCompare(!comparing) },
                )
            }
        }
        if (tabletop && fold != null) {
            // Modo mesa: arriba de la bisagra el gráfico, abajo los datos.
            val (hingeTop, hingeBottom) = fold.hingeDp()
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxWidth().height(hingeTop).padding(top = padding.calculateTopPadding())) {
                    top((hingeTop - padding.calculateTopPadding() - 150.dp).coerceAtLeast(80.dp))
                }
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(top = hingeBottom - hingeTop)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Stats(quote)
                    company?.let { CompanyCard(it) }
                    PositionCards(viewModel, symbol, quote, local, holdings, quotes) { holdingSheet = it }
                    NotesBlock(notes[symbol]) { noteEditor = true }
                    AlertsBlock(alerts, quote, onNew = { alertSheet = true }, onRemove = viewModel::removeAlert)
                    News(viewModel, symbol)
                    Spacer(Modifier.height(bottomPadding + 24.dp))
                }
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState()),
            ) {
                top(if (inPane) 220.dp else 260.dp)
                if (inPane) PositionCards(viewModel, symbol, quote, local, holdings, quotes) { holdingSheet = it }
                Stats(quote)
                company?.let { CompanyCard(it) }
                if (!inPane) PositionCards(viewModel, symbol, quote, local, holdings, quotes) { holdingSheet = it }
                NotesBlock(notes[symbol]) { noteEditor = true }
                AlertsBlock(alerts, quote, onNew = { alertSheet = true }, onRemove = viewModel::removeAlert)
                News(viewModel, symbol)
                Spacer(Modifier.height(bottomPadding + 24.dp))
            }
        }
    }
}

@Composable
private fun Header(
    quote: Quote,
    prices: List<Double>,
    timestamps: List<Long>,
    range: ChartRange,
    baseline: Double?,
    selected: Int?,
) {
    // Separar el punto histórico seleccionado de la última cotización recibida.
    val shownPrice = selected?.let { prices.getOrNull(it) }
        ?: if (range == ChartRange.DAY) quote.price else prices.lastOrNull() ?: quote.price
    val change = if (range == ChartRange.DAY && selected == null) quote.change else baseline?.let { shownPrice - it }
    val percent = if (range == ChartRange.DAY && selected == null) quote.changePercent
        else baseline?.takeIf { it != 0.0 }?.let { (shownPrice - it) / it * 100 }
    val freshness = QuoteQuality.freshness(quote)
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    val status = when (freshness) {
        QuoteFreshness.STALE -> "En caché"
        QuoteFreshness.CLOSED -> "Último cierre"
        QuoteFreshness.FRESH -> "Última cotización"
        QuoteFreshness.MISSING -> "Sin cotización"
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("detail-quote-header"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AssetIcon(quote.symbol, size = 38.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(quote.name, style = MaterialTheme.typography.titleMedium, color = neutral, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(quote.currency, selected?.let { timestamps.getOrNull(it) }?.let { pointTime(it, range) }
                            ?: if (range == ChartRange.DAY) status else range.label).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = neutral,
                    )
                }
            }
            Text(
                Format.price(shownPrice, quote.currency),
                style = MaterialTheme.typography.headlineLarge.tabular(),
                fontWeight = FontWeight.Bold,
            )
            if (change != null && percent != null) {
                Text(
                    "${Format.change(change, quote.currency)} (${Format.percent(percent)})",
                    color = if (freshness == QuoteFreshness.STALE && range == ChartRange.DAY && selected == null) neutral else marketTone(change),
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            val ext = quote.extChangePercent
            if (freshness != QuoteFreshness.STALE && quote.extSession != null && ext != null && selected == null) {
                Text(
                    (if (quote.extSession == ExtSession.PRE) "Pre-apertura " else "Post-cierre ") +
                        quote.extPrice?.let { Format.price(it, quote.currency) }.orEmpty() + " · " + Format.percent(ext),
                    color = marketTone(ext), style = MaterialTheme.typography.bodySmall.tabular(),
                )
            }
            Text(
                listOfNotNull(
                    quote.exchange,
                    if (freshness == QuoteFreshness.STALE) "En caché".takeIf { range != ChartRange.DAY || selected != null } else (BymaHours.label(quote) ?: Format.marketState(quote.marketState)).ifEmpty { null },
                    quote.time.takeIf { it > 0 }?.let { Format.time(it * 1000) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = neutral,
            )
        }
    }
}

@Composable
private fun ChartBlock(
    prices: List<Double>,
    baseline: Double?,
    loading: Boolean,
    error: String?,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    height: Dp,
    compare: List<Double>? = null,
    marks: List<Pair<Long, Boolean>> = emptyList(),
    candles: Boolean = false,
    averages: Boolean = false,
    chart: Chart? = null,
    timestamps: List<Long> = emptyList(),
    range: ChartRange = ChartRange.DAY,
    before: ExtSegment? = null,
    after: ExtSegment? = null,
) {
    val haptics = LocalHapticFeedback.current
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        when {
            prices.size >= 2 -> PriceChart(
                prices = prices,
                baseline = baseline,
                color = marketTone(prices.last() - (baseline ?: prices.first())),
                selected = selected,
                onSelect = { index ->
                    // Un toquecito al pasar por cada punto, como en Robinhood.
                    if (index != null && index != selected) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(index)
                },
                modifier = Modifier.fillMaxSize(),
                compare = compare,
                marks = marks,
                candles = candles,
                opens = chart?.opens.orEmpty(),
                highs = chart?.highs.orEmpty(),
                lows = chart?.lows.orEmpty(),
                volumes = chart?.volumes.orEmpty(),
                averages = averages,
                timestamps = timestamps,
                range = range,
                before = before,
                after = after,
            )
            loading -> CircularProgressIndicator()
            else -> Text(error ?: "Sin datos para este rango", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** El botón para comparar con el índice y, si está prendido, cuánto rindió cada uno en el rango. */
@Composable
private fun CompareRow(
    symbol: String,
    benchmarkName: String,
    enabled: Boolean,
    symbolPercent: Double?,
    benchmarkPercent: Double?,
    onToggle: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FilterChip(
            selected = enabled,
            onClick = onToggle,
            label = { Text("vs $benchmarkName") },
            leadingIcon = if (enabled) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null,
        )
        if (enabled && benchmarkPercent != null && symbolPercent != null) {
            Column {
                Text(
                    "$symbol ${Format.percent(symbolPercent)}",
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = marketTone(symbolPercent),
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "$benchmarkName ${Format.percent(benchmarkPercent)}",
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (enabled) {
            Text("Cargando…", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Rangos del gráfico como texto, el elegido resaltado (estilo Robinhood / Bolsa de Apple). */
@Composable
private fun RangeSelector(current: ChartRange, onSelect: (ChartRange) -> Unit) {
    // Todos a la vista, repartidos en el ancho (antes el último quedaba cortado).
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)) {
        ChartRange.entries.forEach { r ->
            val selected = r == current
            Surface(
                onClick = { onSelect(r) },
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    r.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun Stats(quote: Quote) {
    val stats = listOfNotNull(
        quote.open?.let { "Apertura" to Format.price(it, quote.currency) },
        quote.previousClose?.let { "Cierre anterior" to Format.price(it, quote.currency) },
        quote.dayHigh?.let { "Máximo del día" to Format.price(it, quote.currency) },
        quote.dayLow?.let { "Mínimo del día" to Format.price(it, quote.currency) },
        quote.volume?.takeIf { it > 0 }?.let { "Volumen" to Format.compact(it.toDouble()) },
        quote.marketCap?.takeIf { it > 0 }?.let { "Cap. de mercado" to Format.compact(it) },
        quote.pe?.let { "P/E (12 meses)" to String.format(Locale.US, "%.1f", it) },
        quote.eps?.let { "Ganancia por acción" to Format.price(it, quote.currency) },
        quote.dividendYield?.let { "Dividendo anual" to String.format(Locale.US, "%.2f%%", it) },
        quote.avg50?.let { "Media 50 días" to Format.price(it, quote.currency) },
        quote.avg200?.let { "Media 200 días" to Format.price(it, quote.currency) },
        nextEarnings(quote)?.let { "Próximo balance" to it },
    )
    BoxWithConstraints(Modifier.padding(horizontal = 16.dp)) {
        // En paneles anchos (tablet) entran cuatro datos por fila.
        val columns = if (maxWidth >= 560.dp) 4 else 2
        Column {
            if (quote.yearLow != null && quote.yearHigh != null && quote.yearHigh > quote.yearLow) {
                YearRange(quote.price, quote.yearLow, quote.yearHigh)
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) {
                Column(Modifier.padding(vertical = 8.dp)) {
                    stats.chunked(columns).forEach { pair ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            pair.forEach { (label, value) ->
                                Column(Modifier.weight(1f)) {
                                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(value, style = MaterialTheme.typography.titleMedium.tabular(), fontWeight = FontWeight.SemiBold)
                                }
                            }
                            repeat(columns - pair.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            Text(
                "Última cotización: ${quote.time.takeIf { it > 0 }?.let { Format.time(it * 1000) } ?: "hora desconocida"}. Datos de Yahoo Finance; algunas bolsas tienen demora.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
            )
        }
    }
}

/**
 * "Tu posición" en el detalle: la de acciones y, si cargaste, la de CEDEARs (o acciones en pesos)
 * aparte, valuada con su propia cotización en pesos. [onEdit] recibe cuál abrir: 0 acciones, 1 CEDEARs.
 */
@Composable
private fun PositionCards(
    viewModel: MainViewModel,
    symbol: String,
    quote: Quote,
    local: LocalListing?,
    holdings: Map<String, Holding>,
    quotes: Map<String, Quote>,
    onEdit: (Int) -> Unit,
) {
    val holding = holdings[symbol]
    val localHolding = local?.let { holdings[it.symbol] }
    if (holding != null || localHolding == null) {
        PositionBlock(
            holding = holding,
            quote = quote,
            weight = Portfolio.weight(symbol, holdings.values, quotes),
            onEdit = { onEdit(0) },
            onToggleHidden = viewModel::toggleHideBalance,
            emptyHint = if (local == null) "Cargá cuántas tenés y ves cuánto ganás" else "Acciones o ${inSentence(local.label)}: cargá cuántas tenés y ves cuánto ganás",
        )
    }
    if (local != null && localHolding != null) {
        val localQuote = quotes[local.symbol]
        LaunchedEffect(local.symbol, localQuote == null) { if (localQuote == null) viewModel.ensureQuotes(listOf(local.symbol)) }
        if (localQuote != null) {
            PositionBlock(
                holding = localHolding,
                quote = localQuote,
                weight = Portfolio.weight(local.symbol, holdings.values, quotes),
                onEdit = { onEdit(1) },
                onToggleHidden = viewModel::toggleHideBalance,
                title = "Tus ${inSentence(local.label)} (${local.symbol})",
            )
        } else {
            Text(
                "Buscando la cotización de ${local.symbol} para valuar tus ${inSentence(local.label)}…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }
}

/** "CEDEARs" queda igual; "Acciones en pesos" pasa a "acciones en pesos" (para el medio de una frase). */
private fun inSentence(label: String) = if (label.startsWith("CEDEAR")) label else label.lowercase()

/** A qué se dedica la empresa y cómo le fue en los últimos balances (lo que ganó contra lo esperado). */
@Composable
private fun CompanyCard(info: CompanyInfo) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (info.summary != null || info.sector != null) {
                Text("Sobre la empresa", style = MaterialTheme.typography.titleSmall)
                listOfNotNull(info.sector, info.industry, info.employees?.let { "${Format.compact(it.toDouble())} empleados" })
                    .takeIf { it.isNotEmpty() }
                    ?.let { Text(it.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                info.summary?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (expanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { expanded = !expanded },
                    )
                    Text(
                        if (expanded) "Ver menos" else "Ver más",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { expanded = !expanded },
                    )
                }
            }
            if (info.earnings.isNotEmpty()) {
                Text("Últimos balances", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
                Text(
                    "Ganancia por acción contra lo que esperaban los analistas",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                info.earnings.takeLast(4).reversed().forEach { e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(e.quarter, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(72.dp))
                        Text(
                            Format.price(e.actual) + (e.estimate?.let { " vs " + Format.price(it) } ?: ""),
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            modifier = Modifier.weight(1f),
                        )
                        e.surprise?.let {
                            Text(
                                (if (it >= 0) "Superó " else "Por debajo ") + Format.percent(it),
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = marketTone(it),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Tus notas sobre el símbolo: por qué lo compraste, a cuánto venderías… */
@Composable
private fun NotesBlock(note: String?, onEdit: () -> Unit) {
    Surface(
        onClick = onEdit,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Edit, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Tus notas", style = MaterialTheme.typography.titleSmall)
                Text(
                    note ?: "Anotá por qué la compraste, a cuánto venderías o lo que quieras recordar.",
                    style = if (note != null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                    color = if (note != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun NoteDialog(symbol: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Notas de $symbol") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Por ejemplo: la compré por el balance; vendo si pasa 250") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(text)
                onDismiss()
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Dónde está el precio dentro del rango de 52 semanas. */
@Composable
private fun YearRange(price: Double, low: Double, high: Double) {
    val position = ((price - low) / (high - low)).toFloat().coerceIn(0f, 1f)
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Rango de 52 semanas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(6.dp)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxSize()) {}
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(position.coerceAtLeast(0.02f)).height(6.dp),
                ) {}
            }
            Spacer(Modifier.height(8.dp))
            Row {
                Text(Format.price(low), style = MaterialTheme.typography.bodyMedium.tabular(), modifier = Modifier.weight(1f))
                Text(Format.price(high), style = MaterialTheme.typography.bodyMedium.tabular())
            }
        }
    }
}

/** "jue 30 oct" (o "jue 30 oct (est.)" si Yahoo todavía no la confirmó), si es de hoy en adelante. */
private fun nextEarnings(quote: Quote): String? {
    val time = quote.earningsTime ?: return null
    val day = Instant.ofEpochSecond(time).atZone(ZoneId.systemDefault()).toLocalDate()
    if (day.isBefore(java.time.LocalDate.now())) return null
    val text = DateTimeFormatter.ofPattern("EEE d MMM", Locale.forLanguageTag("es-AR")).format(day).replace(".", "")
    return if (quote.earningsEstimate) "$text (est.)" else text
}

private fun pointTime(epochSeconds: Long, range: ChartRange): String {
    val pattern = when (range) {
        ChartRange.DAY -> "H:mm"
        ChartRange.WEEK -> "EEE d H:mm"
        else -> "d MMM yyyy"
    }
    return DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag("es-AR"))
        .format(Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()))
}

/** Las últimas noticias del símbolo; tocar una la abre en el navegador. */
@Composable
private fun News(viewModel: MainViewModel, symbol: String) {
    val news by viewModel.news.collectAsState()
    val items = news?.takeIf { it.first == symbol }?.second
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            "Noticias",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp),
        )
        when {
            items == null -> repeat(3) {
                Placeholder(Modifier.fillMaxWidth().height(72.dp).padding(vertical = 4.dp))
            }
            items.isEmpty() -> Text(
                "No hay noticias recientes.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 4.dp),
            )
            else -> items.forEach { NewsItemRow(it) }
        }
    }
}

/** Una noticia: título, fuente, hace cuánto y la foto; tocarla la abre en el navegador. */
@Composable
fun NewsItemRow(item: NewsItem) {
    val uri = LocalUriHandler.current
    Surface(
        onClick = { runCatching { uri.openUri(item.link) } },
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(item.publisher, timeAgo(item.time)).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (item.thumbnail != null) {
                Spacer(Modifier.width(12.dp))
                AsyncImage(
                    model = item.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }
        }
    }
}

/** "hace 5 min", "hace 3 h", "hace 2 d". */
private fun timeAgo(epochSeconds: Long): String {
    if (epochSeconds <= 0) return ""
    val minutes = (System.currentTimeMillis() / 1000 - epochSeconds) / 60
    return when {
        minutes < 1 -> "recién"
        minutes < 60 -> "hace $minutes min"
        minutes < 60 * 24 -> "hace ${minutes / 60} h"
        else -> "hace ${minutes / (60 * 24)} d"
    }
}
