package com.monso.launcher.ui

import androidx.compose.runtime.staticCompositionLocalOf

/** Lo que la interfaz necesita pedirle a la actividad: roles y permisos del sistema. */
interface LauncherHost {
    fun requestHomeRole()
    fun askPermissions(permissions: Array<String>)
}

val LocalHost = staticCompositionLocalOf<LauncherHost?> { null }
