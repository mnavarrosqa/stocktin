package app.stocktin.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Datos de Yahoo Finance (la misma fuente que su app). No hace falta clave: la cotización completa
 * pide una cookie y un "crumb" que se consiguen solos; si fallan, se arma con el gráfico del día.
 */
object YahooApi {

    private const val HOST = "https://query1.finance.yahoo.com"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"

    private val cookies = CookieManager(null, CookiePolicy.ACCEPT_ALL)

    @Volatile
    private var crumb: String? = null

    private val sparkCache = SparkCache()
    private val chartGate = Semaphore(6)
    private val backoff = YahooBackoff()

    /** Solo para las capturas de pantalla: respuestas armadas en vez de ir a Yahoo. */
    @Volatile
    var fakeResponses: ((url: String) -> String)? = null
        set(value) {
            field = value
            sparkCache.clear()
            crumb = null
        }

    init {
        CookieHandler.setDefault(cookies)
    }

    /** Cotizaciones con minigráfico del día, en el mismo orden que [symbols]. */
    suspend fun quotes(symbols: List<String>): List<Quote> = withContext(Dispatchers.IO) {
        if (symbols.isEmpty()) return@withContext emptyList()
        val unique = symbols.distinct()
        coroutineScope {
            var fullError: Exception? = null
            val bySymbol = try { fullQuotes(unique).filterValues(QuoteQuality::valid) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { fullError = e; emptyMap() }
            unique.map { symbol ->
                async {
                    val quote = bySymbol[symbol]
                    val cached = if (quote != null) sparkCache.get(symbol) else null
                    if (cached != null && quote != null) return@async quote.copy(spark = cached)
                    val chart = try {
                        chartGate.withPermit { chart(symbol, "1d", "5m", prePost = true) }.takeIf { it.symbol == symbol }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                    val spark = chart?.let(YahooParser::regularSession).orEmpty().filter(QuoteQuality::validPrice)
                    sparkCache.put(symbol, spark)
                    quote?.copy(spark = spark) ?: chart?.let(YahooParser::quoteFromChart)
                }
            }.awaitAll().filterNotNull().filter(QuoteQuality::valid).also {
                currentCoroutineContext().ensureActive()
                if (it.isEmpty()) throw fullError ?: IOException("No se recibieron cotizaciones válidas de Yahoo Finance")
            }
        }
    }

    suspend fun chart(symbol: String, range: ChartRange): Chart = withContext(Dispatchers.IO) {
        val chart = chart(symbol, range.range, range.interval, prePost = false)
        if (range == ChartRange.DAY && chart.aroundTheClock) {
            // Para las cripto, el día de Yahoo arranca a la medianoche UTC (las 21 en Argentina) y a
            // esa hora el gráfico quedaba con dos o tres puntos: se muestran las últimas 24 horas.
            val twoDays = chart(symbol, "2d", range.interval, prePost = false)
            val end = twoDays.timestamps.lastOrNull() ?: return@withContext chart
            twoDays.since(end - 24 * 3600)
        } else {
            chart
        }
    }

    /** El gráfico del día con pre-apertura y post-cierre. */
    suspend fun chartExtended(symbol: String): Chart = withContext(Dispatchers.IO) {
        chart(symbol, ChartRange.DAY.range, ChartRange.DAY.interval, prePost = true)
    }

    suspend fun search(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        YahooParser.parseSearch(get("$HOST/v1/finance/search?q=$q&quotesCount=12&newsCount=0&listsCount=0"))
    }

    suspend fun news(symbol: String): List<NewsItem> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(symbol, "UTF-8")
        YahooParser.parseNews(get("$HOST/v1/finance/search?q=$q&quotesCount=0&newsCount=8&listsCount=0"))
    }

    /** A qué se dedica la empresa y sus últimos balances (pide el crumb, como la cotización completa). */
    suspend fun company(symbol: String): CompanyInfo? = withContext(Dispatchers.IO) {
        val s = URLEncoder.encode(symbol, "UTF-8")
        val url = "$HOST/v10/finance/quoteSummary/$s?modules=assetProfile,earningsHistory&crumb="
        val body = try {
            get(url + URLEncoder.encode(crumb(), "UTF-8"))
        } catch (e: HttpException) {
            if (e.code != 401 && e.code != 403) throw e
            crumb = null
            get(url + URLEncoder.encode(crumb(), "UTF-8"))
        }
        Company.parse(body)
    }

    /** Las acciones de EE.UU. que más suben, bajan o se operan hoy. */
    suspend fun movers(kind: Movers, count: Int = 8): List<Quote> = withContext(Dispatchers.IO) {
        val url = "$HOST/v1/finance/screener/predefined/saved?scrIds=${kind.screenerId}&count=$count&formatted=false"
        val body = try {
            get(url)
        } catch (e: HttpException) {
            // Solo reintentar autenticación, no límites de solicitudes ni caídas.
            if (e.code != 401 && e.code != 403) throw e
            get(url + "&crumb=" + URLEncoder.encode(crumb(), "UTF-8"))
        }
        YahooParser.parseScreener(body)
    }

    /** Lo más buscado hoy en Yahoo Finance (EE.UU.). */
    suspend fun trending(): List<String> = withContext(Dispatchers.IO) {
        YahooParser.parseTrending(get("$HOST/v1/finance/trending/US?count=12"))
    }

    private fun chart(symbol: String, range: String, interval: String, prePost: Boolean): Chart {
        val s = URLEncoder.encode(symbol, "UTF-8")
        return YahooParser.parseChart(
            get("$HOST/v8/finance/chart/$s?range=$range&interval=$interval&includePrePost=$prePost"),
        )
    }

    private fun fullQuotes(symbols: List<String>): Map<String, Quote> {
        val list = URLEncoder.encode(symbols.joinToString(","), "UTF-8")
        val url = "$HOST/v7/finance/quote?symbols=$list&formatted=false&crumb="
        val body = try {
            get(url + URLEncoder.encode(crumb(), "UTF-8"))
        } catch (e: HttpException) {
            // El crumb vence: se pide otro una vez.
            if (e.code != 401 && e.code != 403) throw e
            crumb = null
            get(url + URLEncoder.encode(crumb(), "UTF-8"))
        }
        return YahooParser.parseQuotes(body).associateBy { it.symbol }
    }

    @Synchronized
    private fun crumb(): String {
        crumb?.let { return it }
        // fc.yahoo.com responde 404 pero deja la cookie que pide el crumb.
        runCatching { get("https://fc.yahoo.com") }
        val fresh = get("$HOST/v1/test/getcrumb").trim()
        if (fresh.isEmpty() || fresh.contains('<') || fresh.contains('{')) throw IOException("Sin crumb")
        crumb = fresh
        return fresh
    }

    /**
     * La agenda económica (`calendar.json`) tal como está en GitHub, para poder sumar fechas sin
     * sacar una versión nueva de la app.
     */
    suspend fun calendar(): String = withContext(Dispatchers.IO) { get(CALENDAR_URL) }

    /** Una serie de FRED (Reserva Federal de St. Louis) en CSV, desde [since] (yyyy-MM-dd). */
    suspend fun fred(series: String, since: String): String = withContext(Dispatchers.IO) {
        // FRED corta la conexión si el pedido dice ser un navegador y no lo es: va con nombre propio.
        get("https://fred.stlouisfed.org/graph/fredgraph.csv?id=$series&cosd=$since", userAgent = "Stocktin/1.0 (Android)")
    }

    private const val CALENDAR_URL =
        "https://raw.githubusercontent.com/mnavarrosqa/stocktin/main/app/src/main/assets/calendar.json"

    class HttpException(val code: Int) : IOException("Yahoo respondió $code")

    private fun get(url: String, userAgent: String = USER_AGENT): String {
        fakeResponses?.let { return it(url) }
        val target = URL(url)
        val yahoo = target.host == "yahoo.com" || target.host.endsWith(".yahoo.com")
        if (yahoo) {
            val remaining = backoff.remainingMs()
            if (remaining > 0) throw IOException("Yahoo temporalmente no disponible; reintentá en " + ((remaining + 999) / 1000) + " s")
        }
        val connection = (target.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/json,text/plain,*/*")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                if (yahoo) backoff.recordFailure(code, connection.getHeaderField("Retry-After"))
                throw HttpException(code)
            }
            return connection.inputStream.bufferedReader().use { it.readText() }.also { if (yahoo) backoff.recordSuccess() }
        } finally {
            connection.disconnect()
        }
    }
}
