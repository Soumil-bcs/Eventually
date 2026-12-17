package sg.eventradar.core

import java.time.Instant

/**
 * When background checks should run, to save battery.
 *
 * - Night pause: no checks between [quietStart] and [quietEnd] o'clock, Singapore time. Organisers
 *   rarely publish then, and an alert at 3 AM would wait until morning anyway, so the first check after
 *   the pause catches everything posted overnight.
 * - Battery saver: at most one check every [BATTERY_SAVER_MINUTES].
 */
object Pacing {
    const val BATTERY_SAVER_MINUTES = 5 * 60L

    /** True when [now] falls in the night pause. Works across midnight (for example 23 to 7). */
    fun inQuietHours(now: Long, quietStart: Int, quietEnd: Int): Boolean {
        if (quietStart == quietEnd) return false
        val h = Instant.ofEpochMilli(now).atZone(SGT).hour
        return if (quietStart < quietEnd) h in quietStart until quietEnd else h >= quietStart || h < quietEnd
    }

    /**
     * Why a background check should be skipped right now, or null to go ahead.
     * Checks the user starts themselves (opening the app, pulling to refresh) never go through this.
     */
    fun skipReason(now: Long, lastRunMs: Long, batterySaver: Boolean, nightPause: Boolean, quietStart: Int, quietEnd: Int): String? = when {
        nightPause && inQuietHours(now, quietStart, quietEnd) -> "night pause"
        batterySaver && now - lastRunMs < BATTERY_SAVER_MINUTES * 60_000L -> "battery saver"
        else -> null
    }

    /** "1 AM", "7 AM", "12 PM" */
    fun hourText(h: Int): String = when (val x = ((h % 24) + 24) % 24) {
        0 -> "12 AM"; 12 -> "12 PM"; in 1..11 -> "$x AM"; else -> "${x - 12} PM"
    }
}
