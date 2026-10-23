package com.monso.launcher.data.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat

data class CalEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val location: String?,
)

/** Próximos eventos de la agenda (necesita permiso de calendario). */
class CalendarRepository(private val context: Context) {

    fun granted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun upcoming(limit: Int = 4): List<CalEvent> {
        if (!granted()) return emptyList()
        val now = System.currentTimeMillis()
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, now - 6 * HOUR)
        ContentUris.appendId(builder, now + 36 * HOUR)
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
        )
        val out = ArrayList<CalEvent>()
        runCatching {
            context.contentResolver.query(builder.build(), projection, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val allDay = c.getInt(4) == 1
                    val end = c.getLong(3)
                    if (allDay || end <= now) continue
                    out += CalEvent(
                        id = c.getLong(0),
                        title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "Evento",
                        begin = c.getLong(2),
                        end = end,
                        location = c.getString(5),
                    )
                }
            }
        }
        return out
    }

    /** Eventos entre dos instantes, incluidos los de todo el día (para el asistente). */
    fun between(from: Long, to: Long, limit: Int = 20): List<Pair<CalEvent, Boolean>> {
        if (!granted()) return emptyList()
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, from)
        ContentUris.appendId(builder, to)
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
        )
        val out = ArrayList<Pair<CalEvent, Boolean>>()
        runCatching {
            context.contentResolver.query(builder.build(), projection, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val event = CalEvent(
                        id = c.getLong(0),
                        title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "Evento",
                        begin = c.getLong(2),
                        end = c.getLong(3),
                        location = c.getString(5),
                    )
                    out += event to (c.getInt(4) == 1)
                }
            }
        }
        return out
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
