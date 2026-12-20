package app.stocktin.ui

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import app.stocktin.security.AppLock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.os.Build
import app.stocktin.alerts.AlertNotifier
import app.stocktin.data.Settings
import androidx.activity.viewModels
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stocktin.R
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /** Bloqueada hasta confirmar con huella o PIN (si está activado en Ajustes). */
    private var locked by mutableStateOf(false)
    private var authenticating = false
    /** Ya se mostró sola la huella para este bloqueo (si se cancela, queda el botón y no vuelve a saltar). */
    private var prompted = false
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        askNotificationsOnce()
        locked = lockEnabled()
        applyRecentsPrivacy()
        setContent {
            val themeMode by viewModel.themeMode.collectAsState()
            val dynamicColor by viewModel.dynamicColor.collectAsState()
            val hideBalance by viewModel.hideBalance.collectAsState()
            StocktinTheme(themeMode = themeMode, dynamicColor = dynamicColor) {
                // Bloqueada no se dibuja nada de la app: así tampoco quedan a la vista las hojas o
                // los diálogos que estaban abiertos (van en otra ventana, encima de todo).
                if (locked) {
                    LockScreen(onUnlock = ::unlock, onExit = ::finish)
                } else {
                    CompositionLocalProvider(LocalHideBalance provides hideBalance) {
                        App(viewModel, onUpdate = ::update)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        viewModel.setForeground(true)
        // Más de un minuto afuera: se vuelve a pedir la huella.
        if (!locked && stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > AppLock.GRACE_MS && lockEnabled()) {
            locked = true
            prompted = false
        }
    }

    override fun onResume() {
        super.onResume()
        if (locked && !prompted) {
            prompted = true
            unlock()
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.setForeground(false)
        if (!authenticating) stoppedAt = System.currentTimeMillis()
    }

    /** El bloqueo está activado y el teléfono tiene con qué confirmar (si no, no se bloquea para no dejar a nadie afuera). */
    private fun lockEnabled() = Settings(this).appLock && AppLock.available(this)

    private fun unlock() {
        if (authenticating) return
        authenticating = true
        AppLock.authenticate(this, "Desbloquear Stocktin", "Con tu huella o el bloqueo del teléfono") { ok ->
            authenticating = false
            if (ok) locked = false
        }
    }

    /** Con el bloqueo activado, la vista previa en "Recientes" queda tapada (Android 13 en adelante). */
    fun applyRecentsPrivacy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!Settings(this).appLock)
    }

    /** Una sola vez: permiso para los avisos de la agenda y las alertas (Android 13 en adelante). */
    private fun askNotificationsOnce() {
        val settings = Settings(this)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || settings.askedNotifications) return
        settings.askedNotifications = true
        if (!AlertNotifier.canNotify(this)) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun handleIntent(intent: Intent?) {
        intent?.getStringExtra(EXTRA_TAB)?.let { name -> Tab.entries.firstOrNull { it.name == name } }?.let(viewModel::selectTab)
        intent?.getStringExtra(EXTRA_SYMBOL)?.let(viewModel::openFromWidget)
    }

    /**
     * Baja la versión nueva y abre el "¿Actualizar Stocktin?" de Android. La primera vez lleva al
     * permiso para que Stocktin pueda instalar apps.
     */
    private fun update() {
        val intent = viewModel.installUpdate() ?: return
        runCatching { startActivity(intent) }
    }

    companion object {
        const val EXTRA_SYMBOL = "symbol"
        /** Pestaña para abrir (por ejemplo, Mercados desde un aviso de la agenda). */
        const val EXTRA_TAB = "tab"
    }
}

@Composable
private fun App(viewModel: MainViewModel, onUpdate: () -> Unit) {
    val tab by viewModel.tab.collectAsState()
    val stack by viewModel.screen.collectAsState()
    BackHandler(enabled = stack.isNotEmpty() || tab != Tab.LISTS) { viewModel.back() }
    val detail = stack.filterIsInstance<Screen.Detail>().lastOrNull()
    val searching = stack.lastOrNull() == Screen.Search

    if (isWideScreen()) {
        WideLayout(viewModel, tab, detail, onUpdate)
    } else {
        PhoneLayout(viewModel, tab, stack.lastOrNull(), onUpdate)
    }
    // La búsqueda ocupa toda la pantalla en cualquier tamaño.
    if (isWideScreen()) {
        AnimatedVisibility(
            visible = searching,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 },
        ) { SearchScreen(viewModel) }
    }
    // Los avisos (con su Deshacer) salen en un solo lugar para toda la app: arriba de la barra
    // fija, o al pie de la búsqueda.
    val messages = rememberMessages(viewModel)
    val overBar = stack.lastOrNull() != Screen.Search
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        SnackbarHost(messages, Modifier.navigationBarsPadding().padding(bottom = if (overBar) 72.dp else 8.dp))
    }
    val showDialog by viewModel.updateDialog.collectAsState()
    val update by viewModel.update.collectAsState()
    val release = update?.release
    if (showDialog && release != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissUpdateDialog,
            title = { Text("Versión ${release.versionName} disponible") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    release.notes.take(8).forEach { Text("• $it") }
                    if (release.notes.isEmpty()) Text("Se instala encima, sin perder tus listas.")
                }
            },
            confirmButton = { TextButton(onClick = onUpdate) { Text("Actualizar") } },
            dismissButton = { TextButton(onClick = viewModel::dismissUpdateDialog) { Text("Ahora no") } },
        )
    }

    // Después de actualizar, una vez: qué trae esta versión.
    val whatsNew by viewModel.whatsNew.collectAsState()
    whatsNew?.let { news ->
        AlertDialog(
            onDismissRequest = viewModel::dismissWhatsNew,
            icon = { Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(48.dp)) },
            title = { Text("Novedades de la ${news.versionName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    news.notes.take(10).forEach { Text("• $it") }
                    if (news.notes.isEmpty()) Text("Mejoras y correcciones.")
                }
            },
            confirmButton = { TextButton(onClick = viewModel::dismissWhatsNew) { Text("Listo") } },
        )
    }
}

@Composable
private fun TabContent(viewModel: MainViewModel, tab: Tab, selectedSymbol: String?, bottomPadding: Dp, onUpdate: () -> Unit) {
    AnimatedContent(targetState = tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab") { current ->
        when (current) {
            Tab.LISTS -> ListsScreen(viewModel, selectedSymbol, bottomPadding)
            Tab.MARKETS -> MarketsScreen(viewModel, selectedSymbol, bottomPadding)
            Tab.PORTFOLIO -> PortfolioScreen(viewModel, selectedSymbol, bottomPadding)
            Tab.SETTINGS -> SettingsScreen(viewModel, onUpdate, bottomPadding)
        }
    }
}

/** Teléfono, incluida la pantalla exterior: cápsula flotante con fondo desenfocado. */
@Composable
private fun PhoneLayout(viewModel: MainViewModel, tab: Tab, top: Screen?, onUpdate: () -> Unit) {
    val update by viewModel.update.collectAsState()
    // El detalle mantiene los cuatro destinos. La búsqueda usa el espacio completo para el teclado.
    val showBar = top != Screen.Search
    val hazeState = remember { HazeState() }
    val bottomPadding = if (showBar) FloatingNavClearance else 0.dp
    // Consumir el inset una sola vez, antes de ubicar contenido y cápsula.
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
            .then(if (showBar) Modifier.navigationBarsPadding() else Modifier),
    ) {
        Box(
            Modifier.fillMaxSize().then(if (showBar) Modifier.haze(hazeState) else Modifier),
        ) {
            TabContent(viewModel, tab, selectedSymbol = null, bottomPadding = bottomPadding, onUpdate = onUpdate)
            PhoneOverlay(viewModel, top, bottomPadding)
        }
        if (showBar) {
            FloatingTabBar(
                current = tab,
                onSelect = viewModel::selectTab,
                hazeState = hazeState,
                modifier = Modifier.align(Alignment.BottomCenter),
                badge = if (update != null) Tab.SETTINGS else null,
            )
        }
    }
}

/** Mantiene el detalle o la búsqueda durante la transición de salida. */
@Composable
private fun PhoneOverlay(viewModel: MainViewModel, top: Screen?, bottomPadding: Dp) {
    var shown by remember { mutableStateOf(top) }
    if (top != null) shown = top
    AnimatedVisibility(
        visible = top != null,
        enter = slideInHorizontally { it / 3 } + fadeIn(),
        exit = slideOutHorizontally { it / 3 } + fadeOut(),
    ) {
        when (val screen = shown) {
            Screen.Search -> SearchScreen(viewModel)
            is Screen.Detail -> DetailScreen(viewModel, screen.symbol, bottomPadding = bottomPadding)
            null -> Unit
        }
    }
}

/**
 * Pantalla ancha (foldable desplegado o tablet): la lista a la izquierda y el detalle a la derecha.
 * En un foldable en modo libro los paneles se separan justo en la bisagra. Con ancho mediano
 * (un foldable desplegado) las pestañas van en la barra fija abajo de la lista, para no
 * quitarle lugar; recién en tablets grandes pasan a una barra lateral.
 */
@Composable
private fun WideLayout(viewModel: MainViewModel, tab: Tab, detail: Screen.Detail?, onUpdate: () -> Unit) {
    val update by viewModel.update.collectAsState()
    val fold = rememberFoldingFeature()
    val bottomInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val hinge = fold?.takeIf { it.isBook }?.hingeDp()
        val expanded = maxWidth >= 840.dp && (hinge == null || hinge.first >= 420.dp)
        val railWidth = if (expanded) 80.dp else 0.dp
        val content = maxWidth - railWidth
        val listWidth = when {
            tab == Tab.SETTINGS -> content
            hinge != null -> (hinge.first - railWidth).coerceAtMost(content - 280.dp).coerceAtLeast(280.dp)
            expanded -> (content * 0.44f).coerceIn(328.dp, 480.dp)
            else -> content * 0.5f
        }
        val gap = if (hinge != null && tab != Tab.SETTINGS) hinge.second - hinge.first else 0.dp
        Row(Modifier.fillMaxSize()) {
            if (expanded) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxHeight().width(railWidth),
                    header = {
                        FloatingActionButton(onClick = { viewModel.open(Screen.Search) }, modifier = Modifier.padding(top = 8.dp)) {
                            Icon(Icons.Filled.Search, "Buscar")
                        }
                    },
                ) {
                    Spacer(Modifier.weight(1f))
                    Tab.entries.forEach { item ->
                        NavigationRailItem(
                            selected = tab == item,
                            onClick = { viewModel.selectTab(item) },
                            icon = { TabIcon(item, contentDescription = null, badge = item == Tab.SETTINGS && update != null) },
                            label = { Text(item.label) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
            Column(Modifier.width(listWidth).fillMaxHeight()) {
                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .then(if (!expanded) Modifier.consumeWindowInsets(bottomInsets) else Modifier),
                ) {
                    TabContent(viewModel, tab, detail?.symbol, bottomPadding = 0.dp, onUpdate = onUpdate)
                }
                if (!expanded) {
                    MainTabBar(
                        current = tab,
                        onSelect = viewModel::selectTab,
                        badge = if (update != null) Tab.SETTINGS else null,
                    )
                }
            }
            if (tab == Tab.SETTINGS) return@Row
            Spacer(Modifier.width(gap))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                AnimatedContent(targetState = detail?.symbol, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "pane") { symbol ->
                    if (symbol != null) {
                        DetailScreen(viewModel, symbol, inPane = true)
                    } else {
                        EmptyPane()
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPane() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(R.drawable.ic_tab_markets),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text("Elegí un símbolo", style = MaterialTheme.typography.titleMedium)
        Text(
            "Su gráfico y sus datos aparecen acá.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
