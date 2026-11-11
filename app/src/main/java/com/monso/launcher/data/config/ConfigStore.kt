package com.monso.launcher.data.config

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

/**
 * Guarda la configuración en un archivo JSON con escritura atómica.
 *
 * Además guarda una copia de la última configuración que se leyó bien: si el archivo se estropea (o una versión
 * nueva no lo entiende), se recupera de esa copia en vez de empezar de cero, y el archivo estropeado se aparta para
 * no perderlo. Antes de restaurar una copia de seguridad se guarda la configuración de ese momento, para poder
 * deshacerlo.
 */
class ConfigStore(context: Context, private val scope: CoroutineScope) {
    private val dir = context.filesDir
    private val file = AtomicFile(File(dir, "config.json"))
    private val lastGood = AtomicFile(File(dir, "config.bueno.json"))
    private val beforeImport = File(dir, "config.antes-de-restaurar.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    /** Cómo se ha cargado: normal, recuperada de la copia o de serie porque no se pudo leer. */
    var loadedFrom: String = "archivo"
        private set

    private val state = MutableStateFlow(load())
    val config: StateFlow<LauncherConfig> = state.asStateFlow()
    private val pending = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val current: LauncherConfig get() = state.value

    init {
        scope.launch(Dispatchers.IO) {
            when (loadedFrom) {
                // La que se acaba de leer bien pasa a ser la copia buena.
                "archivo" -> write(lastGood, state.value)
                // Recuperada de la copia: se vuelve a guardar ya, para que el archivo principal quede bien.
                "copia" -> write(file, state.value)
            }
            pending.collect {
                delay(300)
                write(file, state.value)
            }
        }
    }

    fun update(transform: (LauncherConfig) -> LauncherConfig) {
        state.update(transform)
        pending.tryEmit(Unit)
    }

    /** Copia de la configuración para guardarla fuera (sin las claves de la IA, que van aparte). */
    fun exportJson(): String = json.encodeToString(LauncherConfig.serializer(), state.value)

    /**
     * Restaura una copia. Devuelve false si el archivo no es una configuración de Monso (antes cualquier JSON valía y
     * podía dejarlo todo de serie). La configuración de antes queda guardada para [undoImport].
     */
    fun importJson(text: String): Boolean {
        if (!ConfigCheck.looksLikeConfig(text)) return false
        val restored = runCatching { json.decodeFromString(LauncherConfig.serializer(), text) }.getOrNull() ?: return false
        // Pequeño y poco frecuente: se guarda ya, para que «Deshacer» salga en cuanto se restaura.
        runCatching { beforeImport.writeText(exportJson()) }
        state.value = ConfigCheck.sanitize(restored)
        pending.tryEmit(Unit)
        return true
    }

    /** Si se ha restaurado una copia hace menos de un día y se puede volver a como estaba. */
    fun canUndoImport(): Boolean =
        beforeImport.exists() && System.currentTimeMillis() - beforeImport.lastModified() < 24 * 3_600_000L

    /** Vuelve a la configuración de antes de restaurar la copia. */
    fun undoImport(): Boolean {
        val text = runCatching { beforeImport.readText() }.getOrNull() ?: return false
        val previous = decode(text) ?: return false
        state.value = previous
        pending.tryEmit(Unit)
        runCatching { beforeImport.delete() }
        return true
    }

    private fun decode(text: String): LauncherConfig? =
        runCatching { ConfigCheck.sanitize(json.decodeFromString(LauncherConfig.serializer(), text)) }.getOrNull()

    private fun read(source: AtomicFile): LauncherConfig? =
        if (!source.baseFile.exists()) null else runCatching { String(source.readFully(), Charsets.UTF_8) }.getOrNull()?.let { decode(it) }

    private fun load(): LauncherConfig {
        read(file)?.let { return it }
        if (!file.baseFile.exists()) {
            loadedFrom = "nueva"
            return LauncherConfig()
        }
        // No se ha podido leer: se aparta el archivo (por si una versión arreglada sabe leerlo) y se usa la copia buena.
        runCatching { file.baseFile.copyTo(File(dir, "config.roto-${System.currentTimeMillis()}.json"), overwrite = true) }
        val recovered = read(lastGood)
        Log.w("MonsoConfig", if (recovered != null) "Configuración recuperada de la copia buena" else "Configuración ilegible: se empieza de serie")
        loadedFrom = if (recovered != null) "copia" else "serie"
        return recovered ?: LauncherConfig()
    }

    private fun write(target: AtomicFile, config: LauncherConfig) {
        var out: FileOutputStream? = null
        try {
            out = target.startWrite()
            out.write(json.encodeToString(LauncherConfig.serializer(), config).toByteArray(Charsets.UTF_8))
            target.finishWrite(out)
        } catch (e: Exception) {
            if (out != null) target.failWrite(out)
        }
    }
}
