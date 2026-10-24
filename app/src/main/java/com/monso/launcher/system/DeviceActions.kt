package com.monso.launcher.system

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.SearchManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.util.TimeZone

/** Acciones que Monso hace por ti sin abrir pantallas, siempre que Android lo permita. */
object DeviceActions {

    fun has(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun isInstalled(context: Context, pkg: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    // ---------------------------------------------------------- reloj

    fun setAlarm(context: Context, hour: Int, minute: Int, label: String?): Boolean {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            .putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (!label.isNullOrBlank()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        return SystemActions.start(context, intent)
    }

    /**
     * Quita (apaga) la alarma de esa hora. Depende de la app de reloj: el Reloj de Google lo hace solo;
     * si no lo admite, devuelve false.
     */
    fun dismissAlarm(context: Context, hour: Int, minute: Int): Boolean {
        // Sin EXTRA_IS_PM: la hora va de 0 a 23 y, con «PM» y una hora de más de 12, el Reloj lo rechaza.
        val intent = Intent(AlarmClock.ACTION_DISMISS_ALARM)
            .putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_TIME)
            .putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            .putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return SystemActions.start(context, intent)
    }

    fun setTimer(context: Context, seconds: Int, label: String?): Boolean {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceIn(1, 86_399))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (!label.isNullOrBlank()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        return SystemActions.start(context, intent)
    }

    // ---------------------------------------------------------- teléfono y mensajes

    @SuppressLint("MissingPermission")
    fun call(context: Context, number: String): Boolean {
        val uri = Uri.parse("tel:" + Uri.encode(number))
        return if (has(context, Manifest.permission.CALL_PHONE)) {
            SystemActions.start(context, Intent(Intent.ACTION_CALL, uri))
        } else {
            SystemActions.start(context, Intent(Intent.ACTION_DIAL, uri))
        }
    }

    /** Envía un SMS directamente si hay permiso; si no, devuelve false. */
    fun sendSms(context: Context, number: String, text: String): Boolean {
        if (!has(context, Manifest.permission.SEND_SMS)) return false
        return try {
            val sms = context.getSystemService(SmsManager::class.java) ?: return false
            val parts = sms.divideMessage(text)
            if (parts.size > 1) sms.sendMultipartTextMessage(number, null, parts, null, null) else sms.sendTextMessage(number, null, text, null, null)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun openSmsComposer(context: Context, number: String, text: String): Boolean =
        SystemActions.start(context, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", text))

    /** Abre el chat de WhatsApp con el texto ya escrito. Devuelve false si no está instalado. */
    fun openWhatsAppChat(context: Context, number: String, text: String): Boolean {
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { isInstalled(context, it) } ?: return false
        val digits = internationalDigits(number)
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$digits&text=" + Uri.encode(text))
        return SystemActions.start(context, Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))
    }

    /** «612 34 56 78» → «34612345678»; supone España si el número no lleva prefijo. */
    fun internationalDigits(number: String): String {
        val plus = number.trim().startsWith("+")
        var digits = number.filter { it.isDigit() }
        if (!plus && digits.startsWith("00")) digits = digits.drop(2)
        else if (!plus && digits.length == 9 && digits.first() in "6789") digits = "34$digits"
        return digits
    }

    // ---------------------------------------------------------- agenda

    /** Crea un evento en el calendario principal. Devuelve el id o null. */
    fun insertEvent(context: Context, title: String, start: Long, end: Long, location: String?): Long? {
        if (!has(context, Manifest.permission.WRITE_CALENDAR)) return null
        val calendarId = primaryCalendar(context) ?: return null
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DTEND, end)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            if (!location.isNullOrBlank()) put(CalendarContract.Events.EVENT_LOCATION, location)
        }
        return runCatching {
            context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)?.lastPathSegment?.toLongOrNull()
        }.getOrNull()
    }

    fun openNewEvent(context: Context, title: String, start: Long, end: Long, location: String?): Boolean {
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        if (!location.isNullOrBlank()) intent.putExtra(CalendarContract.Events.EVENT_LOCATION, location)
        return SystemActions.start(context, intent)
    }

    private fun primaryCalendar(context: Context): Long? = runCatching {
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL),
            "${CalendarContract.Calendars.VISIBLE} = 1",
            null,
            null,
        )?.use { c ->
            var fallback: Long? = null
            while (c.moveToNext()) {
                val writable = c.getInt(2) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
                if (!writable) continue
                if (c.getInt(1) == 1) return@use c.getLong(0)
                if (fallback == null) fallback = c.getLong(0)
            }
            fallback
        }
    }.getOrNull()

    // ---------------------------------------------------------- sonido, luz y modos

    fun setTorch(context: Context, on: Boolean): Boolean = try {
        val manager = context.getSystemService(CameraManager::class.java)
        val id = manager.cameraIdList.firstOrNull {
            manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (id == null) false else {
            manager.setTorchMode(id, on)
            true
        }
    } catch (e: Exception) {
        false
    }

    /** accion: subir, bajar, silenciar, activar o nivel (0-100). */
    fun volume(context: Context, action: String, level: Int?): String {
        val audio = context.getSystemService(AudioManager::class.java) ?: return "No puedo cambiar el volumen."
        val stream = AudioManager.STREAM_MUSIC
        return try {
            when {
                level != null -> {
                    val max = audio.getStreamMaxVolume(stream)
                    audio.setStreamVolume(stream, (level.coerceIn(0, 100) * max / 100f).toInt(), AudioManager.FLAG_SHOW_UI)
                    "Volumen al ${level.coerceIn(0, 100)} %."
                }
                action == "subir" -> {
                    audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    "Volumen subido."
                }
                action == "bajar" -> {
                    audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    "Volumen bajado."
                }
                action == "silenciar" -> {
                    audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    "Sonido multimedia silenciado."
                }
                else -> {
                    audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                    "Sonido multimedia activado."
                }
            }
        } catch (e: Exception) {
            "Android no me deja cambiar ese volumen."
        }
    }

    fun dndAccess(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true

    fun openDndAccess(context: Context): Boolean =
        SystemActions.start(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

    /** Activa o quita No molestar (solo deja pasar lo prioritario). Devuelve el filtro anterior. */
    fun setDnd(context: Context, on: Boolean): Int? {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return null
        if (!nm.isNotificationPolicyAccessGranted) return null
        val previous = nm.currentInterruptionFilter
        return runCatching {
            nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
            previous
        }.getOrNull()
    }

    fun restoreDnd(context: Context, filter: Int) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        runCatching { nm.setInterruptionFilter(filter) }
    }

    fun headsetConnected(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        val types = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )
        return audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in types }
    }

    // ---------------------------------------------------------- música, mapas y ajustes

    /** Pide a la app de música que busque y reproduzca algo. */
    fun playFromSearch(context: Context, query: String, preferred: String?): Boolean {
        val candidates = listOfNotNull(preferred, "com.spotify.music", "com.google.android.apps.youtube.music", "com.amazon.mp3", "deezer.android.app")
            .distinct()
            .filter { isInstalled(context, it) }
        for (pkg in candidates) {
            val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .putExtra(SearchManager.QUERY, query)
                .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                .setPackage(pkg)
            if (SystemActions.start(context, intent)) return true
        }
        return SystemActions.start(context, Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, query))
    }

    /** modo: coche, andando, bici o transporte. */
    fun navigate(context: Context, destination: String, mode: String?): Boolean {
        val m = when (mode) {
            "andando" -> "w"
            "bici" -> "b"
            "transporte" -> "r"
            else -> "d"
        }
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(destination) + "&mode=" + m))
            .setPackage("com.google.android.apps.maps")
        return SystemActions.start(context, maps) ||
            SystemActions.start(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(destination))))
    }

    fun openSetting(context: Context, which: String): Boolean {
        val action = when (which) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "datos" -> Settings.ACTION_DATA_ROAMING_SETTINGS
            "internet" -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            "pantalla" -> Settings.ACTION_DISPLAY_SETTINGS
            "sonido" -> Settings.ACTION_SOUND_SETTINGS
            "bateria" -> Intent.ACTION_POWER_USAGE_SUMMARY
            "ubicacion" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "notificaciones" -> Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "modo_avion" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "no_molestar" -> "android.settings.ZEN_MODE_SETTINGS"
            else -> Settings.ACTION_SETTINGS
        }
        return SystemActions.start(context, Intent(action)) || SystemActions.start(context, Intent(Settings.ACTION_SETTINGS))
    }

    // ---------------------------------------------------------- permisos especiales de Xiaomi

    /** Pantalla de «Otros permisos» de HyperOS (ventanas emergentes en segundo plano, etc.). */
    fun openXiaomiPermissions(context: Context): Boolean {
        val editor = Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName)
        return SystemActions.start(context, editor) || SystemActions.openAppDetails(context)
    }

    fun openXiaomiAutostart(context: Context): Boolean {
        val autostart = Intent().setComponent(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        )
        return SystemActions.start(context, autostart) || SystemActions.openAppDetails(context)
    }

    /** El ahorro de batería no cierra Monso (necesario para «Oye Monso»). */
    fun batteryUnrestricted(context: Context): Boolean =
        context.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    @SuppressLint("BatteryLife")
    fun openBatterySettings(context: Context): Boolean {
        if (!batteryUnrestricted(context)) {
            val ask = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))
            if (SystemActions.start(context, ask)) return true
        }
        return SystemActions.start(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) ||
            SystemActions.openAppDetails(context)
    }

    fun isXiaomi(): Boolean = android.os.Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true) ||
        android.os.Build.BRAND.lowercase() in setOf("xiaomi", "redmi", "poco")

    // ---------------------------------------------------------- sonido, brillo y estado del móvil

    /** normal, vibracion o silencio. Devuelve el texto para el usuario (y si ha ido bien). */
    fun setRinger(context: Context, mode: String): Pair<Boolean, String> {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false to "No puedo cambiar el sonido."
        val target = when (mode) {
            "silencio" -> AudioManager.RINGER_MODE_SILENT
            "vibracion" -> AudioManager.RINGER_MODE_VIBRATE
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        return try {
            audio.ringerMode = target
            true to when (target) {
                AudioManager.RINGER_MODE_SILENT -> "Móvil en silencio."
                AudioManager.RINGER_MODE_VIBRATE -> "Móvil en vibración."
                else -> "Sonido normal."
            }
        } catch (e: SecurityException) {
            false to "Para silenciar el móvil necesito el permiso de No molestar: actívalo en Personalizar › Permisos."
        }
    }

    fun ringerLabel(context: Context): String = when (context.getSystemService(AudioManager::class.java)?.ringerMode) {
        AudioManager.RINGER_MODE_SILENT -> "silencio"
        AudioManager.RINGER_MODE_VIBRATE -> "vibración"
        else -> "sonido normal"
    }

    /** Cambiar el brillo o la rotación necesita el permiso «Modificar ajustes del sistema». */
    fun canWriteSettings(context: Context): Boolean = Settings.System.canWrite(context)

    fun openWriteSettings(context: Context): Boolean =
        SystemActions.start(context, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName)))

    /** Brillo máximo que acepta el ajuste (algunos Xiaomi usan más de 255 pasos). */
    private fun brightnessMax(): Int = runCatching {
        val res = android.content.res.Resources.getSystem()
        val id = res.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        if (id != 0) res.getInteger(id) else 255
    }.getOrDefault(255).coerceAtLeast(1)

    /** accion: subir, bajar, nivel (0-100, como el control de la pantalla) o automatico. */
    fun brightness(context: Context, action: String, level: Int?): Pair<Boolean, String> {
        if (!canWriteSettings(context)) {
            return false to "Para cambiar el brillo necesito el permiso «Modificar ajustes del sistema»: actívalo en Personalizar › Permisos."
        }
        val cr = context.contentResolver
        return try {
            if (action == "automatico") {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC)
                return true to "Brillo automático."
            }
            val max = brightnessMax()
            val current = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, max / 2).coerceIn(0, max)
            // El control de Android no es lineal: el porcentaje que ves es más o menos la raíz del valor real.
            val shown = (Math.sqrt(current.toDouble() / max) * 100).toInt()
            val target = when {
                level != null -> level.coerceIn(1, 100)
                action == "subir" -> (shown + 20).coerceAtMost(100)
                action == "bajar" -> (shown - 20).coerceAtLeast(3)
                else -> shown
            }
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, ((target / 100.0) * (target / 100.0) * max).toInt().coerceIn(1, max))
            true to "Brillo al $target %."
        } catch (e: Exception) {
            false to "Android no me deja cambiar el brillo."
        }
    }

    fun setAutoRotate(context: Context, on: Boolean): Pair<Boolean, String> {
        if (!canWriteSettings(context)) {
            return false to "Para cambiar la rotación necesito el permiso «Modificar ajustes del sistema»: actívalo en Personalizar › Permisos."
        }
        return try {
            Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0)
            true to if (on) "Rotación automática activada." else "Rotación automática desactivada."
        } catch (e: Exception) {
            false to "Android no me deja cambiar la rotación."
        }
    }

    /** Batería, carga, conexión, espacio libre y sonido, en una frase. */
    /** «Te queda un 85 % de batería y se está cargando.» */
    fun batteryLine(context: Context): String {
        val battery = context.getSystemService(android.os.BatteryManager::class.java)
        val level = battery?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
            ?: return "No consigo leer la batería."
        return "Te queda un $level % de batería" + if (battery.isCharging) " y se está cargando." else "."
    }

    fun phoneStatus(context: Context): String {
        val parts = ArrayList<String>()
        val battery = context.getSystemService(android.os.BatteryManager::class.java)
        val level = battery?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
        if (level != null) parts += "Batería al $level %" + if (battery.isCharging) ", cargando" else ", sin cargar"
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = runCatching { cm?.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
        parts += when {
            caps == null -> "sin conexión a internet"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "conectado por wifi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "conectado con datos móviles"
            else -> "conectado a internet"
        }
        runCatching {
            val stat = android.os.StatFs(android.os.Environment.getDataDirectory().path)
            parts += "%.0f GB libres".format(stat.availableBytes / 1e9)
        }
        parts += ringerLabel(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm != null && nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) parts += "No molestar activado"
        return parts.joinToString(", ").replaceFirstChar { it.uppercaseChar() } + "."
    }

    /** Pantalla de ajustes (o panel rápido) para lo que Android no deja cambiar a las apps. */
    fun openToggleSettings(context: Context, function: String): Boolean {
        val action = when (function) {
            "wifi" -> Settings.Panel.ACTION_WIFI
            "datos" -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "modo_avion" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "ubicacion" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "ahorro_bateria" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "punto_acceso" -> Settings.ACTION_WIRELESS_SETTINGS
            "modo_oscuro" -> Settings.ACTION_DISPLAY_SETTINGS
            "rotacion" -> Settings.ACTION_DISPLAY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return SystemActions.start(context, Intent(action)) || SystemActions.start(context, Intent(Settings.ACTION_SETTINGS))
    }
}
