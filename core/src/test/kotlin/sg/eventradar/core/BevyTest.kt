package sg.eventradar.core

import sg.eventradar.core.parse.BevyParser
import kotlin.test.Test
import kotlin.test.assertEquals

class BevyTest {
    @Test
    fun readsGdgApi() {
        val body = """{"count":1,"results":[{"id":1,"title":"Build with AI Singapore","start_date":"2027-01-20T18:30:00+08:00",
            "end_date":"2027-01-20T21:00:00+08:00","url":"https://gdg.community.dev/events/details/google-gdg-singapore-presents-build-with-ai/",
            "event_type_title":"Workshop","description_short":"Hands-on Gemini workshop","venue_name":"Google Singapore"}]}"""
        val e = BevyParser.parse(body, "GDG Singapore").single()
        assertEquals("Build with AI Singapore", e.title)
        assertEquals("Google Singapore", e.venueName)
        assertEquals(Dates.parse("2027-01-20T18:30:00+08:00")!!.ms, e.startMs)
    }
}

class BusyTest {
    @Test
    fun examWeeksLowerTheMatch() {
        val start = Dates.parse("2027-04-27T19:00:00+08:00")!!.ms
        val e = Event(id = "x", title = "AI talk", startMs = start, url = "https://x", score = 60)
        val day = java.time.LocalDate.of(2027, 4, 27).toEpochDay()
        val p = Profile(busyPeriods = listOf(BusyPeriod("exams", day - 2, day + 10)))
        assertEquals(30, Personal.match(e, p).score)
        assertEquals(60, Personal.match(e, Profile()).score)
    }
}

class RelevanceTest {
    @Test
    fun parentingEventIsNotForACsStudent() {
        val raw = Event(id = "m", title = "New Mums Sing: community singing workshop", description = "A friendly community workshop for new mums and babies. Meet other parents.", url = "https://x", startMs = Dates.parse("2027-01-10T10:00:00+08:00")!!.ms)
        val e = CareerScorer.score(raw)
        val me = Profile(course = "Computer Science")
        val m = Personal.match(e, me)
        kotlin.test.assertTrue(m.score < CareerScorer.MIN_SHOWN, "score ${e.score} -> ${m.score}")
        val talk = CareerScorer.score(Event(id = "t", title = "AI engineering talk and hiring night", description = "Software engineers from Grab share how they build ML systems. We're hiring interns.", url = "https://y"))
        kotlin.test.assertTrue(Personal.match(talk, me).score >= CareerScorer.TOP)
    }
}

class NicheCourseTest {
    @Test
    fun nicheCourseWordsBoostMatchingEvents() {
        val me = Profile(university = "Singapore University of Technology and Design (SUTD)", course = "Architecture and Sustainable Design")
        val e = CareerScorer.score(Event(id = "a", title = "Architecture careers evening with local firms", description = "Meet architects hiring interns.", url = "https://z"))
        kotlin.test.assertTrue(Personal.match(e, me).reasons.any { it.startsWith("Mentions architecture") })
    }
}

class TravelTest {
    @Test
    fun estimatesTravelFromCampus() {
        val ntu = "Nanyang Technological University (NTU)"
        val lorong = Event(id = "l", title = "x", url = "u", venueName = "Lorong AI", address = "1 Fusionopolis Way")
        val cbd = Event(id = "c", title = "x", url = "u", venueName = "Some office", address = "1 Something Rd, Singapore 048616")
        val m1 = Travel.minutes(lorong, ntu)!!
        val m2 = Travel.minutes(cbd, ntu)!!
        kotlin.test.assertTrue(m1 in 40..70, "one-north $m1")
        kotlin.test.assertTrue(m2 in 60..95, "cbd $m2")
        kotlin.test.assertEquals(null, Travel.minutes(lorong.copy(isOnline = true), ntu))
    }
}

class CvTest {
    @Test
    fun linesAndStreak() {
        val e = CareerScorer.score(Event(id = "h", title = "Hack&Roll 2027", description = "24-hour hackathon with prizes", organiser = "NUS Hackers", url = "u", startMs = Dates.parse("2027-01-16T10:00:00+08:00")!!.ms))
        kotlin.test.assertEquals("Competed in Hack&Roll 2027 (NUS Hackers) — January 2027", CvLines.line(e))
        val now = Dates.parse("2027-01-20T12:00:00+08:00")!!.ms
        val w = 7 * 86_400_000L
        kotlin.test.assertEquals(3, CvLines.streak(listOf(now - 86_400_000L, now - w, now - 2 * w, now - 5 * w), now))
        kotlin.test.assertEquals(0, CvLines.streak(listOf(now - 3 * w), now))
    }
}
