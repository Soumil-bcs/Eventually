package sg.eventradar.core

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScorerTest {
    private fun ev(title: String, desc: String = "") = Event(id = title, title = title, description = desc, url = "https://x/$title")

    @Test fun `career events beat leisure events`() {
        val fair = CareerScorer.score(ev("Tech Career Fair for students", "50 employers hiring interns"))
        val hack = CareerScorer.score(ev("Hack&Roll 2027 hackathon", "24-hour hackathon for university students, prizes"))
        val workshop = CareerScorer.score(ev("Hands-on LLM workshop", "Build an AI agent with Python"))
        val yoga = CareerScorer.score(ev("Sunset Yoga & Wine"))
        val party = CareerScorer.score(ev("AI Builders New Year Countdown Party"))
        assertTrue(fair.score >= CareerScorer.TOP, "fair ${fair.score}")
        assertTrue(hack.score >= 40, "hack ${hack.score}")
        assertTrue(workshop.score >= CareerScorer.GOOD, "workshop ${workshop.score}")
        assertEquals(0, yoga.score)
        assertTrue(party.score < CareerScorer.MIN_SHOWN, "party ${party.score}")
        assertTrue(fair.gains.any { it.type == GainType.HIRING })
        assertTrue(fair.prep.any { it.contains("resume", true) })
        assertTrue(hack.forStudents)
        assertTrue(workshop.topics.contains("Artificial intelligence and machine learning"))
    }

    @Test fun `get rich seminars are filtered`() {
        assertTrue(CareerScorer.score(ev("Networking: passive income workshop", "financial freedom")).score < 20)
    }
}

class EngineTest {
    private val lumaPage = fixture("luma_city.json").replace("\"has_more\":true", "\"has_more\":false")

    private fun fakeHttp(calls: MutableList<String>) = Http { url ->
        calls += url
        when {
            url.contains("/url?url=singapore") -> """{"data":{"place":{"api_id":"discplace-sg"}}}"""
            url.contains("get-paginated-events") && !url.contains("query=") -> lumaPage
            url.contains("get-paginated-events") -> """{"entries":[],"has_more":false}"""
            url.contains("calendar/get-items") -> """{"entries":[],"has_more":false}"""
            url.contains("/event/get?api_id=evt-AAA") -> fixture("luma_event.json")
            url.contains("/event/get") -> """{"description_mirror":{"type":"doc","content":[{"type":"paragraph","content":[{"type":"text","text":"Relax by the sea."}]}]}}"""
            url.contains("ntu.edu.sg/computing/news-events/events") -> fixture("jsonld_page.html")
            else -> throw IOException("HTTP 404")
        }
    }

    private val sources = listOf(
        DefaultSources.all.first { it.id == "luma-sg" },
        DefaultSources.all.first { it.id == "luma-followed" },
        DefaultSources.all.first { it.id == "ntu" },
    )

    @Test fun `first run finds events, second run reports nothing new`() {
        val calls = mutableListOf<String>()
        val engine = RadarEngine(fakeHttp(calls), threads = 2)
        val r1 = engine.run(EngineState(), sources, NOW)
        val titles = r1.newEvents.map { it.title }.toSet()
        assertTrue("AI Engineer Career Night: Hiring Mixer" in titles)
        assertTrue("NTU Career Fair 2027" in titles)
        val career = r1.state.events["https://luma.com/ai-career-night"]!!
        assertTrue(career.description.contains("hiring interns"), "details fetched")
        assertTrue(career.score >= 50, "score ${career.score}")
        assertTrue("cal-ORG1" in r1.state.followedCalendars, "organiser followed")
        assertTrue("cal-ORG2" !in r1.state.followedCalendars, "leisure organiser not followed")
        assertEquals("discplace-sg", r1.state.lumaPlaceIds["singapore"])

        // 20 minutes later: Luma runs again, NTU (every 180 min) does not; nothing is new.
        val r2 = engine.run(r1.state, sources, NOW + 20 * 60_000L)
        assertEquals(0, r2.newEvents.size)
        assertEquals(r1.state.events.keys, r2.state.events.keys)
        assertEquals(r1.state.statuses["ntu"]!!.lastRunMs, r2.state.statuses["ntu"]!!.lastRunMs)
    }

    @Test fun `same event on two sites is merged`() {
        val calls = mutableListOf<String>()
        val dup = Http { url ->
            when {
                url.contains("/url?url=") -> """{"data":{"place":{"api_id":"discplace-sg"}}}"""
                url.contains("get-paginated-events") && !url.contains("query=") -> fixture("luma_city.json").replace("\"has_more\":true", "\"has_more\":false")
                url.contains("ntu.edu.sg/computing/news-events/events") -> """<script type="application/ld+json">{"@type":"Event","name":"AI Engineer Career Night - Hiring Mixer","startDate":"2027-01-20T18:30:00+08:00","url":"https://www.ntu.edu.sg/events/x"}</script>"""
                url.contains("/event/get") -> fixture("luma_event.json")
                else -> """{"entries":[],"has_more":false}"""
            }.also { calls += url }
        }
        val r = RadarEngine(dup, threads = 1).run(EngineState(), sources, NOW)
        val matches = r.state.events.values.filter { it.title.startsWith("AI Engineer Career Night") }
        assertEquals(1, matches.size)
        assertEquals(2, matches[0].sources.size)
    }

    @Test fun `source errors are recorded without stopping the run`() {
        val r = RadarEngine({ throw IOException("HTTP 403") }, threads = 2).run(EngineState(), sources, NOW)
        assertEquals("HTTP 403", r.state.statuses["luma-sg"]!!.lastError)
        assertTrue(r.newEvents.isEmpty())
    }
}
