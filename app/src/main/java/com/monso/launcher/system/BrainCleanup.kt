package com.monso.launcher.system

import android.app.DownloadManager
import android.content.Context
import java.io.File

/**
 * El cerebro del móvil (Gemma, 2,6 GB) se quitó para que el móvil vaya fluido: Monso usa Claude o Gemini con conexión
 * y, sin ella, las órdenes al momento. Al arrancar, se borra lo que hubiera descargado (y se cancela una descarga a
 * medias), para devolver ese espacio. Si no hay nada, no hace nada.
 */
object BrainCleanup {
    private const val PREFS = "cerebro"
    private const val KEY_DOWNLOAD = "download_id"

    fun run(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val id = prefs.getLong(KEY_DOWNLOAD, -1L)
            if (id >= 0) runCatching { context.getSystemService(DownloadManager::class.java)?.remove(id) }
            if (prefs.all.isNotEmpty()) prefs.edit().clear().apply()
        }
        listOfNotNull(context.getExternalFilesDir(null), context.filesDir)
            .map { File(it, "cerebro") }
            .filter { it.exists() }
            .forEach { dir ->
                val freed = dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
                if (dir.deleteRecursively()) android.util.Log.i("MonsoLimpieza", "Borrado el cerebro del móvil: ${freed / 1_000_000} MB")
            }
    }
}
