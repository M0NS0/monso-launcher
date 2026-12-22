package com.monso.launcher

import android.app.Application
import com.monso.launcher.bridge.BridgeControl
import com.monso.launcher.data.AppGraph
import com.monso.launcher.system.CrashLog
import com.monso.launcher.wellbeing.Notifier
import com.monso.launcher.wellbeing.Scheduler

class MonsoApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        // Lo primero: si algo hace cerrarse a Monso, queda apuntado para el diagnóstico.
        CrashLog.install(this)
        graph = AppGraph(this)
        Notifier.ensureChannels(this)
        runCatching { Scheduler.rearmAll(this, graph.config.current) }
        graph.brain.model.refresh()
        // El puente de Muse, si está encendido (si Android no deja ahora, al volver al inicio).
        runCatching { BridgeControl.ensure(this) }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // El cerebro del móvil ocupa mucho: si Android pide memoria y no se está usando, se suelta.
        @Suppress("DEPRECATION")
        if (level >= TRIM_MEMORY_BACKGROUND && ::graph.isInitialized) graph.brain.releaseIfIdle()
    }
}
