package app.stocktin.ui

import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stocktin.R
import app.stocktin.data.Format
import app.stocktin.data.Quote
import app.stocktin.data.QuoteQuality
import app.stocktin.data.QuoteFreshness

/** Números con todas las cifras del mismo ancho, para que los precios no "bailen" al cambiar. */
fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

/** El ícono de una pestaña; con [badge], un punto que avisa algo (por ejemplo, una versión nueva). */
@Composable
fun TabIcon(tab: Tab, contentDescription: String?, badge: Boolean = false, modifier: Modifier = Modifier) {
    BadgedBox(badge = { if (badge) Badge() }) {
        when (tab) {
            Tab.LISTS -> Icon(Icons.AutoMirrored.Filled.List, contentDescription, modifier)
            Tab.MARKETS -> Icon(painterResource(R.drawable.ic_tab_markets), contentDescription, modifier)
            Tab.PORTFOLIO -> Icon(painterResource(R.drawable.ic_wallet), contentDescription, modifier)
            Tab.SETTINGS -> Icon(Icons.Filled.Settings, contentDescription, modifier)
        }
    }
}

/** Navegación compacta de ancho completo, sin la cápsula alta de Material. */
@Composable
fun MainTabBar(
    current: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    badge: Tab? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier.fillMaxWidth(), color = colors.surfaceContainerLow, tonalElevation = 0.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            HorizontalDivider(color = colors.outlineVariant)
            Row(
                Modifier.fillMaxWidth().selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tab.entries.forEach { item ->
                    val selected = item == current
                    val color = if (selected) colors.primary else colors.onSurfaceVariant
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 60.dp)
                            .testTag("tab-" + item.name)
                            .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(item) })
                            .padding(horizontal = 2.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        Box(
                            Modifier.width(24.dp).height(3.dp).clip(RoundedCornerShape(2.dp))
                                .background(if (selected) colors.primary else Color.Transparent),
                        )
                        CompositionLocalProvider(LocalContentColor provides color) {
                            TabIcon(item, null, badge = item == badge, modifier = Modifier.size(26.dp).testTag("nav-icon-" + item.name))
                        }
                        Text(
                            item.label,
                            color = color,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Acciones de la barra superior: iconos de contraste alto y blancos táctiles de 48 dp.
 * No desaparecen al cargar los datos; se deshabilitan si todavía no se pueden ejecutar. */
@Composable
fun ToolbarAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    selected: Boolean = false,
    badge: Int = 0,
) {
    val colors = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).testTag("action-" + label),
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = if (selected) colors.primary else colors.onSurface,
            disabledContentColor = colors.onSurfaceVariant,
        ),
    ) {
        BadgedBox(badge = { if (badge > 0) Badge { Text(badge.toString()) } }) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(24.dp))
        }
    }
}

/** Fila de una lista: símbolo y nombre, minigráfico, precio y cambio. */
@Composable
fun QuoteRow(
    symbol: String,
    quote: Quote?,
    showValue: Boolean,
    selected: Boolean,
    editing: Boolean,
    dragging: Boolean,
    onClick: () -> Unit,
    onToggleValue: () -> Unit,
    onRemove: () -> Unit,
    /** Mantener presionada la fila y arrastrar para moverla. */
    /** Ancho del precio más largo de la lista: así los precios quedan alineados sin espacio de más. */
    priceWidth: Dp = 96.dp,
    dragModifier: Modifier = Modifier,
    /** La manija ≡ del modo edición: arrastra sin esperar. */
    handleModifier: Modifier = Modifier,
    /** Tu ganancia total en este símbolo (en %), si lo tenés en cartera. */
    gainPercent: Double? = null,
) {
    val background by animateColorAsState(
        when {
            dragging -> MaterialTheme.colorScheme.surfaceContainerHigh
            selected -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "rowBackground",
    )
    val elevation by animateDpAsState(if (dragging) 8.dp else 0.dp, label = "rowElevation")
    // En paneles angostos (la mitad de un foldable) se saca el minigráfico para que entre el nombre.
    BoxWithConstraints {
        val compact = maxWidth < 330.dp
        val maxPriceWidth = maxWidth * 0.44f
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .shadow(elevation, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(background)
                .then(dragModifier)
                .clickable(enabled = !editing, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(if (compact) 1f else 1.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(symbol, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (gainPercent != null && !editing) {
                        // En cartera: la billetera acá y, abajo, cuánto ganás desde que compraste.
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            painterResource(R.drawable.ic_wallet),
                            contentDescription = "En tu cartera",
                            tint = marketTone(gainPercent),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                if (quote != null) {
                    Row {
                        if (gainPercent != null && !editing) {
                            Text(
                                Format.percent(gainPercent) + " · ",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = marketTone(gainPercent),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Text(
                            if (QuoteQuality.freshness(quote) == QuoteFreshness.STALE) "Caché · ${quote.name}" else quote.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Placeholder(Modifier.padding(top = 4.dp).width(110.dp).height(12.dp))
                }
            }
            if (editing) {
                IconButton(onClick = onRemove) { Icon(Icons.Filled.Delete, "Quitar", tint = MaterialTheme.colorScheme.error) }
                Icon(
                    Icons.Filled.Menu,
                    contentDescription = "Arrastrar para mover",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = handleModifier.padding(12.dp),
                )
                return@Row
            }
            if (quote == null) {
                Text("Sin cotización", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Row
            }
            if (!compact) {
                // El minigráfico se estira hasta el precio.
                Spacer(Modifier.width(8.dp))
                Sparkline(
                    prices = quote.spark,
                    baseline = quote.previousClose,
                    color = marketTone(quote.change),
                    modifier = Modifier.weight(1f).widthIn(max = 180.dp).height(32.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                FlashingPrice(symbol, quote.price, priceWidth.coerceAtMost(maxPriceWidth), quote.currency)
                ChangePill(quote, showValue, onToggleValue)
                val ext = quote.extChangePercent
                if (quote.extSession != null && ext != null) {
                    Row(Modifier.padding(top = 3.dp)) {
                        Text(
                            "${quote.extSession.label} ${quote.extPrice?.let(Format::price).orEmpty()}  ",
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            Format.percent(ext),
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = marketTone(ext),
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Una fila que se desliza hacia la izquierda para quitarla de la lista (como en Mail o en la app
 * Bolsa de Apple). Debajo aparece el fondo rojo con el tacho.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeToRemove(enabled: Boolean, onRemove: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onRemove()
            // La fila vuelve a su lugar: si se quitó, desaparece igual porque ya no está en la lista.
            false
        },
        positionalThreshold = { distance -> distance * 0.4f },
    )
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = enabled,
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(Icons.Filled.Delete, "Quitar", tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) { content() }
}

/** El precio, con un destello verde o rojo cuando cambia (como en las apps de los brokers). */
@Composable
private fun FlashingPrice(symbol: String, price: Double, width: Dp, currency: String?) {
    val flash = remember(symbol) { Animatable(Color.Transparent) }
    var last by remember(symbol) { mutableStateOf(price) }
    LaunchedEffect(symbol, price) {
        if (price != last) {
            flash.snapTo(changeColor(price - last).copy(alpha = 0.28f))
            last = price
            flash.animateTo(Color.Transparent, tween(durationMillis = 900))
        }
    }
    Text(
        listOfNotNull(currency, Format.price(price, currency)).joinToString(" "),
        style = MaterialTheme.typography.titleSmall.tabular(),
        fontWeight = FontWeight.SemiBold,
        // Ancho mínimo fijo: así los minigráficos quedan alineados en columna.
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier = Modifier
            .widthIn(min = width)
            .clip(RoundedCornerShape(6.dp))
            .background(flash.value)
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

/** Un bloque gris del tamaño de lo que va a aparecer. */
@Composable
fun Placeholder(modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest))
}

/** Etiqueta con el cambio del día. Tocarla alterna entre porcentaje y dinero. */
@Composable
fun ChangePill(quote: Quote, showValue: Boolean, onClick: () -> Unit) {
    Text(
        text = if (showValue) Format.change(quote.change, quote.currency) else Format.percent(quote.changePercent),
        fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.labelMedium.tabular(),
        color = marketTone(quote.change),
        textAlign = TextAlign.End,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 5.dp),
    )
}

/** Muestra los mensajes de la app como snackbar, con su botón (por ejemplo, Deshacer). */
@Composable
fun rememberMessages(viewModel: MainViewModel): SnackbarHostState {
    val host = remember { SnackbarHostState() }
    val message by viewModel.message.collectAsState()
    LaunchedEffect(message) {
        val current = message ?: return@LaunchedEffect
        val result = host.showSnackbar(current.text, actionLabel = current.actionLabel, duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) current.action?.invoke()
        viewModel.messageShown()
    }
    return host
}

/** Fecha de hoy para los títulos ("martes 27 de octubre"). */
fun todayLabel(): String =
    java.time.format.DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", java.util.Locale.forLanguageTag("es-AR"))
        .format(java.time.LocalDate.now())
