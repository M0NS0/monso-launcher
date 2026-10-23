package com.monso.launcher

import android.app.Application
import com.monso.launcher.data.AppGraph

class MonsoApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}
