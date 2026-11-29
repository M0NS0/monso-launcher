package com.monso.launcher

import android.app.Application
import com.monso.launcher.data.AppGraph
import com.monso.launcher.system.BrainCleanup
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
        // Lo que descargó el cerebro del móvil (ya quitado), fuera: sin esperar, para no retrasar el inicio.
        Thread({ BrainCleanup.run(this) }, "monso-limpieza").apply { priority = Thread.MIN_PRIORITY }.start()
    }
}
