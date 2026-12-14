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

class WatchAndTelegramTest {
    @Test fun `date ranges`() {
        assertEquals("2027-01-16 00:00", sgt(Dates.findInText("Join Hack&Roll 2027 on 16th-17th Jan 2027!", NOW)!!.ms))
        assertEquals("2027-02-27 00:00", sgt(Dates.findInText("Deep Learning Week: 27 Feb – 7 Mar 2027 at NTU", NOW)!!.ms))
        assertEquals("2027-01-17 23:59", sgt(Dates.findRangeEnd("Sat 16 – Sun 17 Jan 2027", NOW)))
    }

    @Test fun `official event site without structured data`() {
        val html = """<html><head><title>Hack&Roll 2027</title><meta property="og:title" content="Hack&Roll 2027">
            <meta name="description" content="Join Hack&Roll 2027, Singapore's largest student-run hackathon on 16th-17th Jan 2027!"></head>
            <body><main><h1>Hack&Roll 2027</h1><p>NUS CAPT + RC4</p><p>Applications will open soon.</p></main></body></html>"""
        val e = sg.eventradar.core.parse.HtmlListingParser.detail(html, "https://hacknroll.org/", NOW)!!
        assertEquals("Hack&Roll 2027", e.title)
        assertEquals("2027-01-16 00:00", sgt(e.startMs))
        assertEquals("2027-01-17 23:59", sgt(e.endMs))
        assertEquals(RegStatus.NOT_YET_OPEN, e.registration)
        assertTrue(CareerScorer.score(e).gains.any { it.type == GainType.COMPETITION })
    }

    @Test fun `telegram posts`() {
        val html = """<div class="tgme_widget_message" data-post="hackathonsinsg/256">
            <div class="tgme_widget_message_text">🚀 iNTUition V13.0 hackathon at NTU<br>📅 5–8 February 2027<br>💰 Prize pool $4,000<br>Register: <a href="https://forms.gle/abc">forms.gle/abc</a></div>
            <a class="tgme_widget_message_date"><time datetime="2026-12-10T08:15:00+00:00"></time></a></div>
            <div class="tgme_widget_message" data-post="hackathonsinsg/257">
            <div class="tgme_widget_message_text">Builder night <a href="https://luma.com/abcd1234">luma.com/abcd1234</a></div>
            <a><time datetime="2026-12-11T08:15:00+00:00"></time></a></div>"""
        val posts = sg.eventradar.core.parse.TelegramParser.parse(html, "Hackathons in SG")
        assertEquals(2, posts.size)
        val engine = RadarEngine({ url ->
            if (url.contains("t.me/s/")) html
            else if (url.contains("luma.com/abcd1234")) """<script type="application/ld+json">{"@type":"Event","name":"AI Builder Night","startDate":"2027-01-08T19:00:00+08:00","url":"https://luma.com/abcd1234"}</script>"""
            else throw java.io.IOException("HTTP 404")
        }, threads = 1)
        val src = DefaultSources.all.first { it.id == "tg-hackathonsinsg" }
        val r = engine.run(EngineState(), listOf(src), NOW)
        val titles = r.newEvents.map { it.title }.toSet()
        assertTrue("AI Builder Night" in titles, titles.toString())
        val intu = r.newEvents.first { it.title.startsWith("🚀 iNTUition") || it.title.contains("iNTUition") }
        assertEquals("2027-02-05 00:00", sgt(intu.startMs))
        assertEquals("https://t.me/hackathonsinsg/256", intu.url)
        assertEquals("https://forms.gle/abc", intu.registerUrl)
    }
}
