package sg.eventradar.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FeedTest {
    private val now = 1_800_000_000_000L
    private fun ev(id: String, title: String, desc: String, inDays: Int, score: Int) = Event(
        id = id, title = title, description = desc, url = "https://example.com/$id",
        startMs = now + inDays * 86_400_000L, score = score, firstSeenMs = now - 3600_000L,
        sources = listOf(SourceHit("luma-sg", "Luma: Singapore", "https://example.com/$id", now)),
    )

    @Test
    fun keepsOnlyUpcomingCareerEventsWithRules() {
        val state = EngineState(events = listOf(
            ev("a", "Backend hiring night", "Open to Singapore Citizens and Permanent Residents only. Year 3 and above students.", 5, 70),
            ev("b", "Sunday yoga", "Relax.", 5, 3),
            ev("c", "Old talk", "Hiring.", -3, 80),
        ).associateBy { it.id })
        val feed = buildFeed(state, 10, now)
        assertEquals(listOf("a"), feed.events.map { it.id })
        val labels = feed.events.single().rules.map { it.label }
        assertTrue("Singapore Citizens and Permanent Residents only" in labels, labels.toString())
        assertTrue("Year 3 and above" in labels, labels.toString())
    }

    @Test
    fun shortensLongDescriptions() {
        val long = "Hiring engineers. " + "word ".repeat(400)
        val feed = buildFeed(EngineState(events = mapOf("a" to ev("a", "Hiring night", long, 2, 60))), 1, now)
        assertTrue(feed.events.single().description.length <= 701)
    }
}

class FocusGroupTest {
    @Test
    fun researchFocusGroupIsNotACareerEvent() {
        val e = CareerScorer.score(Event(id = "f", title = "SHARE YOUR WORKPLACE STORY In-Person Focus Group Discussion",
            description = "In-Person Research Focus Group. We are exploring cross-cultural collaboration in Singapore workplaces. Token of Appreciation provided. Meet the research team.",
            url = "u"))
        kotlin.test.assertTrue(e.score < CareerScorer.MIN_SHOWN, "score was ${e.score}")
    }
}
