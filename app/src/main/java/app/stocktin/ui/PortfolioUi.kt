package app.stocktin.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import app.stocktin.data.QuoteFreshness
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.stocktin.R
import app.stocktin.data.Alerts
import app.stocktin.data.Dollar
import app.stocktin.data.PortfolioHistory
import app.stocktin.data.ChartRange
import app.stocktin.data.Format
import app.stocktin.data.Holding
import app.stocktin.data.Portfolio
import app.stocktin.data.PortfolioLedger
import app.stocktin.data.PortfolioTotal
import app.stocktin.data.Position
import app.stocktin.data.Quote
import app.stocktin.data.QuoteQuality
import app.stocktin.data.Trades
import app.stocktin.data.Trade
import java.util.Locale

/** "USD 1,234.56" (sin moneda si Yahoo no la dice). */
fun money(value: Double, currency: String?): String =
    if (currency == "ARS") "$ " + Format.pesos(value) else listOfNotNull(currency, Format.price(value)).joinToString(" ")

/** Saldo oculto (el ojito de la cartera): los montos y las cantidades se tapan, los porcentajes no. */
val LocalHideBalance = compositionLocalOf { false }

private const val HIDDEN = "••••••"

/** [money], o la moneda con puntitos si el saldo está oculto. */
@Composable
private fun shownMoney(value: Double, currency: String?): String =
    if (LocalHideBalance.current) listOfNotNull(if (currency == "ARS") "$" else currency, HIDDEN).joinToString(" ") else money(value, currency)

/** [shares], o puntitos si el saldo está oculto. */
@Composable
private fun shownShares(value: Double): String = if (LocalHideBalance.current) "••" else shares(value)

/** El ojito para mostrar u ocultar el saldo. */
@Composable
fun HideBalanceButton(onToggle: () -> Unit, tint: Color = LocalContentColor.current) {
    val hidden = LocalHideBalance.current
    IconButton(onClick = onToggle) {
        Icon(
            painterResource(if (hidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
            if (hidden) "Mostrar saldo" else "Ocultar saldo",
            tint = tint,
        )
    }
}

/** "+123.45 (+1.20%)" en verde o rojo (solo "+1.20%" si el saldo está oculto). */
@Composable
private fun GainText(value: Double, percent: Double, style: androidx.compose.ui.text.TextStyle, currency: String? = null) {
    Text(
        if (LocalHideBalance.current) Format.percent(percent) else "${Format.change(value, currency)} (${Format.percent(percent)})",
        style = style.tabular(),
        color = marketTone(value),
        fontWeight = FontWeight.SemiBold,
    )
}

/** Los colores del reparto de la cartera, en orden. */
@Composable
private fun allocationColors(): List<Color> = listOf(
    MaterialTheme.colorScheme.primary,
    MaterialTheme.colorScheme.tertiary,
    Color(0xFFE0A100),
    Color(0xFF26A69A),
    MaterialTheme.colorScheme.outline,
)

/** "▲ +56.77 (+1.33%) hoy" en una pastilla verde o roja. */
@Composable
private fun GainPill(value: Double, percent: Double, suffix: String, currency: String? = null) {
    val color = marketTone(value)
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.14f), contentColor = color) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (value >= 0) "▲" else "▼", style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.width(6.dp))
            Text(
                (if (LocalHideBalance.current) Format.percent(percent) else "${Format.change(value, currency)} (${Format.percent(percent)})") + " $suffix",
                style = MaterialTheme.typography.labelLarge.tabular(),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** La barra con el peso de cada símbolo y, abajo, quién es quién. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AllocationBar(allocation: List<Pair<String, Double>>) {
    if (allocation.size < 2) return
    val colors = allocationColors()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            allocation.forEachIndexed { i, (_, share) ->
                Box(Modifier.weight(share.toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(colors[i % colors.size]))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            allocation.forEachIndexed { i, (symbol, share) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors[i % colors.size]))
                    Spacer(Modifier.width(5.dp))
                    Text("$symbol ${(share * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium.tabular())
                }
            }
        }
    }
}

/**
 * Arriba de las listas: cuánto vale la cartera, cuánto cambió hoy, cuánto ganaste en total y cómo
 * se reparte. Con dólares y pesos, la moneda con más valor va grande y las demás en una línea.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortfolioCard(
    holdings: Collection<Holding>,
    quotes: Map<String, Quote>,
    onToggleHidden: () -> Unit,
    history: Map<String, Map<String, Double>> = emptyMap(),
    now: Long = System.currentTimeMillis(),
    expanded: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val totals = Portfolio.totals(holdings, quotes)
    val coverage = QuoteQuality.coverage(holdings.map { it.symbol }, quotes, now)
    var selectedCurrency by remember { mutableStateOf<String?>(null) }
    val main = totals.firstOrNull { it.currency == selectedCurrency } ?: totals.firstOrNull()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = if (expanded) 10.dp else 5.dp), verticalArrangement = Arrangement.spacedBy(if (expanded) 7.dp else 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Valor de tu cartera", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                HideBalanceButton(onToggleHidden)
                if (onClick != null) IconButton(onClick = onClick) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Ver cartera")
                }
            }
            coverage.warning?.let {
                Text("Total estimado · $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (main == null) {
                Text("Esperando cotizaciones…", style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            if (totals.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    totals.forEach { total ->
                        FilterChip(selected = total.currency == main.currency, onClick = { selectedCurrency = total.currency },
                            label = { Text(total.currency ?: "Sin moneda") })
                    }
                }
            }
            val pos = main.position
            Text(shownMoney(pos.value, main.currency), style = (if (expanded) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall).tabular(), fontWeight = FontWeight.Bold)
            GainPill(pos.dayChange, pos.dayPercent, "hoy", main.currency)
            val ccl = Dollar.rates(quotes, now).ccl
            val usd = totals.firstOrNull { it.currency == "USD" }?.position?.value
            val ars = totals.firstOrNull { it.currency == "ARS" }?.position?.value
            if (coverage.warning == null && ccl != null && ccl > 0 && usd != null && ars != null) {
                Text("Total combinado ≈ " + shownMoney(usd + ars / ccl, "USD") + " (al CCL)",
                    style = MaterialTheme.typography.labelMedium.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            main.currency?.let { currency ->
                if (LocalHideBalance.current) {
                    Text("Historial oculto", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (expanded) {
                    HistoryChart(history, currency)
                } else {
                    CompactPortfolioHistory(history, currency, now)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (expanded) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Ganancia total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        GainText(pos.gain, pos.gainPercent, MaterialTheme.typography.labelLarge, main.currency)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Posiciones", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(holdings.size.toString(), style = MaterialTheme.typography.labelLarge.tabular(), fontWeight = FontWeight.SemiBold)
                    }
                }
                AllocationBar(Portfolio.allocation(holdings, quotes, main.currency))
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Ganancia total", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    GainText(pos.gain, pos.gainPercent, MaterialTheme.typography.labelMedium, main.currency)
                }
                Spacer(Modifier.height(3.dp))
            }
            totals.filter { it.currency != main.currency }.forEach { other ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(shownMoney(other.position.value, other.currency), style = MaterialTheme.typography.titleSmall.tabular(), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Text("hoy " + Format.percent(other.position.dayPercent), style = MaterialTheme.typography.labelMedium.tabular(), color = marketTone(other.position.dayChange))
                }
            }
        }
    }
}

/** Solo puntos diarios realmente guardados; nunca sintetizar un gráfico intradiario. */
@Composable
private fun CompactPortfolioHistory(history: Map<String, Map<String, Double>>, currency: String, now: Long) {
    var range by remember(currency) { mutableStateOf("1M") }
    val days = when (range) { "1M" -> 31L; "3M" -> 92L; "1A" -> 366L; else -> null }
    val today = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val from = days?.let { today.minusDays(it).toString() }.orEmpty()
    val series = remember(history, currency, from) { PortfolioHistory.series(history, currency, from).filter { it.second.isFinite() && it.second > 0 } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (series.size >= 2) {
            val values = series.map { it.second }
            Text("Evolución diaria · " + currency, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Sparkline(values, values.first(), marketTone(values.last() - values.first()), Modifier.fillMaxWidth().height(56.dp))
        } else {
            Text("Historial diario insuficiente para este período.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("1M", "3M", "1A", "Todo").forEach { option ->
                Text(
                    option, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                    color = if (range == option) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .background(if (range == option) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                        .selectable(selected = range == option, onClick = { range = option }, role = Role.Tab)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** Destino principal dedicado a tus posiciones; sigue abriendo el detalle y la edición existentes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PortfolioScreen(viewModel: MainViewModel, selectedSymbol: String?, bottomPadding: Dp) {
    val holdings by viewModel.holdings.collectAsState()
    val quotes by viewModel.quotes.collectAsState()
    val history by viewModel.history.collectAsState()
    val now by viewModel.now.collectAsState()
    val refreshing by viewModel.refreshing.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cartera", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { viewModel.open(Screen.Search) }) { Icon(Icons.Filled.Search, "Buscar") }
                    IconButton(onClick = { viewModel.refresh() }, enabled = !refreshing) { Icon(Icons.Filled.Refresh, "Actualizar") }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = { viewModel.refresh() },
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
                if (holdings.isEmpty()) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(painterResource(R.drawable.ic_wallet), null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Tu cartera todavía está vacía", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Buscá un activo y cargá tu posición desde su detalle.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(onClick = { viewModel.open(Screen.Search) }) { Text("Buscar un activo") }
                        }
                    }
                } else {
                    item(key = "portfolio-summary") {
                        PortfolioCard(holdings.values, quotes, viewModel::toggleHideBalance, history, now, expanded = true)
                    }
                    item(key = "positions-title") {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Tus posiciones", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.open(Screen.Search) }) { Text("+ Agregar") }
                        }
                    }
                    // Mantener agrupación por moneda; no ordenar pesos y dólares por valor nominal.
                    val sorted = holdings.values.sortedWith(compareBy<Holding> { quotes[it.symbol]?.currency ?: "" }.thenBy { it.symbol })
                    items(sorted, key = { it.symbol }) { holding ->
                        val quote = quotes[holding.symbol]?.takeIf(QuoteQuality::valid)
                        val position = quote?.let { Portfolio.position(holding, it) }
                        val stale = QuoteQuality.freshness(quote, now) == QuoteFreshness.STALE
                        Surface(
                            onClick = { viewModel.open(Screen.Detail(holding.symbol)) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selectedSymbol == holding.symbol) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AssetIcon(holding.symbol, size = 30.dp)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(holding.symbol, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(shownShares(holding.shares) + " unidades" + if (stale) " · Caché" else "",
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(position?.let { shownMoney(it.value, quote?.currency) } ?: "Sin cotización", style = MaterialTheme.typography.titleSmall.tabular())
                                    if (position != null) GainText(position.gain, position.gainPercent, MaterialTheme.typography.labelMedium, quote?.currency)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Los rangos del gráfico de la cartera: etiqueta y cuántos días atrás (null = todo). */
private val HISTORY_RANGES = listOf("1M" to 31L, "3M" to 92L, "1A" to 366L, "Todo" to null)

/** Cómo vino tu cartera día a día (se arma con lo que guarda la app en cada actualización). */
@Composable
private fun HistoryChart(history: Map<String, Map<String, Double>>, currency: String) {
    var range by remember { mutableStateOf(HISTORY_RANGES.last()) }
    var selected by remember(range) { mutableStateOf<Int?>(null) }
    val from = range.second?.let { java.time.LocalDate.now().minusDays(it).toString() }.orEmpty()
    val series = PortfolioHistory.series(history, currency, from).filter { it.second.isFinite() && it.second > 0 }
    Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (LocalHideBalance.current) {
            Text("Historial oculto", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        if (series.size < 2) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "El gráfico de tu cartera se va armando día a día: desde hoy la app anota cuánto vale cada vez que actualiza.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp),
                )
            }
            return@Column
        }
        val values = series.map { it.second }
        val shownIndex = selected?.coerceIn(0, values.lastIndex) ?: values.lastIndex
        val change = values[shownIndex] - values.first()
        val percent = if (values.first() > 0) change / values.first() * 100 else 0.0
        val day = java.time.LocalDate.parse(series[shownIndex].first)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(shownMoney(values[shownIndex], currency), style = MaterialTheme.typography.titleLarge.tabular(), fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            GainText(change, percent, MaterialTheme.typography.labelLarge, currency)
        }
        Text(
            java.time.format.DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy", java.util.Locale.forLanguageTag("es-AR")).format(day),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PriceChart(
            prices = values,
            baseline = values.first(),
            color = changeColor(change),
            selected = selected,
            onSelect = { selected = it },
            timestamps = series.map { java.time.LocalDate.parse(it.first).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toEpochSecond() },
            range = if ((range.second ?: 400L) <= 31L) ChartRange.MONTH else ChartRange.YEAR,
            modifier = Modifier.fillMaxWidth().height(180.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HISTORY_RANGES.forEach { r ->
                FilterChip(selected = r == range, onClick = { range = r }, label = { Text(r.first) })
            }
        }
    }
}

/**
 * En el detalle: lo que tenés de este símbolo. Arriba cuánto vale y cuánto ganaste; después dónde
 * quedó tu precio promedio en el rango del año, y los números en cajitas. Sin posición, el botón
 * para cargarla.
 */
@Composable
fun PositionBlock(
    holding: Holding?,
    quote: Quote,
    weight: Double?,
    onEdit: () -> Unit,
    onToggleHidden: () -> Unit,
    title: String = "Tu posición",
    emptyHint: String = "Cargá cuántas tenés y ves cuánto ganás",
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_wallet), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    if (holding == null) {
                        Text(
                            emptyHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (holding != null) HideBalanceButton(onToggleHidden, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                if (holding == null) OutlinedButton(onClick = onEdit) { Text("Cargar") } else TextButton(onClick = onEdit) { Text("Editar") }
            }
            if (holding == null) return@Column
            val p = Portfolio.position(holding, quote)
            Column(Modifier.padding(end = 8.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(shownMoney(p.value, quote.currency), style = MaterialTheme.typography.headlineMedium.tabular(), fontWeight = FontWeight.Bold)
                GainPill(p.gain, p.gainPercent, "desde que compraste", quote.currency)
                if (quote.yearLow != null && quote.yearHigh != null && quote.yearHigh > quote.yearLow) {
                    CostInRange(holding.cost, quote.price, quote.yearLow, quote.yearHigh, quote.currency)
                }
                val tiles = listOfNotNull(
                    Tile("Cantidad") { TileValue(shownShares(holding.shares)) },
                    Tile("Precio promedio") { TileValue(Format.price(holding.cost, quote.currency)) },
                    Tile("Hoy") { GainText(p.dayChange, p.dayPercent, MaterialTheme.typography.titleMedium, quote.currency) },
                    Tile("Costo total") { TileValue(shownMoney(p.costBasis, quote.currency)) },
                    weight?.let { w -> Tile("De tu cartera") { TileValue("${(w * 100).roundToInt()}%") } },
                )
                tiles.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { tile -> StatTile(tile.label, Modifier.weight(1f), tile.content) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Una cajita de "Tu posición": el nombre y lo que va adentro. */
private class Tile(val label: String, val content: @Composable () -> Unit)

@Composable
private fun TileValue(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium.tabular(), fontWeight = FontWeight.SemiBold, maxLines = 1)
}

@Composable
private fun StatTile(label: String, modifier: Modifier, value: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            value()
        }
    }
}

/**
 * El rango de 52 semanas con dos marcas: tu precio promedio (un rombo) y el precio de ahora (un
 * punto). El tramo entre los dos es verde si vas ganando y rojo si vas perdiendo.
 */
@Composable
private fun CostInRange(cost: Double, price: Double, low: Double, high: Double, currency: String?) {
    val min = minOf(low, cost, price)
    val max = maxOf(high, cost, price)
    fun at(v: Double) = ((v - min) / (max - min)).toFloat().coerceIn(0f, 1f)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val gain = changeColor(price - cost)
    val costColor = MaterialTheme.colorScheme.onSurface
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Tu promedio y el precio de ahora, en el rango del año", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val y = size.height / 2
            val r = 3.dp.toPx()
            drawLine(track, Offset(0f, y), Offset(size.width, y), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
            val a = size.width * at(cost)
            val b = size.width * at(price)
            drawLine(gain, Offset(minOf(a, b), y), Offset(maxOf(a, b), y), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
            // Rombo: el precio promedio.
            val d = 6.dp.toPx()
            drawPath(
                Path().apply {
                    moveTo(a, y - d); lineTo(a + d, y); lineTo(a, y + d); lineTo(a - d, y); close()
                },
                costColor,
            )
            drawCircle(gain, radius = 7.dp.toPx(), center = Offset(b, y))
            drawCircle(Color.White, radius = r, center = Offset(b, y))
        }
        Row {
            Text("◆ Promedio ${Format.price(cost, currency)}", style = MaterialTheme.typography.labelMedium.tabular(), modifier = Modifier.weight(1f))
            Text("● Ahora ${Format.price(price, currency)}", style = MaterialTheme.typography.labelMedium.tabular(), color = gain)
        }
        Row {
            Text(Format.price(low, currency), style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(Format.price(high, currency), style = MaterialTheme.typography.labelSmall.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Una forma de tener un símbolo: la acción en EE.UU. o su CEDEAR (o la acción local) en pesos. */
class HoldingTarget(
    val symbol: String,
    val label: String,
    /** El precio de ahora, si ya llegó. */
    val price: Double?,
    val holding: Holding?,
    val currency: String?,
)

/**
 * Cargar o cambiar cuántas unidades tenés y a qué precio promedio. Si hay más de una forma de
 * tenerlo (acciones o CEDEARs), arriba se elige cuál.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoldingSheet(
    title: String,
    targets: List<HoldingTarget>,
    initial: Int,
    onSelect: (HoldingTarget) -> Unit,
    onSave: (symbol: String, shares: Double, cost: Double) -> Boolean,
    onRemove: (symbol: String) -> Boolean,
    onDismiss: () -> Unit,
    trades: List<Trade> = emptyList(),
    openingHoldings: Map<String, Holding> = emptyMap(),
    onAddTrade: (symbol: String, date: String, shares: Double, price: Double, buy: Boolean) -> String? = { _, _, _, _, _ -> null },
    onRemoveTrade: (Trade) -> String? = { null },
) {
    var selected by remember { mutableStateOf(initial.coerceIn(0, targets.lastIndex)) }
    var tradeDialog by remember { mutableStateOf<Boolean?>(null) }
    var tradeError by remember(selected) { mutableStateOf<String?>(null) }
    val target = targets.getOrElse(selected) { targets.first() }
    var sharesText by remember(selected, target.holding) { mutableStateOf(target.holding?.shares?.let { if (target.currency == "ARS") shares(it).replace(".", ",") else shares(it) }.orEmpty()) }
    var costText by remember(selected, target.holding, target.price != null) {
        mutableStateOf((target.holding?.cost ?: target.price)?.let { if (target.currency == "ARS") Format.pesos(it) else plainPrice(it) }.orEmpty())
    }
    val local = target.currency == "ARS"
    // En pesos, "1.500" son mil quinientos, también en la cantidad.
    val shares = Alerts.parsePrice(sharesText, pesos = local)
    val cost = Alerts.parsePrice(costText, pesos = local)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Tu posición en $title", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (targets.size > 1) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    targets.forEachIndexed { i, t ->
                        SegmentedButton(
                            selected = i == selected,
                            onClick = {
                                selected = i
                                onSelect(t)
                            },
                            shape = SegmentedButtonDefaults.itemShape(i, targets.size),
                        ) { Text(t.label) }
                    }
                }
                if (local) {
                    Text(
                        "Se valúa con la cotización de ${target.symbol} en la Bolsa de Buenos Aires, en pesos. Va al total en pesos de tu cartera.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val targetTrades = trades.filter { it.symbol == target.symbol }.sortedByDescending { it.date }
            if (targetTrades.isEmpty()) {
            OutlinedTextField(
                value = sharesText,
                onValueChange = { sharesText = it },
                label = { Text(if (target.label == "CEDEARs") "Cantidad de CEDEARs" else "Cantidad") },
                placeholder = { Text("Por ejemplo, 10 o 0.5") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = MaterialTheme.typography.titleLarge.tabular(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = costText,
                onValueChange = { costText = it },
                label = { Text(if (local) "Precio promedio de compra (en pesos)" else "Precio promedio de compra") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = MaterialTheme.typography.titleLarge.tabular(),
                supportingText = {
                    val price = target.price
                    when {
                        price == null -> Text("Buscando la cotización de ${target.symbol}…")
                        // Un promedio 5 veces más chico o más grande que el precio suele ser un error de tipeo.
                        cost != null && (cost < price / 5 || cost > price * 5) -> Text(
                            "Ojo: es muy distinto del precio de ahora (${money(price, target.currency)}). ¿Está bien escrito?",
                            color = MaterialTheme.colorScheme.error,
                        )
                        shares != null && cost != null -> {
                            val p = Position(shares * price, 0.0, shares * cost)
                            Text(
                                "Vale ${money(p.value, target.currency)} · ${Format.change(p.gain, target.currency)} (${Format.percent(p.gainPercent)})",
                                color = changeColor(p.gain),
                            )
                        }
                        else -> Text("Ahora está a ${money(price, target.currency)}")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    if (shares != null && cost != null && onSave(target.symbol, shares, cost)) onDismiss()
                },
                enabled = shares != null && cost != null,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Guardar") }
            } else {
                // Con operaciones cargadas, la cantidad y el promedio salen de ellas.
                val opening = openingHoldings[target.symbol]
                val summary = Trades.summarize(target.symbol, targetTrades, opening)
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Según tus operaciones", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        if (!PortfolioLedger.isConsistent(target.symbol, targetTrades, opening, target.holding)) {
                            Text("La posición guardada y las operaciones anteriores no coinciden. Revisá el historial antes de agregar otra operación.",
                                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        opening?.let {
                            Text("Saldo inicial: ${shownShares(it.shares)} a ${Format.price(it.cost, target.currency)} de promedio (sin fecha)",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            summary.holding?.let { "${shares(it.shares)} a ${Format.price(it.cost, target.currency)} de promedio" } ?: "Vendiste todo",
                            style = MaterialTheme.typography.titleMedium.tabular(),
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (abs(summary.realized) > 0.005) {
                            Text(
                                "Ganancia realizada (lo que ya vendiste): ${Format.change(summary.realized, target.currency)}",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = changeColor(summary.realized),
                            )
                        }
                    }
                }
            }
            // Compras y ventas una por una: así el promedio se calcula solo.
            Text("Compras y ventas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            targetTrades.forEach { trade ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (trade.buy) "Compra" else "Venta",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (trade.buy) Up else Down,
                        modifier = Modifier.width(64.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text("${shares(trade.shares)} × ${Format.price(trade.price, target.currency)}", style = MaterialTheme.typography.bodyMedium.tabular())
                        Text(tradeDate(trade.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { tradeError = onRemoveTrade(trade) }) { Icon(Icons.Filled.Close, "Borrar operación") }
                }
            }
            if (targetTrades.isEmpty()) {
                Text(
                    if (target.holding != null) "Tu posición manual se conserva como saldo inicial sin fecha. Las compras y ventas se suman o restan a ese saldo."
                    else "Si cargás cada compra y venta con su fecha, el precio promedio se calcula solo y se marcan en el gráfico.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            tradeError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { tradeDialog = true }, modifier = Modifier.weight(1f)) { Text("+ Compra") }
                OutlinedButton(onClick = { tradeDialog = false }, modifier = Modifier.weight(1f)) { Text("+ Venta") }
            }
            if (target.holding != null && targetTrades.isEmpty()) {
                TextButton(
                    onClick = {
                        if (onRemove(target.symbol)) onDismiss()
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) { Text("Sacar de la cartera", color = MaterialTheme.colorScheme.error) }
            }
            Text(
                "Queda guardado solo en este teléfono.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    tradeDialog?.let { buy ->
        TradeDialog(
            buy = buy,
            local = local,
            price = target.price,
            opening = target.holding?.takeIf { trades.none { t -> t.symbol == target.symbol } },
            onSave = { date, q, p -> onAddTrade(target.symbol, date, q, p, buy) },
            onDismiss = { tradeDialog = null },
        )
    }
}

private fun tradeDate(date: String): String = runCatching {
    java.time.format.DateTimeFormatter.ofPattern("d 'de' MMMM yyyy", java.util.Locale.forLanguageTag("es-AR")).format(java.time.LocalDate.parse(date))
}.getOrDefault(date)

/** Cargar una compra o una venta: el día, cuántas y a qué precio. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TradeDialog(buy: Boolean, local: Boolean, price: Double?, opening: Holding?,
    onSave: (date: String, shares: Double, price: Double) -> String?, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(java.time.LocalDate.now()) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sharesText by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf(price?.let { if (local) Format.pesos(it) else plainPrice(it) }.orEmpty()) }
    val shares = Alerts.parsePrice(sharesText, pesos = local)
    val unit = Alerts.parsePrice(priceText, pesos = local)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (buy) "Nueva compra" else "Nueva venta") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (opening != null) Text("Se usa tu posición actual como saldo inicial, sin inventar una fecha de compra.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Text("Fecha: " + tradeDate(date.toString())) }
                OutlinedTextField(
                    value = sharesText,
                    onValueChange = { sharesText = it },
                    label = { Text("Cantidad") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it },
                    label = { Text(if (local) "Precio (en pesos)" else "Precio") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (shares != null && unit != null) {
                        error = onSave(date.toString(), shares, unit)
                        if (error == null) onDismiss()
                    }
                },
                enabled = shares != null && unit != null,
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
    if (picking) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate() }
                    picking = false
                }) { Text("Listo") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancelar") } },
        ) { DatePicker(state = state) }
    }
}

/** 10, 0.5, 1.25 (sin ceros de más). */
private fun shares(value: Double): String =
    if (value == Math.floor(value)) value.toLong().toString() else String.format(Locale.US, "%.8f", value).trimEnd('0').trimEnd('.')

private fun plainPrice(value: Double): String =
    if (value >= 1) String.format(Locale.US, "%.2f", value) else String.format(Locale.US, "%.4f", value)
