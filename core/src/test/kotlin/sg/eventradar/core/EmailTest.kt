package sg.eventradar.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmailTest {
    @Test fun `unwraps outlook safe links`() {
        val wrapped = "https://apc01.safelinks.protection.outlook.com/?url=https%3A%2F%2Fluma.com%2Fai-career-night&data=xyz&reserved=0"
        assertEquals("https://luma.com/ai-career-night", EmailExtractor.unwrap(wrapped))
    }

    @Test fun `finds event links and skips junk`() {
        val m = EmailMessage("1", "Luma <hello@luma.com>", "You're invited", "",
            html = """<a href="https://luma.com/ai-career-night?utm_source=email">RSVP</a> <a href="https://luma.com/unsubscribe/x">Unsubscribe</a>
                <a href="https://www.eventbrite.sg/e/startup-fair-123456789?aff=x">Fair</a> <a href="https://luma.com/discover">Discover</a>""")
        val links = EmailExtractor.eventLinks(m)
        assertEquals(2, links.size)
        assertTrue(links[0].startsWith("https://luma.com/ai-career-night"))
    }

    @Test fun `reads an event from plain email text`() {
        val body = """Dear students,
            |CCDS is organising an Industry Talk by Grab engineers.
            |Date: Thursday, 21 January 2027, 7.00pm
            |Venue: LT2A, NTU
            |Register here: https://forms.office.com/r/abc123
            |Unsubscribe: https://lists.ntu.edu.sg/unsubscribe""".trimMargin()
        val e = EmailExtractor.fallbackEvent(EmailMessage("2", "\"CCDS Events\" <ccds@ntu.edu.sg>", "FW: [CCDS] Industry Talk by Grab", body), NOW)
        assertNotNull(e)
        assertEquals("Industry Talk by Grab", e.title)
        assertEquals("2027-01-21 19:00", sgt(e.startMs))
        assertEquals("LT2A, NTU", e.venueName)
        assertEquals("https://forms.office.com/r/abc123", e.registerUrl)
        assertEquals("CCDS Events", e.organiser)
    }

    @Test fun `ignores non-event emails`() {
        assertNull(EmailExtractor.fallbackEvent(EmailMessage("3", "a@b", "Your receipt", "Thanks for your order on 3 March 2027."), NOW))
    }

    @Test fun `email about a known event adds a source but is not new`() {
        val engine = RadarEngine({ url ->
            when {
                url.contains("/url?url=") -> """{"data":{"place":{"api_id":"discplace-sg"}}}"""
                url.contains("get-paginated-events") && !url.contains("query=") -> fixture("luma_city.json").replace("\"has_more\":true", "\"has_more\":false")
                url.contains("/event/get") -> fixture("luma_event.json")
                url.contains("eventbrite.sg/e/") -> fixture("eventbrite.html")
                else -> """{"entries":[],"has_more":false}"""
            }
        }, threads = 1)
        val s1 = engine.run(EngineState(), listOf(DefaultSources.all.first { it.id == "luma-sg" }), NOW).state
        val mail = EmailMessage("9", "Me <me@gmail.com>", "Fwd: AI Engineer Career Night", "",
            html = """<a href="https://lu.ma/ai-career-night">Register</a> and also <a href="https://www.eventbrite.sg/e/startup-internship-fair-singapore-123456789">fair</a>""")
        val r = engine.ingestEmails(s1, listOf(mail), now = NOW + 1000)
        assertEquals(listOf("Startup Internship Fair Singapore"), r.newEvents.map { it.title })
        val known = r.state.events["https://luma.com/ai-career-night"]!!
        assertTrue(known.sources.any { it.sourceName.startsWith("Email") })
    }
}
