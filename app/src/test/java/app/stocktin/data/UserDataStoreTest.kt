package app.stocktin.data

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UserDataStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val data = BackupData(Storage.DEFAULT_LISTS, listOf(Holding("AAPL", 10.0, 100.0)), emptyList(), mapOf("AAPL" to "Nota"))

    @Test fun `guardado y restauracion reemplazan una instantanea completa`() {
        val store = UserDataStore(temp.root)
        assertNull(store.load())
        store.save(data)
        val replacement = data.copy(holdings = emptyList(), notes = emptyMap())
        store.restore(data, replacement)
        assertEquals(replacement, UserDataStore(temp.root).load())
        assertEquals(data, Backup.fromJson(store.recoveryText()))
    }

    @Test fun `si no se puede guardar recuperacion no se reemplaza la cartera`() {
        val store = UserDataStore(temp.root)
        store.save(data)
        File(temp.root, "user-data-recovery.json").mkdir()
        File(temp.root, "user-data-recovery.json/occupied").writeText("not a file")
        assertThrows(Exception::class.java) { store.restore(data, data.copy(holdings = emptyList())) }
        assertEquals(data, UserDataStore(temp.root).load())
    }

    @Test fun `snapshot corrupto no se interpreta como vacio`() {
        File(temp.root, "user-data.json").writeText("""{"app":"stocktin","version":2}""")
        assertThrows(Exception::class.java) { UserDataStore(temp.root).load() }
    }

    @Test fun `fallo antes del reemplazo se conserva el archivo original`() {
        val store = UserDataStore(temp.root)
        store.save(data)
        val invalid = data.copy(holdings = listOf(Holding("AAPL", Double.NaN, 100.0)))
        assertThrows(Exception::class.java) { store.save(invalid) }
        assertEquals(data, store.load())
    }
    @Test fun `migracion lee archivos legacy y los conserva intactos`() {
        val legacy = File(temp.root, "holdings.json")
        val original = Portfolio.toJson(data.holdings)
        legacy.writeText(original)
        File(temp.root, "notes.json").writeText(org.json.JSONObject(data.notes).toString())
        val store = UserDataStore(temp.root)
        val loaded = store.loadLegacy()
        assertEquals(data, loaded)
        val changed = PortfolioLedger.add(loaded, Trade("x", "AAPL", "2026-12-18", 2.0, 110.0, true),
            java.time.LocalDate.parse("2026-12-19"))
        store.save(changed)
        assertEquals(changed, UserDataStore(temp.root).load())
        assertEquals(original, legacy.readText())
    }

    @Test fun `backup incompleto no sobreescribe snapshot ni recuperacion`() {
        val store = UserDataStore(temp.root)
        store.save(data)
        val invalid = data.copy(lists = emptyList())
        assertThrows(Exception::class.java) { store.restore(data, invalid) }
        assertFalse(store.hasRecovery())
        assertEquals(data, store.load())
    }

    @Test fun `escritura de archivo legacy dañado no se interpreta como cartera vacia`() {
        File(temp.root, "holdings.json").writeText("""[{"shares":2}]""")
        assertThrows(Exception::class.java) { UserDataStore(temp.root).loadLegacy() }
    }
}
