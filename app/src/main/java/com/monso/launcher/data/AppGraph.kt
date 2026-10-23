package com.monso.launcher.data

import android.app.Application
import com.monso.launcher.data.apps.AppsRepository
import com.monso.launcher.data.apps.IconCache
import com.monso.launcher.data.calendar.CalendarRepository
import com.monso.launcher.data.config.ConfigStore
import com.monso.launcher.data.contacts.ContactsRepository
import com.monso.launcher.data.weather.WeatherRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Dependencias de la app, creadas una sola vez al arrancar. */
class AppGraph(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val config = ConfigStore(app, scope)
    val apps = AppsRepository(app, scope)
    val icons = IconCache(app)
    val calendar = CalendarRepository(app)
    val weather = WeatherRepository(app)
    val contacts = ContactsRepository(app)
}
