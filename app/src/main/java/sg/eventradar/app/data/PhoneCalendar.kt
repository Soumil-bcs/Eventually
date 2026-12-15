package sg.eventradar.app.data

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import sg.eventradar.core.Event

/** Writes events straight into the phone's own calendar app (Samsung Calendar or Google Calendar). */
object PhoneCalendar {
    fun allowed(context: Context) = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        .all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** The main calendar the user can write to: the primary one if marked, else the first visible writable one. */
    private fun calendarId(context: Context): Long? {
        val cols = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
        val sel = "${CalendarContract.Calendars.VISIBLE} = 1 AND ${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}"
        context.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, cols, sel, null, null)?.use { c ->
            var first: Long? = null
            while (c.moveToNext()) {
                val id = c.getLong(0)
                if (first == null) first = id
                if (c.getInt(1) == 1) return id
            }
            return first
        }
        return null
    }

    /** Adds the event with a reminder an hour before. Returns the calendar entry's id, or null if it couldn't. */
    fun add(context: Context, e: Event): Long? = runCatching {
        if (!allowed(context)) return null
        val start = e.startMs ?: return null
        val cal = calendarId(context) ?: return null
        val end = e.endMs ?: (start + if (e.allDay) 86_400_000L else 2 * 3_600_000L)
        val v = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, cal)
            put(CalendarContract.Events.TITLE, e.title)
            put(CalendarContract.Events.DESCRIPTION, (e.registerUrl ?: e.url) + "\n\nAdded by Eventually")
            put(CalendarContract.Events.EVENT_LOCATION, listOfNotNull(e.venueName, e.address).distinct().joinToString(", "))
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DTEND, end)
            put(CalendarContract.Events.ALL_DAY, if (e.allDay) 1 else 0)
            put(CalendarContract.Events.EVENT_TIMEZONE, if (e.allDay) "UTC" else "Asia/Singapore")
        }
        val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) ?: return null
        val id = uri.lastPathSegment?.toLongOrNull() ?: return null
        context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
            put(CalendarContract.Reminders.EVENT_ID, id)
            put(CalendarContract.Reminders.MINUTES, 60)
            put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
        })
        id
    }.getOrNull()

    fun remove(context: Context, id: Long) {
        runCatching {
            if (allowed(context)) context.contentResolver.delete(android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null)
        }
    }

    /** Adds or removes, and remembers the entry so it is never added twice. Returns true if it's now in the calendar. */
    fun toggle(context: Context, e: Event): Boolean {
        val existing = Repo.user.value.calendarIds[e.id]
        return if (existing != null) {
            remove(context, existing)
            Repo.updateUser { it.copy(calendarIds = it.calendarIds - e.id) }
            false
        } else {
            val id = add(context, e) ?: return false
            Repo.updateUser { it.copy(calendarIds = it.calendarIds + (e.id to id)) }
            true
        }
    }
}
