package app.stocktin.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.BorderStroke

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stocktin.data.Agenda
import app.stocktin.data.Dollar
import app.stocktin.data.DollarRates
import app.stocktin.data.AgendaEvent
import app.stocktin.data.AgendaInfo
import app.stocktin.data.Format
import app.stocktin.data.MARKET_SECTIONS
import app.stocktin.data.BymaHours
import app.stocktin.data.MarketHours
import app.stocktin.data.MarketSection
import app.stocktin.data.Movers
import app.stocktin.data.Quote
import app.stocktin.data.QuoteQuality
import app.stocktin.data.QuoteFreshness
import app.stocktin.data.SectionStyle
import app.stocktin.widget.WatchlistWidget
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pestaña Mercados: cómo está Wall Street y cuánto falta para que abra o cierre, lo que más se
 * mueve hoy, y las secciones (índices, Argentina, sectores, cripto, materias primas y monedas).
 * Los chips de arriba llevan directo a cada sección.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarketsScreen(viewModel: MainViewModel, selectedSymbol: String?, bottomPadding: Dp) {
    val quotes by viewModel.quotes.collectAsState()
    val refreshing by viewModel.refreshing.collectAsState()
    val movers by viewModel.movers.collectAsState()
    val moversKind by viewModel.moversKind.collectAsState()
    val now by viewModel.now.collectAsState()
    val agenda by viewModel.agenda.collectAsState()
    var agendaSheet by remember { mutableStateOf(false) }
    var openedEvent by remember { mutableStateOf<AgendaEvent?>(null) }
    val eventNews by viewModel.eventNews.collectAsState()
    val econ by viewModel.econ.collectAsState()
    val econLoading by viewModel.econLoading.collectAsState()
    val upcoming = remember(agenda, now / 60_000) { Agenda.upcoming(agenda, now, days = 30) }
    // Un balance abre el símbolo; lo demás, la hoja del evento.
    val openEvent: (AgendaEvent) -> Unit = { event ->
        agendaSheet = false
        if (event.symbol != null) {
            viewModel.open(Screen.Detail(event.symbol))
        } else {
            openedEvent = event
            viewModel.openEvent(event)
        }
    }
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    // Dónde empieza cada sección en la grilla, para que los chips salten hasta ahí.
    val headerItems = 5 // estado, dólar, agenda, chips y destacados
    val sectionStart = buildList {
        var index = headerItems
        MARKET_SECTIONS.forEach { section ->
            add(index)
            index += 1 + if (section.style == SectionStyle.HEATMAP) 1 else section.symbols.size
        }
    }

    CompositionLocalProvider(LocalEcon provides econ, LocalEconStatus provides EconStatus(econLoading, viewModel::retryEcon)) {
        Scaffold(
            modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
            topBar = {
                TopAppBar(
                    title = { Text("Mercados", fontWeight = FontWeight.Bold) },
                    scrollBehavior = scroll,
                    actions = {
                        androidx.compose.material3.IconButton(onClick = { viewModel.refreshMarkets() }, enabled = !refreshing) {
                            androidx.compose.material3.Icon(Icons.Filled.Refresh, "Actualizar mercados")
                        }
                        androidx.compose.material3.IconButton(onClick = { viewModel.open(Screen.Search) }) {
                            androidx.compose.material3.Icon(Icons.Filled.Search, "Buscar")
                        }
                    },
                )
            },
        ) { padding ->
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { viewModel.refreshMarkets() },
                modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            ) {
                LazyVerticalGrid(
                    state = grid,
                    columns = GridCells.Adaptive(minSize = 145.dp),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomPadding + 16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
                        MarketStatus(now, quotes["^GSPC"], quotes["^MERV"])
                    }
                    item(key = "dollar", span = { GridItemSpan(maxLineSpan) }) {
                        DollarCard(Dollar.rates(quotes, now)) { viewModel.open(Screen.Detail(Dollar.OFFICIAL)) }
                    }
                    item(key = "agenda", span = { GridItemSpan(maxLineSpan) }) {
                        // Lo más cercano; el resto del mes, en "Ver todo".
                        AgendaCard(upcoming, now, openEvent) { agendaSheet = true }
                    }
                    item(key = "chips", span = { GridItemSpan(maxLineSpan) }) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.padding(vertical = 4.dp),
                        ) {
                            items(MARKET_SECTIONS.indices.toList()) { i ->
                                AssistChip(
                                    onClick = { scope.launch { grid.animateScrollToItem(sectionStart[i]) } },
                                    label = { Text(MARKET_SECTIONS[i].title) },
                                )
                            }
                        }
                    }
                    item(key = "movers", span = { GridItemSpan(maxLineSpan) }) {
                        MoversCard(
                            kind = moversKind,
                            quotes = movers[moversKind]?.map { quotes[it.symbol] ?: it },
                            now = now,
                            selectedSymbol = selectedSymbol,
                            onKind = viewModel::setMoversKind,
                            onOpen = { viewModel.open(Screen.Detail(it)) },
                        )
                    }
                    MARKET_SECTIONS.forEach { section ->
                        item(key = "title-${section.title}", span = { GridItemSpan(maxLineSpan) }) {
                            SectionTitle(section, quotes, now)
                        }
                        if (section.style == SectionStyle.HEATMAP) {
                            item(key = "heat-${section.title}", span = { GridItemSpan(maxLineSpan) }) {
                                Heatmap(section, quotes, selectedSymbol, now) { viewModel.open(Screen.Detail(it)) }
                            }
                        } else {
                            items(section.symbols, key = { "${section.title}-${it.first}" }) { (symbol, name) ->
                                MarketCard(
                                    name = name,
                                    symbol = symbol,
                                    quote = quotes[symbol],
                                    now = now,
                                    selected = symbol == selectedSymbol,
                                    onClick = { viewModel.open(Screen.Detail(symbol)) },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (agendaSheet) {
            AgendaSheet(upcoming, now, openEvent) { agendaSheet = false }
        }
        openedEvent?.let { event ->
            EventSheet(
                event = event,
                now = now,
                quotes = quotes,
                news = eventNews?.takeIf { it.first == AgendaInfo.newsQuery(event) }?.second,
                onOpenSymbol = {
                    openedEvent = null
                    viewModel.open(Screen.Detail(it))
                },
                onDismiss = { openedEvent = null },
            )
        }
    }
}

/** El dólar oficial, el CCL que surge de las acciones y la brecha entre los dos. */
@Composable
private fun DollarCard(rates: DollarRates, onOpenOfficial: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(4.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Dólar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpenOfficial)) {
                    Text("Oficial · ARS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(rates.official?.let { Format.pesos(it) } ?: "—", style = MaterialTheme.typography.titleLarge.tabular(), fontWeight = FontWeight.Bold)
                    if (rates.officialStale) Text("En caché", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.weight(1f)) {
                    Text("CCL est. · ARS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(rates.ccl?.let { Format.pesos(it) } ?: "—", style = MaterialTheme.typography.titleLarge.tabular(), fontWeight = FontWeight.Bold)
                    rates.cclChangePercent?.let {
                        Text(Format.percent(it) + " hoy", style = MaterialTheme.typography.labelMedium.tabular(), color = marketTone(it))
                    }
                }
            }
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Brecha cambiaria", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(rates.gap?.let { String.format(java.util.Locale.US, "%.1f%%", it) } ?: "—", style = MaterialTheme.typography.titleMedium.tabular(), fontWeight = FontWeight.Bold)
            }
            Text(
                rates.cclAsOf?.let { "Estimación con " + rates.cclPairCount + " pares ARS/USD · " + Format.time(it * 1000) }
                    ?: "CCL no disponible: faltan pares con precios sincronizados.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Si Wall Street está abierto (rueda, pre, post o sesión nocturna) y cuánto falta para el próximo
 * cambio, y abajo cómo está BYMA; todo en la hora del teléfono.
 */
@Composable
private fun MarketStatus(nowMillis: Long, sp500: Quote?, merval: Quote?) {
    val zone = ZoneId.systemDefault()
    val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
    val status = MarketHours.status(now)
    // Un día hábil en que Yahoo dice "cerrado" en horario de rueda es feriado.
    val holiday = status.phase == MarketHours.Phase.OPEN && sp500?.marketState == "CLOSED"
    val amber = Color(0xFFE0A100)
    val night = Color(0xFF7E57C2)
    val gray = MaterialTheme.colorScheme.onSurfaceVariant
    val active = marketTone(1.0)
    val (title, color) = when {
        holiday -> "Wall Street cerrado por feriado" to gray
        status.phase == MarketHours.Phase.OPEN -> "Wall Street abierto" to active
        status.phase == MarketHours.Phase.PRE -> "Pre-apertura en Wall Street" to amber
        status.phase == MarketHours.Phase.POST -> "Post-cierre en Wall Street" to amber
        status.phase == MarketHours.Phase.OVERNIGHT -> "Sesión nocturna en Wall Street" to night
        status.phase == MarketHours.Phase.BREAK -> "Wall Street en pausa" to gray
        else -> "Wall Street cerrado" to gray
    }
    val spanish = Locale.forLanguageTag("es-AR")
    fun day(at: ZonedDateTime): String {
        val local = at.withZoneSameInstant(zone)
        val time = DateTimeFormatter.ofPattern("H:mm", spanish).format(local)
        return when (local.toLocalDate()) {
            now.toLocalDate() -> "a las $time"
            now.toLocalDate().plusDays(1) -> "mañana a las $time"
            else -> "el " + DateTimeFormatter.ofPattern("EEEE", spanish).format(local) + " a las $time"
        }
    }
    val countdown = MarketHours.countdown(now, status.next)
    val subtitle = when {
        holiday -> "Vuelve a abrir el próximo día hábil"
        status.phase == MarketHours.Phase.BREAK -> {
            val overnight = MarketHours.nextOvernight(now)
            "La sesión nocturna arranca en ${MarketHours.countdown(now, overnight)}, ${day(overnight)}"
        }
        status.phase == MarketHours.Phase.OVERNIGHT -> "Yahoo no publica estos precios · la rueda abre ${day(status.next)}"
        status.opensNext -> "Abre en $countdown, ${day(status.next)}"
        else -> "Cierra en $countdown, ${day(status.next)}"
    }
    // BYMA: rueda de 10:30 a 18:00.
    val bymaOpen = BymaHours.isOpen(now)
    val bymaHoliday = BymaHours.holiday(merval, now)
    val byma = when {
        bymaHoliday -> "BYMA cerrado por feriado"
        bymaOpen && BymaHours.yahooFrozen(now) -> "BYMA abierto hasta las 18:00 · Yahoo muestra los precios de las 17"
        bymaOpen -> "BYMA abierto hasta las 18:00"
        else -> "BYMA abre ${day(BymaHours.nextOpen(now))}"
    }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(4.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = gray)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.padding(horizontal = 2.dp).size(8.dp).clip(CircleShape)
                        .background(if (bymaOpen && !bymaHoliday) active else gray.copy(alpha = 0.6f)),
                )
                Spacer(Modifier.width(14.dp))
                Text(byma, style = MaterialTheme.typography.bodyMedium, color = gray)
            }
        }
    }
}

/** Las que más suben, bajan o se operan hoy en EE.UU. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoversCard(
    kind: Movers,
    quotes: List<Quote>?,
    now: Long,
    selectedSymbol: String?,
    onKind: (Movers) -> Unit,
    onOpen: (String) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(4.dp),
    ) {
        Column(Modifier.padding(vertical = 14.dp)) {
            Text(
                "Destacados de EE. UU.",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Text("Último ranking recibido", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Movers.entries.forEachIndexed { i, k ->
                    SegmentedButton(
                        selected = k == kind,
                        onClick = { onKind(k) },
                        shape = SegmentedButtonDefaults.itemShape(i, Movers.entries.size),
                    ) { Text(k.label, maxLines = 1) }
                }
            }
            when {
                quotes == null -> repeat(4) {
                    Placeholder(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(36.dp))
                }
                quotes.isEmpty() -> Text(
                    "Sin datos por ahora.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                else -> quotes.take(6).forEachIndexed { i, q ->
                    MoverRow(i + 1, q, kind, q.symbol == selectedSymbol, now) { onOpen(q.symbol) }
                }
            }
        }
    }
}

@Composable
private fun MoverRow(rank: Int, quote: Quote, kind: Movers, selected: Boolean, now: Long, onClick: () -> Unit) {
    val freshness = QuoteQuality.freshness(quote, now)
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$rank",
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(22.dp),
        )
        AssetIcon(quote.symbol, size = 28.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(quote.symbol, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                quote.name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(if (freshness == QuoteFreshness.MISSING) "—" else Format.price(quote.price, quote.currency), style = MaterialTheme.typography.titleSmall.tabular(), fontWeight = FontWeight.SemiBold)
            Text(
                // En "Más operadas" importa el volumen; en las otras, el cambio.
                if (freshness == QuoteFreshness.MISSING) {
                    "Sin cotización"
                } else if (freshness == QuoteFreshness.STALE) {
                    "En caché"
                } else if (kind == Movers.ACTIVE) {
                    "Vol. ${quote.volume?.let { Format.compact(it.toDouble()) } ?: "—"} · ${Format.percent(quote.changePercent)}"
                } else {
                    Format.percent(quote.changePercent)
                },
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = if (kind == Movers.ACTIVE || freshness !in setOf(QuoteFreshness.FRESH, QuoteFreshness.CLOSED)) neutral else marketTone(quote.change),
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Título de una sección con el promedio de lo que se movieron sus símbolos. */
@Composable
private fun SectionTitle(section: MarketSection, quotes: Map<String, Quote>, now: Long) {
    val changes = section.symbols.mapNotNull {
        quotes[it.first]?.takeIf { q -> QuoteQuality.freshness(q, now) in setOf(QuoteFreshness.FRESH, QuoteFreshness.CLOSED) }?.changePercent
    }
    Row(Modifier.padding(start = 6.dp, end = 6.dp, top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
        Text(section.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (changes.isNotEmpty()) {
            val avg = changes.average()
            Text(
                "Prom. ${Format.percent(avg)}" + if (changes.size < section.symbols.size) " (${changes.size}/${section.symbols.size})" else "",
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = marketTone(avg),
            )
        }
    }
}

/** Sectores como mapa de calor: más verde o más rojo cuanto más se movió cada uno. */
@Composable
private fun Heatmap(section: MarketSection, quotes: Map<String, Quote>, selectedSymbol: String?, now: Long, onOpen: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(4.dp)) {
        val columns = (maxWidth / 112.dp).toInt().coerceIn(2, 6)
        // Primero los que más se movieron, para que el mapa se lea de un vistazo.
        val ordered = section.symbols.sortedByDescending {
            quotes[it.first]?.takeIf { q -> QuoteQuality.freshness(q, now) in setOf(QuoteFreshness.FRESH, QuoteFreshness.CLOSED) }?.changePercent ?: Double.NEGATIVE_INFINITY
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ordered.chunked(columns).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    line.forEach { (symbol, name) ->
                        val quote = quotes[symbol]
                        val freshness = QuoteQuality.freshness(quote, now)
                        val dated = freshness == QuoteFreshness.STALE || freshness == QuoteFreshness.MISSING
                        Surface(
                            onClick = { onOpen(symbol) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (dated) MaterialTheme.colorScheme.surfaceContainerHigh else WatchlistWidget.heatColor(quote?.changePercent),
                            contentColor = if (dated) MaterialTheme.colorScheme.onSurface else Color.White,
                            border = if (symbol == selectedSymbol) {
                                androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface)
                            } else {
                                null
                            },
                            modifier = Modifier.weight(1f).height(72.dp),
                        ) {
                            Column(
                                Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    when (freshness) {
                                        QuoteFreshness.STALE -> "Caché"
                                        QuoteFreshness.MISSING -> "—"
                                        else -> quote?.let { Format.percent(it.changePercent) } ?: "—"
                                    },
                                    style = MaterialTheme.typography.titleMedium.tabular(),
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(symbol, style = MaterialTheme.typography.labelSmall, color = if (dated) MaterialTheme.colorScheme.onSurfaceVariant else Color.White.copy(alpha = 0.8f))
                            }
                        }
                    }
                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun MarketCard(name: String, symbol: String, quote: Quote?, now: Long, selected: Boolean, onClick: () -> Unit) {
    val freshness = QuoteQuality.freshness(quote, now)
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    val tone = if (freshness == QuoteFreshness.STALE || quote == null) neutral else marketTone(quote.change)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.padding(4.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssetIcon(symbol, size = 24.dp)
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(symbol, quote?.currency).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = neutral, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (quote == null || freshness == QuoteFreshness.MISSING) {
                Spacer(Modifier.height(24.dp))
                Text("—", style = MaterialTheme.typography.titleMedium)
                Text("Sin cotización", style = MaterialTheme.typography.labelMedium, color = neutral)
            } else {
                Sparkline(
                    prices = quote.spark,
                    baseline = quote.previousClose,
                    color = tone,
                    modifier = Modifier.fillMaxWidth().height(28.dp),
                )
                Text(
                    Format.price(quote.price, quote.currency),
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    when (freshness) {
                        QuoteFreshness.STALE -> "En caché"
                        QuoteFreshness.CLOSED -> "Cierre · ${Format.percent(quote.changePercent)}"
                        else -> Format.percent(quote.changePercent)
                    },
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = tone,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
