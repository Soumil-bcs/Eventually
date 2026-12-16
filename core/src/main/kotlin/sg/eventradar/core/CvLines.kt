package sg.eventradar.core

import java.time.Instant
import java.time.LocalDate
import java.time.temporal.IsoFields

/** Résumé lines and streaks from events the user went to. Plain templates, worked out on the phone. */
object CvLines {
    fun line(e: Event): String {
        val title = e.title.trim().trimEnd('.')
        val org = e.organiser?.takeIf { it.isNotBlank() && !title.contains(it, true) }?.let { " ($it)" } ?: ""
        val month = e.startMs?.let { " — " + Dates.format(it, "MMMM yyyy") } ?: ""
        val main = e.gains.minByOrNull { it.type.ordinal }?.type
        val topic = e.topics.firstOrNull()?.lowercase()
        return when (main) {
            GainType.COMPETITION -> "Competed in $title$org$month"
            GainType.HIRING -> "Met recruiters and explored roles at $title$org$month"
            GainType.MENTORSHIP -> "Received industry mentoring at $title$org$month"
            GainType.SKILLS -> "Completed hands-on workshop: $title$org" + (topic?.let { ", $it" } ?: "") + month
            GainType.INDUSTRY -> "Attended industry talk: $title$org$month"
            GainType.NETWORKING -> "Networked with professionals at $title$org$month"
            else -> "Attended $title$org$month"
        }
    }

    private fun week(ms: Long): Pair<Int, Int> {
        val d = Instant.ofEpochMilli(ms).atZone(SGT).toLocalDate()
        return d.get(IsoFields.WEEK_BASED_YEAR) to d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    }

    /** Weeks in a row, up to this week (or last week), with at least one event attended. */
    fun streak(attendedStarts: List<Long>, now: Long = System.currentTimeMillis()): Int {
        val weeks = attendedStarts.filter { it <= now }.map(::week).toSet()
        var d = Instant.ofEpochMilli(now).atZone(SGT).toLocalDate()
        if (week(d.atStartOfDay(SGT).toInstant().toEpochMilli()) !in weeks) d = d.minusWeeks(1)
        var n = 0
        while (week(d.atStartOfDay(SGT).toInstant().toEpochMilli()) in weeks) { n++; d = d.minusWeeks(1) }
        return n
    }

    @Suppress("unused") private fun today(): LocalDate = LocalDate.now(SGT)
}
