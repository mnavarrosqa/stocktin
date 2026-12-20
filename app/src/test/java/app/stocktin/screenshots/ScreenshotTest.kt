package app.stocktin.screenshots

import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import app.stocktin.data.Repository
import app.stocktin.data.Quote
import app.stocktin.data.QuoteRefresh
import java.time.LocalDate
import java.time.ZoneId
import app.stocktin.data.YahooApi
import app.stocktin.ui.MainActivity
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import androidx.window.layout.FoldingFeature
import androidx.window.testing.layout.FoldingFeature as fakeFoldingFeature
import androidx.window.testing.layout.TestWindowLayoutInfo
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * Capturas de pantalla de la app con datos armados ([FakeYahoo]). Se generan en CI con
 * `./gradlew recordRoborazziDebug` y quedan en la rama `screenshots`, para revisar la interfaz
 * sin un teléfono a mano.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = PHONE)
class ScreenshotTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    /** Para simular la bisagra de un foldable. */
    @get:Rule
    val windowLayout = WindowLayoutInfoPublisherRule()

    @Before
    fun setUp() {
        YahooApi.fakeResponses = FakeYahoo::respond
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putBoolean("auto_check_updates", false)
            .putBoolean("asked_notifications", true)
            .putString("recent_searches", "MELI\nTSLA")
            .commit()
        // Una cartera chica para que se vean la tarjeta de arriba y "Tu posición".
        Repository.get(context).setHolding("NVDA", 12.0, 160.0)
        Repository.get(context).setHolding("AAPL", 5.0, 245.0)
        val repository = Repository.get(context)
        // Historial ficticio SOLO para capturas/pruebas, mediante el mismo método de persistencia.
        val symbols = repository.holdings.value.keys.toSet()
        for (days in 21L downTo 1L) {
            val at = LocalDate.now().minusDays(days).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val known = symbols.associateWith { symbol ->
                val price = 170.0 + (21 - days) * 2.0 + kotlin.math.sin(days.toDouble()) * 10
                Quote(symbol, symbol, price, 0.0, 0.0, price, "USD", "CLOSED", time = at / 1000, receivedAt = at)
            }
            repository.recordHistory(QuoteRefresh(symbols, known), at)
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
    }

    private fun launch() {
        ActivityScenario.launch(MainActivity::class.java)
        settle()
    }

    /** Deja que lleguen las respuestas (en otros hilos) y que terminen las animaciones. */
    private fun settle() {
        repeat(6) {
            compose.waitForIdle()
            Thread.sleep(200)
            ShadowLooper.idleMainLooper()
        }
        compose.waitForIdle()
    }

    /** Baja la lista hasta [symbol] (la tarjeta de la cartera lo puede dejar fuera de la pantalla) y lo abre. */
    private fun openSymbol(symbol: String) {
        val list = compose.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performScrollToNode(hasText(symbol))
        settle()
        compose.onAllNodesWithText(symbol).onFirst().performClick()
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("screenshots/$name.png")

    @Test
    fun lists() {
        launch()
        shot("01_listas")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun suggestions() {
        launch()
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Ideas para armar listas"))
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.35f) }
        settle()
        shot("01c_ideas_de_listas")
        compose.onNodeWithText("Las 7 magníficas").performClick()
        settle()
        captureScreenRoboImage("screenshots/01d_lista_sugerida.png")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun newList() {
        launch()
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Nueva"))
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performTouchInput { swipeUp(startY = bottom * .7f, endY = bottom * .45f) }
        settle()
        compose.onNodeWithText("Nueva").performClick()
        settle()
        captureScreenRoboImage("screenshots/01e_nueva_lista.png")
    }

    @Test
    fun listsHiddenBalance() {
        launch()
        compose.onNodeWithContentDescription("Ocultar saldo").performClick()
        settle()
        shot("01b_listas_saldo_oculto")
        // Se deja como estaba para las demás capturas.
        compose.onNodeWithContentDescription("Mostrar saldo").performClick()
        settle()
    }

    @Test
    @Config(qualifiers = "$PHONE_SIZE-night-xxhdpi")
    fun listsDark() {
        launch()
        shot("02_listas_oscuro")
    }

    @Test
    fun portfolioTabAndPrivacy() {
        launch()
        compose.onNodeWithTag("tab-PORTFOLIO").performClick()
        settle()
        compose.onNodeWithText("Valor de tu cartera").assertExists()
        shot("02b_cartera")
        compose.onNodeWithContentDescription("Ocultar saldo").performClick()
        settle()
        compose.onNodeWithText("Historial oculto").assertExists()
        compose.onNodeWithContentDescription("Mostrar saldo").performClick()
        settle()
        compose.onNodeWithText("Historial oculto").assertDoesNotExist()
        compose.onNodeWithTag("tab-LISTS").performClick()
        settle()
        compose.onNodeWithContentDescription("Buscar").assertExists()
    }

    @Test
    fun markets() {
        launch()
        compose.onNodeWithTag("tab-MARKETS").performClick()
        settle()
        compose.onNodeWithContentDescription("Actualizar mercados").assertExists()
        shot("03_mercados")
        compose.onRoot().performTouchInput { swipeUp() }
        settle()
        shot("03b_mercados_abajo")
    }

    @Test
    fun detail() {
        launch()
        openSymbol("NVDA")
        settle()
        shot("04_detalle")
        compose.onRoot().performTouchInput { swipeUp() }
        settle()
        shot("05_detalle_abajo")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun agendaEvent() {
        launch()
        compose.onNodeWithTag("tab-MARKETS").performClick()
        settle()
        // El primer evento de la agenda que no sea un balance (depende del día en que corre).
        val label = listOf("Empleo", "Inflación", "PBI", "Fed").first { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText(label).onFirst().performClick()
        settle()
        captureScreenRoboImage("screenshots/03c_evento_agenda.png")
    }

    @Test
    fun candles() {
        launch()
        openSymbol("NVDA")
        settle()
        compose.onNodeWithText("6M").performClick()
        settle()
        compose.onNodeWithText("Velas").performClick()
        compose.onNodeWithText("Medias 50/200").performClick()
        settle()
        shot("04e_detalle_velas")
    }

    @Test
    fun compare() {
        launch()
        openSymbol("NVDA")
        settle()
        compose.onNodeWithText("vs S&P 500").performClick()
        settle()
        shot("04c_detalle_vs_sp500")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun cedears() {
        launch()
        openSymbol("NVDA")
        settle()
        val edit = compose.onNodeWithText("Editar")
        edit.performScrollTo()
        settle()
        // performScrollTo solo considera el viewport del scroll, no la cápsula superpuesta.
        // Como en un teléfono, desplazamos la acción hasta dejarla completamente por encima
        // de la barra antes de tocarla.
        val bar = compose.onNodeWithTag("floating-tab-bar", useUnmergedTree = true)
        val barTop = bar.fetchSemanticsNode().boundsInRoot.top
        if (edit.fetchSemanticsNode().boundsInRoot.bottom >= barTop) {
            compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.72f, endY = bottom * 0.52f, durationMillis = 650) }
            settle()
        }
        org.junit.Assert.assertTrue(
            "Editar tiene que quedar visible por encima de la cápsula",
            edit.fetchSemanticsNode().boundsInRoot.bottom < bar.fetchSemanticsNode().boundsInRoot.top,
        )
        edit.assertIsDisplayed().performClick()
        settle()
        compose.onNodeWithText("CEDEARs").performClick()
        settle()
        captureScreenRoboImage("screenshots/04d_posicion_cedears.png")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun alert() {
        launch()
        openSymbol("NVDA")
        settle()
        compose.onNodeWithContentDescription("Nueva alerta de precio").performClick()
        settle()
        // La hoja va en otra ventana: se captura la pantalla entera.
        captureScreenRoboImage("screenshots/04b_nueva_alerta.png")
    }

    @Test
    fun search() {
        launch()
        compose.onNodeWithContentDescription("Buscar").performClick()
        settle()
        shot("06_busqueda")
    }

    @Test
    fun settings() {
        launch()
        compose.onNodeWithTag("tab-SETTINGS").performClick()
        settle()
        shot("07_ajustes")
        compose.onRoot().performTouchInput { swipeUp() }
        settle()
        shot("07b_ajustes_abajo")
    }

    /** Pantalla exterior angosta: todos los destinos y acciones se ven y responden. */
    @Test
    @Config(qualifiers = COVER)
    fun foldedCoverNavigation() {
        launch()
        fun assertBar() {
            compose.onNodeWithTag("floating-tab-bar", useUnmergedTree = true).assertIsDisplayed()
            listOf("LISTS", "MARKETS", "PORTFOLIO", "SETTINGS").forEach { tab ->
                compose.onNodeWithTag("tab-$tab").assertIsDisplayed()
                compose.onNodeWithTag("nav-icon-$tab", useUnmergedTree = true).assertIsDisplayed()
            }
        }
        assertBar()
        compose.onNodeWithTag("tab-LISTS").assertIsSelected()
        listOf("Buscar", "Actualizar", "Más").forEach { label ->
            compose.onNodeWithContentDescription(label, useUnmergedTree = true).assertIsDisplayed()
        }
        shot("21_plegado_listas")
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("NVDA"))
        settle()
        compose.onNodeWithTag("asset-logo-NVDA", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Más").performClick()
        settle()
        compose.onNodeWithText("Ordenar y quitar símbolos").assertIsDisplayed()
        compose.onNodeWithText("Ordenar y quitar símbolos").performClick()
        settle()
        compose.onNodeWithText("Listo").assertIsDisplayed().performClick()
        settle()
        openSymbol("NVDA")
        settle()
        assertBar()
        compose.onNodeWithContentDescription("Nueva alerta de precio", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("En tus listas", useUnmergedTree = true).assertIsDisplayed()
        shot("22_plegado_detalle")
        // La lista queda compuesta detrás del detalle durante la navegación.
        // Comprobar el logo de la cabecera, no el de la fila de origen.
        compose.onNode(
            hasTestTag("asset-logo-NVDA") and hasAnyAncestor(hasTestTag("detail-quote-header")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        compose.onNodeWithTag("tab-MARKETS").performClick()
        settle()
        assertBar()
        compose.onNodeWithTag("tab-MARKETS").assertIsSelected()
        compose.onNodeWithContentDescription("Actualizar mercados", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Buscar", useUnmergedTree = true).assertIsDisplayed()
        shot("23_plegado_mercados")
        compose.onNodeWithTag("tab-PORTFOLIO").performClick()
        settle()
        assertBar()
        compose.onNodeWithContentDescription("Actualizar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("tab-SETTINGS").performClick()
        settle()
        assertBar()
        compose.onNodeWithContentDescription("Buscar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Buscar").performClick()
        settle()
        compose.onNodeWithTag("floating-tab-bar", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Volver").performClick()
        settle()
        assertBar()
        compose.onNodeWithTag("tab-SETTINGS").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "w320dp-h700dp-night-xxhdpi")
    fun foldedCoverDark() {
        launch()
        compose.onNodeWithTag("floating-tab-bar", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("nav-icon-LISTS", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithTag("nav-icon-SETTINGS", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Buscar", useUnmergedTree = true).assertIsDisplayed()
        shot("24_plegado_oscuro")
    }

    @Test
    @Config(qualifiers = COVER)
    fun foldedCoverElasticTransition() {
        launch()
        val indicator = compose.onNodeWithTag("floating-tab-indicator", useUnmergedTree = true)
        val lists = compose.onNodeWithTag("tab-LISTS")
        val markets = compose.onNodeWithTag("tab-MARKETS")
        val original = indicator.fetchSemanticsNode().boundsInRoot
        shot("25_elastica_inicio")
        compose.mainClock.autoAdvance = false
        try {
            markets.performClick()
            compose.mainClock.advanceTimeBy(112)
            val moving = indicator.fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertTrue("Debe estirarse durante la transición", moving.width > original.width + 1f)
            org.junit.Assert.assertTrue("Debe avanzar hacia Mercados", moving.center.x > original.center.x)
            shot("26_elastica_estiramiento")

            // Una pulsación durante el movimiento retargetea la misma pastilla.
            compose.onNodeWithTag("tab-SETTINGS").performClick()
            compose.mainClock.advanceTimeBy(48)
            lists.performClick()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        settle()
        lists.assertIsSelected()
        val returned = indicator.fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals(original.width, returned.width, 2f)
        org.junit.Assert.assertEquals(original.center.x, returned.center.x, 2f)
        markets.performClick()
        settle()
        markets.assertIsSelected()
        val target = markets.fetchSemanticsNode().boundsInRoot
        val arrived = indicator.fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals(target.width, arrived.width, 2f)
        org.junit.Assert.assertEquals(target.center.x, arrived.center.x, 2f)
        shot("27_elastica_destino")
    }

    @Test
    @Config(qualifiers = UNFOLDED)
    fun unfolded() {
        launch()
        openSymbol("QQQ")
        settle()
        shot("08_desplegado")
    }

    /** Foldable desplegado con la bisagra vertical en el medio (modo libro), como un Galaxy Z Fold. */
    @Test
    @Config(qualifiers = FOLD)
    fun foldBook() {
        ActivityScenario.launch(MainActivity::class.java).onActivity { activity ->
            val hinge = fakeFoldingFeature(activity = activity, size = 20, state = FoldingFeature.State.FLAT, orientation = FoldingFeature.Orientation.VERTICAL)
            windowLayout.overrideWindowLayoutInfo(TestWindowLayoutInfo(listOf(hinge)))
        }
        settle()
        shot("09_fold_libro")
        openSymbol("NVDA")
        settle()
        shot("10_fold_libro_detalle")
    }

    @Test
    @Config(qualifiers = TABLET)
    fun tablet() {
        launch()
        openSymbol("NVDA")
        settle()
        shot("11_tablet")
    }
}

const val COVER = "w320dp-h700dp-xxhdpi"
const val FOLD = "w690dp-h800dp-xhdpi"
const val TABLET = "w1280dp-h800dp-land-mdpi"
private const val PHONE_SIZE = "w411dp-h914dp"
const val PHONE = "$PHONE_SIZE-xxhdpi"
const val UNFOLDED = "w841dp-h701dp-land-xhdpi"
