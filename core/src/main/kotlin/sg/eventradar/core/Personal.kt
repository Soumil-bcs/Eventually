package sg.eventradar.core

import java.time.DayOfWeek
import java.time.Instant

/**
 * The match shown to the user: the general career score, adjusted for what they said they want
 * and when they are free. Alerts use this, so only good matches notify.
 */
object Personal {
    fun slotOf(e: Event): TimeSlot? {
        val s = e.startMs ?: return null
        if (e.allDay) {
            val d = Instant.ofEpochMilli(s).atZone(SGT).dayOfWeek
            return if (d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY) TimeSlot.WEEKEND else null
        }
        val t = Instant.ofEpochMilli(s).atZone(SGT)
        return when {
            t.dayOfWeek == DayOfWeek.SATURDAY || t.dayOfWeek == DayOfWeek.SUNDAY -> TimeSlot.WEEKEND
            t.hour >= 17 -> TimeSlot.WEEKDAY_EVENING
            else -> TimeSlot.WEEKDAY_DAY
        }
    }

    data class Match(val score: Int, val reasons: List<String>)

    fun match(e: Event, p: Profile): Match {
        var s = e.score
        val why = mutableListOf<String>()
        if (p.interests.isNotEmpty() && e.gains.isNotEmpty()) {
            val hit = e.gains.map { it.type }.filter { it in p.interests }
            if (hit.isNotEmpty()) { s += 12; why += "You want ${hit.first().label.lowercase()}" } else { s -= 20; why += "Not a kind of event you picked" }
        }
        if (p.topics.isNotEmpty() && e.topics.isNotEmpty()) {
            val hit = e.topics.filter { it in p.topics }
            if (hit.isNotEmpty()) { s += 8; why += "Topic: ${hit.first()}" } else s -= 8
        }
        if (p.freeTimes.isNotEmpty()) {
            val slot = slotOf(e)
            if (slot != null && slot !in p.freeTimes) {
                val multiDay = e.endMs != null && e.startMs != null && e.endMs - e.startMs > 20 * 3600_000L
                if (!multiDay) { s -= 25; why += "${slot.label}: you said you're usually busy" }
            } else if (slot != null) why += "${slot.label}: you're free"
        }
        e.startMs?.let { start ->
            val day = Instant.ofEpochMilli(start).atZone(SGT).toLocalDate().toEpochDay()
            p.busyPeriods.firstOrNull { day in it.startDay..it.endDay }?.let { s -= 30; why += "During ${it.label}" }
        }
        return Match(s.coerceIn(0, 100), why)
    }
}
