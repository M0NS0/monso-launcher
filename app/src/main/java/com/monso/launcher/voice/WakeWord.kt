package com.monso.launcher.voice

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.monso.launcher.data.AppGraph
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface WakeStatus {
    data object Off : WakeStatus
    /** Activado, pero Android solo deja empezar a escuchar con Monso a la vista. */
    data object Waiting : WakeStatus
    data object Loading : WakeStatus
    data object Listening : WakeStatus
    data class Paused(val reason: String) : WakeStatus
    data class Failed(val message: String) : WakeStatus
}

/**
 * «Oye Monso»: decide cuándo debe estar escuchando el servicio de voz y guarda su estado.
 * El servicio solo puede arrancar con Monso en pantalla (lo exige Android para el micrófono),
 * así que se sincroniza cada vez que vuelves al inicio o abres el asistente.
 */
class WakeWord(private val app: Application, private val graph: AppGraph) {
    val model = VoiceModel(app, graph.scope)
    internal val statusState = MutableStateFlow<WakeStatus>(WakeStatus.Off)
    val status: StateFlow<WakeStatus> = statusState

    fun micGranted(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun wanted(): Boolean = graph.config.current.ai.wakeWord && model.isReady() && micGranted()

    /**
     * Llamar con una pantalla de Monso visible: arranca o para el servicio según los ajustes.
     * Tras un error no se reintenta solo (para no gastar); [force] lo intenta igualmente.
     */
    fun sync(context: Context = app, force: Boolean = false) {
        if (wanted()) {
            if (!force && !WakeWordService.running && statusState.value is WakeStatus.Failed) return
            val started = runCatching { context.startService(Intent(context, WakeWordService::class.java)) }.isSuccess
            if (!started && !WakeWordService.running) statusState.value = WakeStatus.Waiting
        } else {
            if (WakeWordService.running) runCatching { context.stopService(Intent(context, WakeWordService::class.java)) }
            statusState.value = WakeStatus.Off
        }
    }

    /** Lo usa el servicio para saber si debe dejar de escuchar un rato. */
    internal fun assistantVisible(): Boolean = graph.assistant.visibleUis > 0

    @Volatile private var pending: Pair<String, Long>? = null

    /** La orden que venía detrás de «Oye Monso» (o null si solo se dijo la frase). */
    internal fun offerCommand(command: String?) {
        pending = command?.let { it to android.os.SystemClock.elapsedRealtime() }
    }

    /** La recoge el asistente al abrirse; caduca a los 15 segundos. */
    fun takeCommand(): String? {
        val (text, at) = pending ?: return null
        pending = null
        return text.takeIf { android.os.SystemClock.elapsedRealtime() - at < 15_000L }
    }
}
