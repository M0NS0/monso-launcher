package com.monso.launcher.ui

import android.appwidget.AppWidgetProviderInfo
import androidx.compose.runtime.staticCompositionLocalOf

/** Lo que la interfaz necesita pedirle a la actividad: roles, permisos y widgets. */
interface LauncherHost {
    fun requestHomeRole()
    fun askPermissions(permissions: Array<String>)
    fun addWidget(provider: AppWidgetProviderInfo) = Unit
    fun exportConfig() = Unit
    fun importConfig() = Unit
}

val LocalHost = staticCompositionLocalOf<LauncherHost?> { null }
