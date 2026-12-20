package app.stocktin.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.OffsetDateTime

/**
 * Una sola instantánea para los datos del usuario: cartera y operaciones, historial, listas,
 * alertas y notas. El reemplazo atómico evita que un cierre deje archivos de distintas versiones.
 * Los archivos viejos se conservan sin modificar como respaldo de migración.
 */
internal class UserDataStore(private val directory: File) {
    private val file = File(directory, "user-data.json")
    private val recovery = File(directory, "user-data-recovery.json")

    fun load(): BackupData? = if (file.exists()) Backup.fromJson(file.readText()) else null
    /** Lectura de las seis secciones legacy, sin modificar los archivos originales. */
    fun loadLegacy(): BackupData {
        fun array(name: String, default: String = "[]"): JSONArray {
            val source = File(directory, name)
            return JSONArray(if (source.exists()) source.readText() else default)
        }
        fun obj(name: String): JSONObject {
            val source = File(directory, name)
            return JSONObject(if (source.exists()) source.readText() else "{}")
        }
        return Backup.fromJson(JSONObject()
            .put("app", "stocktin").put("version", 1)
            .put("lists", array("watchlists.json", Storage.listsToJson(Storage.DEFAULT_LISTS)))
            .put("holdings", array("holdings.json"))
            .put("alerts", array("alerts.json"))
            .put("notes", obj("notes.json"))
            .put("trades", array("trades.json"))
            .put("history", obj("history.json"))
            .toString())
    }

    fun hasRecovery(): Boolean = recovery.isFile
    fun recoveryText(): String = recovery.readText().also { Backup.fromJson(it) }

    fun save(data: BackupData) = writeSnapshot(file, data)

    fun restore(previous: BackupData, replacement: BackupData, preserveUnreadable: Boolean = false) {
        // Validar antes de tocar incluso el archivo de recuperación.
        val replacementText = encode(replacement)
        // Si no se pudo guardar la copia previa, no cambiar nada.
        if (preserveUnreadable) {
            // Conserva el archivo corrupto y los JSON legacy para diagnóstico y recuperación manual.
            if (file.isFile) {
                val preserved = File(directory, "user-data-unreadable-${System.currentTimeMillis()}.json")
                Files.copy(file.toPath(), preserved.toPath())
            }
        } else {
            writeSnapshot(recovery, previous)
        }
        writeAtomically(file, replacementText)
    }

    private fun encode(data: BackupData): String {
        val text = Backup.toJson(data, OffsetDateTime.now().toString())
        // No escribir un snapshot que no podamos leer al reiniciar.
        Backup.fromJson(text)
        return text
    }

    private fun writeSnapshot(target: File, data: BackupData) = writeAtomically(target, encode(data))

    companion object {
        /** Temporal único en el mismo filesystem; el movimiento debe ser atómico o fallar. */
        internal fun writeAtomically(file: File, text: String) {
            val tmp = File.createTempFile(file.name, ".tmp", file.parentFile)
            try {
                FileOutputStream(tmp).use { output ->
                    output.write(text.toByteArray(Charsets.UTF_8))
                    output.fd.sync()
                }
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                tmp.delete()
            }
        }
    }
}
