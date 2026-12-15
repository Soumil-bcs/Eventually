package sg.eventradar.core

/**
 * Can the user still get a place at an event? Uses the source's own booking status, the
 * registration deadline, and the event's own wording ("fully booked", "registration has closed").
 */
object Availability {
    enum class Seats { OPEN, LIMITED, WAITLIST, FULL }

    private val fullText = Regex(
        "\\b(this event is|the event is|event is|we are|we're|we’re|tickets are|seats are|slots are|places are|spots are|registration is|registrations are|sign-?ups are)\\s+(now\\s+)?(fully booked|sold out|full|closed)\\b" +
            "|\\b(registration|registrations|applications|sign-?ups)\\s+(has|have)\\s+(now\\s+)?closed\\b" +
            "|\\bno (more )?(seats|slots|spots|places|tickets) (left|available|remaining)\\b" +
            "|\\bat full capacity\\b|\\bfully booked\\b",
        RegexOption.IGNORE_CASE,
    )
    private val waitlistText = Regex("\\b(waitlist|waiting list) only\\b|\\bonly (a )?(waitlist|waiting list)\\b|\\bjoin the (waitlist|waiting list)\\b", RegexOption.IGNORE_CASE)

    /** Uses the event's own wording when the source gives no booking status. */
    fun refine(e: Event): Event {
        if (e.registration != RegStatus.UNKNOWN && e.registration != RegStatus.OPEN) return e
        val text = e.title + "\n" + e.description.take(4000)
        return when {
            fullText.containsMatchIn(text) -> e.copy(registration = RegStatus.CLOSED)
            waitlistText.containsMatchIn(text) -> e.copy(registration = RegStatus.WAITLIST)
            else -> e
        }
    }

    fun seats(e: Event, now: Long = System.currentTimeMillis()): Seats = when {
        e.registration == RegStatus.SOLD_OUT || e.registration == RegStatus.CLOSED || e.registration == RegStatus.CANCELLED -> Seats.FULL
        e.regDeadlineMs != null && e.regDeadlineMs < now -> Seats.FULL
        e.registration == RegStatus.WAITLIST -> Seats.WAITLIST
        e.registration == RegStatus.NEAR_CAPACITY || (e.spotsRemaining != null && e.spotsRemaining in 1..10) -> Seats.LIMITED
        e.spotsRemaining == 0 -> Seats.FULL
        else -> Seats.OPEN
    }

    /** True when the user can still sign up (open, almost full, or not open yet). Waitlist-only and full events are not. */
    fun canBook(e: Event, now: Long = System.currentTimeMillis()): Boolean = seats(e, now).let { it == Seats.OPEN || it == Seats.LIMITED }
}

/** Which new events the user wants to be told about. Stored on the phone. */
@kotlinx.serialization.Serializable
data class AlertRules(
    /** Empty means every kind. */
    val gains: Set<GainType> = emptySet(),
    /** Empty means every topic. */
    val topics: Set<String> = emptySet(),
    val onlyCertainlyEligible: Boolean = false,
    val onlyFree: Boolean = false,
    val maxTravelMinutes: Int? = null,
    val onlyWithSeats: Boolean = true,
) {
    fun accepts(e: Event, eligibility: EligibilityStatus?, travelMinutes: Int?, now: Long = System.currentTimeMillis()): Boolean {
        if (gains.isNotEmpty() && e.gains.none { it.type in gains }) return false
        if (topics.isNotEmpty() && e.topics.none { it in topics }) return false
        if (onlyCertainlyEligible && eligibility != EligibilityStatus.ELIGIBLE) return false
        if (onlyFree && e.isFree != true) return false
        if (maxTravelMinutes != null && !e.isOnline && (travelMinutes ?: Int.MAX_VALUE) > maxTravelMinutes) return false
        if (onlyWithSeats && !Availability.canBook(e, now)) return false
        return true
    }

    val activeCount: Int get() = listOf(gains.isNotEmpty(), topics.isNotEmpty(), onlyCertainlyEligible, onlyFree, maxTravelMinutes != null).count { it }
}
