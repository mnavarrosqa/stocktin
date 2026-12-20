package app.stocktin.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

    private val data = BackupData(
        lists = listOf(Watchlist("a", "Mi lista", listOf("AAPL", "GGAL.BA"))),
        holdings = listOf(Holding("AAPL", 2.0, 150.0), Holding("MSFT.BA", 5.0, 19990.0)),
        alerts = listOf(Alert("x", "AAPL", 200.0, above = true, created = 1)),
        notes = mapOf("AAPL" to "Comprar si baja a 180\\ny vender a 260"),
    )

    @Test
    fun `ida y vuelta sin perder nada`() {
        val text = Backup.toJson(data, "2026-11-14T10:00:00-03:00")
        assertEquals(data, Backup.fromJson(text))
    }

    @Test
    fun `rechaza archivos que no son de stocktin`() {
        val error = runCatching { Backup.fromJson("""{"hola":1}""") }.exceptionOrNull()
        assertEquals("El archivo no es una copia de Stocktin", error?.message)
        assertTrue(runCatching { Backup.fromJson("no es json") }.isFailure)
    }

    @Test
    fun `resumen en criollo`() {
        assertEquals("1 lista, 2 posiciones, 1 alerta y 1 nota", Backup.summary(data))
    }
}

class BackupValidationTest {
    private val data = BackupData(Storage.DEFAULT_LISTS, listOf(Holding("AAPL", 2.0, 150.0)), emptyList(), emptyMap())
    private fun json() = org.json.JSONObject(Backup.toJson(data, "2026-12-19T00:00:00Z"))

    @Test fun `no acepta backup truncado ni version desconocida`() {
        assertTrue(runCatching { Backup.fromJson("""{"app":"stocktin","version":1}""") }.isFailure)
        assertTrue(runCatching { Backup.fromJson(json().put("version", 99).toString()) }.isFailure)
        assertTrue(runCatching { Backup.fromJson(json().apply { remove("history") }.toString()) }.isFailure)
    }

    @Test fun `no descarta silenciosamente registros invalidos ni duplicados`() {
        val bad = json().put("holdings", org.json.JSONArray("""[{"symbol":"AAPL","shares":2}]"""))
        assertTrue(runCatching { Backup.fromJson(bad.toString()) }.isFailure)
        val duplicate = json().put("holdings", org.json.JSONArray("""[{"symbol":"AAPL","shares":2,"cost":150},{"symbol":"AAPL","shares":1,"cost":100}]"""))
        assertTrue(runCatching { Backup.fromJson(duplicate.toString()) }.isFailure)
    }

    @Test fun `backup v1 admite secciones incorporadas posteriormente ausentes`() {
        val old = json().put("version", 1).apply { remove("openingHoldings"); remove("trades"); remove("history") }
        assertEquals(data, Backup.fromJson(old.toString()))
    }

    @Test fun `backup con campos vacios intencionales es valido`() {
        val empty = data.copy(holdings = emptyList())
        assertEquals(empty, Backup.fromJson(Backup.toJson(empty, "2026-12-19T00:00:00Z")))
    }
    @Test fun `importacion respeta limite de archivo`() {
        val oversized = java.io.ByteArrayInputStream(ByteArray(Backup.MAX_IMPORT_BYTES + 1))
        assertTrue(runCatching { Backup.readImport(oversized) }.isFailure)
    }
}
