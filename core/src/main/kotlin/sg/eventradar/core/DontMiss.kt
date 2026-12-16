package sg.eventradar.core

/**
 * Events worth acting on the moment they appear: hackathons, limited places, applications with a
 * deadline, hosts who pick guests, or registration that hasn't opened yet. They only count while you
 * can still get in and the event is at least a few days away (so there's time to apply).
 */
object DontMiss {
    const val MIN_DAYS_AHEAD = 4
    private const val DAY = 86_400_000L

    private val limitedText = Regex(
        "\\blimited (seats|slots|spots|places|capacity|tickets|spaces)\\b|\\bfirst[- ]come,? first[- ]served\\b|" +
            "\\bonly \\d+ (seats|slots|spots|places|teams|participants)\\b|\\b(capped|limited) (at|to) \\d+\\b|" +
            "\\bapply (by|before)\\b|\\bapplications? (close|closes|closing|deadline)\\b|\\bregistration (closes|deadline)\\b|" +
            "\\bshortlist\\w*\\b|\\bselection process\\b|\\bselected (participants|applicants)\\b|\\bsubject to approval\\b",
        RegexOption.IGNORE_CASE,
    )

    /** Why to act early, or null when the event isn't one to rush for. */
    fun reason(e: Event, now: Long = System.currentTimeMillis()): String? {
        if (!Availability.canBook(e, now)) return null
        val start = e.startMs
        if (start != null && start - now < MIN_DAYS_AHEAD * DAY) return null
        if (e.score < CareerScorer.GOOD) return null
        val text = e.title + "\n" + e.description.take(4000)
        return when {
            e.registration == RegStatus.NOT_YET_OPEN -> "Registration hasn't opened yet: be ready the day it does"
            e.registration == RegStatus.NEAR_CAPACITY -> "Almost full" + (e.spotsRemaining?.let { ": only $it ${if (it == 1) "place" else "places"} left" } ?: "")
            e.spotsRemaining != null && e.spotsRemaining <= 30 -> "Only ${e.spotsRemaining} places left"
            e.regDeadlineMs != null && e.regDeadlineMs > now -> "Applications close ${Dates.format(e.regDeadlineMs, "EEEE d MMMM")}"
            e.gains.any { it.type == GainType.COMPETITION } -> "Competition: teams and places fill up early"
            e.registration == RegStatus.APPROVAL_REQUIRED -> "The host chooses who attends: apply early"
            limitedText.containsMatchIn(text) -> "Limited places"
            else -> null
        }
    }

    fun matches(e: Event, now: Long = System.currentTimeMillis()) = reason(e, now) != null
}
