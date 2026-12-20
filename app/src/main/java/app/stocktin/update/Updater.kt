package app.stocktin.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageInstaller
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Una versión publicada en GitHub. */
data class Release(
    val versionCode: Int,
    val versionName: String,
    /** Novedades, una por renglón. */
    val notes: List<String>,
    val apkUrl: String,
    val sizeBytes: Long,
    /** Fecha de publicación (ISO 8601), si GitHub la dio. */
    val publishedAt: String? = null,
)

/**
 * Busca versiones nuevas en las releases de GitHub, las descarga y se las pasa al instalador de
 * Android. Como todas las versiones se firman con la misma clave, se instalan encima sin perder nada.
 */
class Updater(context: Context) {

    /** GitHub no deja hacer más consultas por un rato (no es un problema de conexión). */
    class RateLimited : java.io.IOException("GitHub limitó las consultas")

    private val appContext = context.applicationContext
    val supportsSelfUpdate: Boolean get() = UpdatePolicy.allowsProductionUpdates(appContext.packageName)

    private fun requireProductionUpdates() {
        check(supportsSelfUpdate) { "Stocktin QA se actualiza únicamente instalando el APK de pruebas" }
    }

    val installedVersionCode: Int
        get() = appContext.packageManager.getPackageInfo(appContext.packageName, 0).longVersionCode.toInt()

    val installedVersionName: String
        get() = appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()

    /**
     * La última versión publicada, o null si no hay una más nueva que la instalada. Si la API de
     * GitHub no responde (sin iniciar sesión deja 60 consultas por hora por IP, y en los datos
     * móviles muchos teléfonos comparten la misma), se averigua por la página de releases.
     */
    suspend fun checkForUpdate(): Release? = withContext(Dispatchers.IO) {
        if (!supportsSelfUpdate) return@withContext null
        val latest = runCatching { parseRelease(getJson("$API/releases/latest") as JSONObject) }
            .recoverCatching { api -> latestFromWeb() ?: throw api }
            .getOrThrow()
        latest.takeIf { it.versionCode > installedVersionCode }
    }

    /**
     * Plan B sin la API: github.com/…/releases/latest redirige a la página de la última versión,
     * y el APK siempre se llama stocktin.apk. Sin las novedades (esas solo las da la API).
     */
    private fun latestFromWeb(): Release? {
        val connection = (URL("$RELEASES_PAGE/latest").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            instanceFollowRedirects = false
        }
        try {
            val location = connection.getHeaderField("Location") ?: return null
            val tag = location.substringAfterLast("/tag/", "").takeIf { it.isNotBlank() } ?: return null
            return Release(
                versionCode = versionCodeOf(tag) ?: return null,
                versionName = tag.removePrefix("v"),
                notes = emptyList(),
                apkUrl = "$RELEASES_PAGE/download/$tag/stocktin.apk",
                sizeBytes = 0,
                publishedAt = null,
            )
        } finally {
            connection.disconnect()
        }
    }

    /** Las últimas versiones publicadas, la más nueva primero. */
    suspend fun releases(limit: Int = 15): List<Release> = withContext(Dispatchers.IO) {
        if (!supportsSelfUpdate) return@withContext emptyList()
        val array = getJson("$API/releases?per_page=$limit") as JSONArray
        (0 until array.length()).mapNotNull { runCatching { parseRelease(array.getJSONObject(it)) }.getOrNull() }
    }

    /** La versión [versionCode], para mostrar sus novedades después de actualizar. */
    suspend fun release(versionCode: Int): Release? = withContext(Dispatchers.IO) {
        if (!supportsSelfUpdate) return@withContext null
        runCatching { parseRelease(getJson("$API/releases/tags/v0.1.$versionCode") as JSONObject) }.getOrNull()
    }

    /** Descarga el APK de [release] a la caché de la app, informando el avance de 0 a 1. */
    suspend fun download(release: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        requireProductionUpdates()
        val dir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "stocktin-${release.versionCode}.apk")
        val connection = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
        }
        try {
            if (connection.responseCode !in 200..299) error("No se pudo descargar (${connection.responseCode})")
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: release.sizeBytes
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        if (total > 0) onProgress((copied.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        target
    }

    /** Borra los APK bajados (después de actualizar ya no hacen falta). */
    fun clearDownloads() {
        File(appContext.cacheDir, "updates").listFiles()?.forEach { it.delete() }
    }

    /** La primera vez, Android tiene que dejar que Stocktin instale apps. */
    fun canInstall(): Boolean = supportsSelfUpdate && appContext.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(): Intent {
        requireProductionUpdates()
        return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${appContext.packageName}"))
    }

    /**
     * Le pasa el APK al instalador de Android: muestra "¿Actualizar Stocktin?" y, al confirmar, la
     * instala encima (misma firma, no se pierde nada) y la vuelve a abrir.
     */
    suspend fun install(apk: File) = withContext(Dispatchers.IO) {
        requireProductionUpdates()
        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(appContext.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("stocktin.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val callback = PendingIntent.getBroadcast(
                appContext,
                sessionId,
                Intent(appContext, InstallResultReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(callback.intentSender)
        }
    }

    /** Por si algo falla: la descarga en el navegador. */
    fun browserIntent(release: Release): Intent {
        requireProductionUpdates()
        return Intent(Intent.ACTION_VIEW, Uri.parse(release.apkUrl))
    }

    private fun getJson(url: String): Any {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            val code = connection.responseCode
            if (code == 403 || code == 429) throw RateLimited()
            if (code !in 200..299) error("GitHub respondió $code")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            return if (body.trimStart().startsWith("[")) JSONArray(body) else JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseRelease(json: JSONObject): Release {
        val tag = json.getString("tag_name")
        val assets = json.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.getString("name").endsWith(".apk") }
            ?: error("La versión $tag no tiene APK")
        return Release(
            versionCode = versionCodeOf(tag) ?: error("No se entiende la versión $tag"),
            versionName = tag.removePrefix("v"),
            notes = parseNotes(json.optString("body")),
            apkUrl = apk.getString("browser_download_url"),
            sizeBytes = apk.optLong("size"),
            publishedAt = json.optString("published_at").takeIf { it.isNotBlank() && it != "null" },
        )
    }

    companion object {
        private const val API = "https://api.github.com/repos/mnavarrosqa/stocktin"
        private const val APK_MIME = "application/vnd.android.package-archive"
        const val RELEASES_PAGE = "https://github.com/mnavarrosqa/stocktin/releases"
        const val REPO_PAGE = "https://github.com/mnavarrosqa/stocktin"
        /** Siempre baja la última versión (para compartir la app). */
        const val DOWNLOAD_URL = "https://github.com/mnavarrosqa/stocktin/releases/latest/download/stocktin.apk"

        /** Lo que se manda al compartir la app. */
        fun shareIntent(): Intent {
            val text = "Te paso Stocktin, una app para seguir acciones, cripto y el dólar, con widgets para la " +
                "pantalla de inicio y alertas de precio. Bajala desde el teléfono (Android 9 o más):\n$DOWNLOAD_URL"
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Stocktin")
                .putExtra(Intent.EXTRA_TEXT, text)
            return Intent.createChooser(send, "Compartir Stocktin")
        }

        /** Las versiones se publican como "v0.1.<versionCode>". */
        fun versionCodeOf(tag: String): Int? = Regex("(\\d+)$").find(tag)?.value?.toIntOrNull()

        /** Pasa las notas de la release (markdown simple) a renglones de texto. */
        fun parseNotes(body: String): List<String> =
            body.lines()
                .map { it.trim() }
                .filter { it.startsWith("- ") || it.startsWith("* ") }
                .map { it.drop(2).trim() }
                .filter { it.isNotEmpty() }
    }
}
