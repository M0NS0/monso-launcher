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

/** Enseñarle a Monso cómo dices la frase: tres veces seguidas. */
data class Training(val heard: List<String>, val done: Boolean = false) {
    companion object {
        const val SAMPLES = 3
    }
}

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

    private val lastHeardState = MutableStateFlow<String?>(null)
    /** Lo último que ha entendido (solo en memoria, para el entrenamiento). */
    val lastHeard: StateFlow<String?> = lastHeardState

    private val trainingState = MutableStateFlow<Training?>(null)
    val training: StateFlow<Training?> = trainingState

    fun startTraining() {
        lastHeardState.value = null
        trainingState.value = Training(emptyList())
    }

    fun stopTraining() {
        trainingState.value = null
        lastHeardState.value = null
    }

    fun forgetVoice() {
        graph.config.update { it.copy(ai = it.ai.copy(wakeLearned = emptyList())) }
        stopTraining()
    }

    /**
     * El servicio pasa aquí cada frase que entiende. Durante el entrenamiento se guarda como
     * muestra (y no abre Monso): devuelve true en ese caso.
     */
    internal fun onUtterance(text: String): Boolean {
        val training = trainingState.value
        if (training == null || training.done) return false
        lastHeardState.value = text
        if (WakePhrase.template(text) == null) return true
        val heard = training.heard + text
        if (heard.size >= Training.SAMPLES) {
            val templates = heard.mapNotNull { WakePhrase.template(it) }.distinct()
            graph.config.update { it.copy(ai = it.ai.copy(wakeLearned = templates)) }
            trainingState.value = Training(heard, done = true)
        } else {
            trainingState.value = Training(heard)
        }
        return true
    }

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
