package sg.eventradar.core

import sg.eventradar.core.parse.LumaParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AvailabilityTest {
    private fun ev(reg: RegStatus = RegStatus.OPEN, desc: String = "", spots: Int? = null, deadline: Long? = null) =
        Event(id = "x", title = "AI careers talk", description = desc, url = "https://x", registration = reg, spotsRemaining = spots, regDeadlineMs = deadline)

    @Test fun fullWordingClosesEvent() {
        assertEquals(RegStatus.CLOSED, Availability.refine(ev(desc = "Update: this event is now fully booked. Thank you!")).registration)
        assertEquals(RegStatus.CLOSED, Availability.refine(ev(desc = "Registration has closed.")).registration)
        assertEquals(RegStatus.OPEN, Availability.refine(ev(desc = "Seats are limited, so register early before it's full.")).registration)
    }

    @Test fun canBook() {
        assertTrue(Availability.canBook(ev()))
        assertTrue(Availability.canBook(ev(RegStatus.NEAR_CAPACITY)))
        assertFalse(Availability.canBook(ev(RegStatus.SOLD_OUT)))
        assertFalse(Availability.canBook(ev(RegStatus.WAITLIST)))
        assertFalse(Availability.canBook(ev(spots = 0)))
        assertFalse(Availability.canBook(ev(deadline = 1000L), now = 2000L))
    }

    @Test fun lumaAvailability() {
        val body = """{"event":{"api_id":"evt-1","waitlist_status":"enabled"},"ticket_info":{"is_sold_out":true,"spots_remaining":0}}"""
        assertEquals(RegStatus.WAITLIST to 0, LumaParser.parseAvailability(body))
        assertEquals(null, LumaParser.parseAvailability("""{"event":{"api_id":"evt-1"}}"""))
    }

    @Test fun alertRules() {
        val e = ev().copy(gains = listOf(Gain(GainType.HIRING, "")), topics = listOf("Software engineering"), isFree = true)
        assertTrue(AlertRules().accepts(e, null, null))
        assertTrue(AlertRules(gains = setOf(GainType.HIRING)).accepts(e, null, null))
        assertFalse(AlertRules(gains = setOf(GainType.COMPETITION)).accepts(e, null, null))
        assertFalse(AlertRules(topics = setOf("Cybersecurity")).accepts(e, null, null))
        assertFalse(AlertRules(onlyCertainlyEligible = true).accepts(e, EligibilityStatus.CHECK, null))
        assertFalse(AlertRules(maxTravelMinutes = 30).accepts(e, null, 50))
        assertFalse(AlertRules().accepts(e.copy(registration = RegStatus.SOLD_OUT), null, null))
    }
}
