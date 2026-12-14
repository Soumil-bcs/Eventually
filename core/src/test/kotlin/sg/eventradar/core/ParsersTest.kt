package sg.eventradar.core

import org.jsoup.Jsoup
import sg.eventradar.core.parse.EventbriteParser
import sg.eventradar.core.parse.HtmlListingParser
import sg.eventradar.core.parse.IcsParser
import sg.eventradar.core.parse.JsonLdParser
import sg.eventradar.core.parse.LumaParser
import sg.eventradar.core.parse.MeetupParser
import sg.eventradar.core.parse.RssParser
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

fun fixture(name: String): String = object {}.javaClass.getResource("/$name")!!.readText()
val NOW: Long = Instant.parse("2026-12-14T00:00:00Z").toEpochMilli()
fun sgt(ms: Long?) = Dates.format(ms!!, "yyyy-MM-dd HH:mm")

class LumaParserTest {
    @Test fun `parses Singapore events and skips other cities`() {
        val page = LumaParser.parsePage(fixture("luma_city.json"))
        assertEquals(listOf("AI Engineer Career Night: Hiring Mixer", "Sunset Yoga & Wine"), page.events.map { it.title })
        assertEquals("CURSOR2", page.nextCursor)
        val e = page.events[0]
        assertEquals("https://luma.com/ai-career-night", e.url)
        assertEquals("2027-01-20 18:30", sgt(e.startMs))
        assertEquals(RegStatus.NEAR_CAPACITY, e.registration)
        assertEquals("Free", e.priceText)
        assertEquals("AI Builders SG", e.organiser)
        assertEquals(listOf("Jane Tan", "Raj Kumar"), e.hosts)
        assertEquals("Lorong AI", e.venueName)
        assertEquals(12, e.spotsRemaining)
        assertEquals("cal-ORG1", e.lumaCalendarId)
        assertEquals("S$35", page.events[1].priceText)
    }

    @Test fun `reads description from prosemirror`() {
        val d = LumaParser.parseDescription(fixture("luma_event.json"))!!
        assertTrue(d.startsWith("Meet 6 startups that are hiring interns"))
        assertTrue(d.contains("• Resume review booth"))
    }

    @Test fun `finds ids in url resolver response`() {
        assertEquals("discplace-xyz", LumaParser.findId("""{"kind":"discover-place","data":{"place":{"api_id":"discplace-xyz","name":"Singapore"}}}""", "discplace-"))
        assertEquals("cal-123", LumaParser.findId("""{"kind":"calendar","data":{"calendar":{"api_id":"cal-123"}}}""", "cal-"))
        assertNull(LumaParser.findId("""{"kind":"event"}""", "cal-"))
    }
}

class JsonLdTest {
    @Test fun `reads schema org events inside graph`() {
        val events = JsonLdParser.parse(Jsoup.parse(fixture("jsonld_page.html")), "https://www.ntu.edu.sg/events")
        assertEquals(1, events.size)
        val e = events[0]
        assertEquals("NTU Career Fair 2027", e.title)
        assertEquals("https://www.ntu.edu.sg/events/career-fair-2027", e.url)
        assertEquals("2027-02-05 10:00", sgt(e.startMs))
        assertEquals("NTU Sports Hall", e.venueName)
        assertEquals("50 Nanyang Avenue, Singapore, 639798", e.address)
        assertEquals(true, e.isFree)
        assertEquals(RegStatus.OPEN, e.registration)
        assertEquals("2027-02-01 23:59", sgt(e.regDeadlineMs))
        assertTrue(e.description.contains("Over 100 employers hiring"))
        assertTrue(e.description.contains("\n"))
    }

    @Test fun `listing returns matching links`() {
        val l = HtmlListingParser.listing(fixture("jsonld_page.html"), "https://www.ntu.edu.sg/events", """ntu\.edu\.sg/events/.+/.+""")
        assertEquals(listOf("https://www.ntu.edu.sg/events/talk/data-science-talk"), l.links)
    }

    @Test fun `detail page without structured data uses text date`() {
        val html = "<html><head><meta property='og:title' content='AI Talk | NUS'></head><body><main><h1>AI Talk</h1><p>Date: Thursday, 14 January 2027</p><p>Time: 7.00pm to 9pm</p><p>Speakers from industry.</p></main></body></html>"
        val e = HtmlListingParser.detail(html, "https://www.nus.edu.sg/events/ai-talk", NOW)!!
        assertEquals("AI Talk", e.title)
        assertEquals("2027-01-14 19:00", sgt(e.startMs))
    }

    @Test fun `page with no future date is not an event`() {
        val html = "<html><body><h1>About us</h1><p>Founded 3 March 1991.</p></body></html>"
        assertNull(HtmlListingParser.detail(html, "https://x.sg/about", NOW))
    }
}

class SiteParsersTest {
    @Test fun `meetup apollo state`() {
        val e = MeetupParser.parse(fixture("meetup.html"), "https://www.meetup.com/find/").single()
        assertEquals("Python User Group: Tech Talks + Networking", e.title)
        assertEquals("Google Singapore", e.venueName)
        assertEquals("PythonSG", e.organiser)
        assertEquals(75, e.guestCount)
        assertEquals("2027-01-15 19:00", sgt(e.startMs))
        assertEquals(true, e.isFree)
    }

    @Test fun `eventbrite server data`() {
        val e = EventbriteParser.parse(fixture("eventbrite.html"), "https://www.eventbrite.sg/d/x").single()
        assertEquals("Startup Internship Fair Singapore", e.title)
        assertEquals("2027-03-01 14:00", sgt(e.startMs))
        assertEquals("BLOCK71", e.venueName)
        assertEquals("https://eventbrite/e/123456789", e.id)
        assertEquals("Free", e.priceText)
    }

    @Test fun `ics feed`() {
        val e = IcsParser.parse(fixture("feed.ics")).single()
        assertEquals("Cloud Workshop: Deploy your first API, hands-on", e.title)
        assertEquals("2027-01-10 14:00", sgt(e.startMs))
        assertEquals("2027-01-10 17:00", sgt(e.endMs))
        assertEquals("AWS Singapore Office", e.venueName)
        assertTrue(e.description.contains("Bring a laptop.\nRegister"))
    }

    @Test fun `rss item date from text`() {
        val e = RssParser.parse(fixture("rss.xml"), NOW).single()
        assertEquals("2027-02-12 09:30", sgt(e.startMs))
        assertFalse(e.allDay)
    }
}

class TextTest {
    @Test fun canonical() {
        assertEquals("https://luma.com/abc", Text.canonicalUrl("https://lu.ma/abc?utm_source=x"))
        assertEquals("https://meetup.com/g/events/1", Text.canonicalUrl("http://www.meetup.com/g/events/1/"))
    }

    @Test fun `dates in text`() {
        assertEquals("2027-03-05 18:30", sgt(Dates.findInText("Join us on March 5th, 2027 at 6:30 PM", NOW)!!.ms))
        assertEquals("2027-01-09 14:00", sgt(Dates.findInText("Sat, 9 Jan 2027 | 14:00 - 17:00", NOW)!!.ms))
        assertNull(Dates.findInText("Held on 9 Jan 2020", NOW))
        assertNotNull(Dates.parse("2027-01-09"))
    }
}
