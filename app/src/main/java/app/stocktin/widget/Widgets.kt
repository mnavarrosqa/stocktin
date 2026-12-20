package app.stocktin.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.stocktin.alerts.AgendaNotifier
import app.stocktin.alerts.AlertNotifier
import app.stocktin.data.Dollar
import app.stocktin.data.MarketRefreshPolicy
import app.stocktin.data.Repository
import app.stocktin.data.QuoteRefresh
import app.stocktin.data.Settings
import java.util.concurrent.TimeUnit

object Widgets {

    suspend fun updateAll(context: Context) {
        runCatching {
            WatchlistWidget().updateAll(context)
            TickerWidget().updateAll(context)
            PortfolioWidget().updateAll(context)
        }
    }

    /** Los símbolos de todas las listas, de los widgets de un símbolo, de las alertas y de la cartera. */
    suspend fun symbolsInUse(context: Context): List<String> {
        // Si no se pueden leer los widgets, igual se actualizan las listas.
        val tickers = runCatching {
            GlanceAppWidgetManager(context).getGlanceIds(TickerWidget::class.java).mapNotNull { id ->
                getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[WidgetKeys.SYMBOL]
            }
        }.getOrDefault(emptyList())
        val repository = Repository.get(context)
        // Con algo en pesos, también lo que hace falta para el dólar CCL (el total en una sola moneda).
        val dollar = if (repository.holdings.value.keys.any { it.endsWith(".BA") }) Dollar.SYMBOLS else emptyList()
        return (repository.allSymbols() + tickers + repository.alerts.value.map { it.symbol } + repository.holdings.value.keys + dollar).distinct()
    }

    /** Trae cotizaciones nuevas (más [extra], si se pide), avisa las alertas cumplidas y redibuja los widgets. */
    suspend fun refresh(context: Context, extra: List<String> = emptyList()): Result<QuoteRefresh> {
        val repository = Repository.get(context)
        val result = repository.refresh((symbolsInUse(context) + extra).distinct())
        // Sin permiso de notificaciones las alertas no se consumen: si no, se cumplían y se borraban
        // sin que nadie se enterara.
        val saved = result.mapCatching { report ->
            repository.recordHistory(report)
            if (AlertNotifier.canNotify(context)) AlertNotifier.notify(context, repository.takeReachedAlerts(report))
            report
        }
        repository.refreshCalendar()
        AgendaNotifier.notifyToday(context)
        updateAll(context)
        return saved
    }
}

/** El botón ↻ del widget. */
class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Widgets.refresh(context)
    }
}

/** Actualiza las cotizaciones en segundo plano. */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        val repository = Repository.get(applicationContext)
        val recent = System.currentTimeMillis() - settings.lastRefresh in 0L until TimeUnit.MINUTES.toMillis(55)
        val periodic = tags.contains(RefreshScheduler.PERIODIC)
        if (periodic && settings.saveBatteryWhenClosed && recent &&
            MarketRefreshPolicy.allClosed(Widgets.symbolsInUse(applicationContext), repository.quotes.value, java.time.ZonedDateTime.now())) {
            return Result.success()
        }
        val result = Widgets.refresh(applicationContext)
        // No reintentar una respuesta parcial; dos reintentos como máximo si falló todo.
        return if (result.isSuccess) Result.success() else if (runAttemptCount < 2) Result.retry() else Result.failure()
    }
}

object RefreshScheduler {

    const val PERIODIC = "refresh-periodic"
    private const val NOW = "refresh-now"

    /** Programa la actualización periódica según Ajustes (o la cancela si es manual). */
    fun schedule(context: Context) {
        val minutes = Settings(context).refreshMinutes
        val work = WorkManager.getInstance(context)
        if (minutes <= 0) {
            work.cancelUniqueWork(PERIODIC)
            return
        }
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(minutes.toLong().coerceAtLeast(15), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .addTag(PERIODIC)
            .build()
        work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** Una actualización ya (por ejemplo, al poner un widget nuevo). */
    fun refreshNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }
}

abstract class StocktinWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        RefreshScheduler.schedule(context)
        RefreshScheduler.refreshNow(context)
    }
}

class WatchlistWidgetReceiver : StocktinWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WatchlistWidget()
}

class TickerWidgetReceiver : StocktinWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TickerWidget()
}
