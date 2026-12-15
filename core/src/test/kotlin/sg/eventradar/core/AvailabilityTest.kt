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

class DontMissTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private fun ev(title: String, desc: String = "", inDays: Int = 30, reg: RegStatus = RegStatus.OPEN) =
        CareerScorer.score(Event(id = title, title = title, description = desc, url = "https://x/$title", startMs = now + inDays * day, registration = reg))

    @Test fun hackathonFarAwayCounts() {
        assertTrue(DontMiss.matches(ev("Hack&Roll 2027 hackathon", "24-hour hackathon for university students, prizes"), now))
    }

    @Test fun limitedSeatsTalkCounts() {
        assertTrue(DontMiss.matches(ev("Careers in AI: talk by Google engineers", "Limited seats, first come first served. Hiring interns."), now))
    }

    @Test fun soonOrFullOrPlainDoNotCount() {
        assertFalse(DontMiss.matches(ev("Hack&Roll 2027 hackathon", "hackathon prizes", inDays = 2), now))
        assertFalse(DontMiss.matches(ev("Hack&Roll 2027 hackathon", "hackathon prizes", reg = RegStatus.SOLD_OUT), now))
        assertFalse(DontMiss.matches(ev("Careers in AI: talk by Google engineers", "Hiring interns."), now))
    }
}

class PersonalScoringTest {
    private val now = 1_800_000_000_000L
    private val cs = Profile(university = "Nanyang Technological University (NTU)", yearOfStudy = 1, course = "Computer Science",
        interests = setOf(GainType.COMPETITION, GainType.HIRING, GainType.SKILLS), freeTimes = setOf(TimeSlot.WEEKDAY_EVENING))

    private fun ev(title: String, desc: String, src: String = "meetup", startMs: Long = 1_800_400_000_000L, end: Long? = null) =
        CareerScorer.score(Event(id = title, title = title, description = desc, url = "https://x/$title", startMs = startMs, endMs = end,
            sources = listOf(SourceHit(src, src, "https://x", 0))))

    @Test fun hikeIsNotACareerEvent() {
        val e = ev("Forest & Mud: Dover -> Clementi", "Join us for a muddy trek through Dover Forest to Clementi Forest. Challenge yourself and meet our community of nature lovers! Prizes for the muddiest shoes.")
        assertTrue(e.score < CareerScorer.MIN_SHOWN, "base ${e.score}")
        assertTrue(Personal.match(e, cs).score < CareerScorer.MIN_SHOWN, "match ${Personal.match(e, cs)}")
    }

    @Test fun gardeningIsNotACareerEvent() {
        val e = ev("Community gardening morning", "Green thumbs welcome! Learn to grow herbs with our friendly community. Workshop materials provided.")
        assertTrue(Personal.match(e, cs).score < CareerScorer.MIN_SHOWN, "match ${Personal.match(e, cs)}")
    }

    @Test fun hackAndRollIsTopForCsStudent() {
        // Saturday start, no end time, no description: as found on the watchlist page.
        val e = ev("Hack&Roll 2027", "", src = "watchlist", startMs = 1_800_403_200_000L)
        val m = Personal.match(e, cs)
        assertTrue(m.score >= CareerScorer.TOP, "match $m")
        val fromTelegram = ev("Hack&Roll 2027 registration open", "NUS Hackers' 24-hour hackathon for university students. Prizes and swag!", src = "tg-nushackers", startMs = 1_800_403_200_000L)
        assertTrue(Personal.match(fromTelegram, cs).score >= CareerScorer.GOOD, "telegram ${Personal.match(fromTelegram, cs)}")
    }

    @Test fun randomForestTalkStillCounts() {
        val e = ev("Random forests and gradient boosting: a hands-on machine learning workshop", "Bring your laptop. For students and developers.")
        assertTrue(Personal.match(e, cs).score >= CareerScorer.GOOD, "match ${Personal.match(e, cs)}")
    }
}

/** The same guarantees for every kind of student, not just one profile. */
class EveryProfileTest {
    private val degrees = listOf(
        "Computer Science", "Computer Engineering", "Data Science and Artificial Intelligence", "Information Systems",
        "Information Engineering and Media", "Electrical and Electronic Engineering", "Mechanical Engineering",
        "Business", "Business Analytics", "Accountancy", "Economics", "Mathematical Sciences", "Physics",
        "Biological Sciences", "Communication Studies", "Psychology", "Law", "Medicine", "Architecture", "History",
        "Sociology", "Environmental Science", "Nursing", "Design and Artificial Intelligence", "Urban Science", null,
    )
    private val unis = listOf("Nanyang Technological University (NTU)", "National University of Singapore (NUS)",
        "Singapore University of Technology and Design (SUTD)", null)
    private val interestSets = listOf(emptySet(), setOf(GainType.COMPETITION), setOf(GainType.HIRING), setOf(GainType.NETWORKING, GainType.CREDITS), GainType.entries.toSet())
    private val timeSets = listOf(emptySet(), setOf(TimeSlot.WEEKDAY_DAY), setOf(TimeSlot.WEEKDAY_EVENING), setOf(TimeSlot.WEEKEND), TimeSlot.entries.toSet())

    private fun profiles() = sequence {
        for (d in degrees) for (u in unis) for (i in interestSets) for (t in timeSets) for (y in listOf(1, 4))
            yield(Profile(university = u, yearOfStudy = y, course = d, interests = i, freeTimes = t))
        yield(Profile())
    }

    private fun ev(title: String, desc: String, src: String, start: Long) =
        CareerScorer.score(Event(id = title, title = title, description = desc, url = "https://x/$title", startMs = start,
            sources = listOf(SourceHit(src, src, "https://x", 0))))

    private val sat = 1_800_403_200_000L
    private val leisure = listOf(
        ev("Forest & Mud: Dover -> Clementi", "Join us for a muddy trek through Dover Forest to Clementi Forest. Challenge yourself and meet our community of nature lovers! Prizes for the muddiest shoes. Members only.", "meetup", sat),
        ev("Community gardening morning", "Green thumbs welcome! Learn to grow herbs with our friendly community. Workshop materials provided.", "meetup", sat),
        ev("Sunday hike and brunch", "Easy hike, then brunch together. Meet new friends!", "meetup", sat),
        ev("New Mums Sing", "Singing group for new mums and babies.", "meetup", sat),
    )
    private val hackAndRoll = ev("Hack&Roll 2027", "", "watchlist", sat)

    @Test fun leisureNeverShowsForAnyone() {
        for (p in profiles()) for (e in leisure) {
            val m = Personal.match(e, p)
            assertTrue(m.score < CareerScorer.MIN_SHOWN, "${e.title} scored ${m.score} for ${p.course}/${p.interests}/${p.freeTimes}: ${m.reasons}")
        }
    }

    @Test fun flagshipAlwaysNearTheTop() {
        for (p in profiles()) {
            val m = Personal.match(hackAndRoll, p)
            assertTrue(m.score >= CareerScorer.TOP, "Hack&Roll scored ${m.score} for ${p.course}/${p.interests}/${p.freeTimes}: ${m.reasons}")
        }
    }
}
