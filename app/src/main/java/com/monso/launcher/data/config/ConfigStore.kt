package com.monso.launcher.data.config

import android.content.Context
import android.util.AtomicFile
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

/** Guarda la configuración en un archivo JSON con escritura atómica. */
class ConfigStore(context: Context, scope: CoroutineScope) {
    private val file = AtomicFile(File(context.filesDir, "config.json"))
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }
    private val state = MutableStateFlow(load())
    val config: StateFlow<LauncherConfig> = state.asStateFlow()
    private val pending = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val current: LauncherConfig get() = state.value

    init {
        scope.launch(Dispatchers.IO) {
            pending.collect {
                delay(300)
                persist(state.value)
            }
        }
    }

    fun update(transform: (LauncherConfig) -> LauncherConfig) {
        state.update(transform)
        pending.tryEmit(Unit)
    }

    /** Copia de la configuración para guardarla fuera (sin las claves de la IA, que van aparte). */
    fun exportJson(): String = json.encodeToString(LauncherConfig.serializer(), state.value)

    /** Restaura una copia. Devuelve false si el archivo no es una configuración de Monso. */
    fun importJson(text: String): Boolean = try {
        val restored = json.decodeFromString(LauncherConfig.serializer(), text)
        state.value = restored
        pending.tryEmit(Unit)
        true
    } catch (e: Exception) {
        false
    }

    private fun load(): LauncherConfig = try {
        if (file.baseFile.exists()) {
            json.decodeFromString(LauncherConfig.serializer(), String(file.readFully(), Charsets.UTF_8))
        } else {
            LauncherConfig()
        }
    } catch (e: Exception) {
        LauncherConfig()
    }

    private fun persist(config: LauncherConfig) {
        var out: FileOutputStream? = null
        try {
            out = file.startWrite()
            out.write(json.encodeToString(LauncherConfig.serializer(), config).toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            if (out != null) file.failWrite(out)
        }
    }
}
