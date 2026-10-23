package com.monso.launcher

import android.app.Application
import com.monso.launcher.data.AppGraph
import com.monso.launcher.wellbeing.Notifier
import com.monso.launcher.wellbeing.Scheduler

class MonsoApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        Notifier.ensureChannels(this)
        runCatching { Scheduler.rearmAll(this, graph.config.current) }
    }
}
