package sg.eventradar.core.parse

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import sg.eventradar.core.Dates
import sg.eventradar.core.Event
import sg.eventradar.core.RegStatus
import sg.eventradar.core.Text
import sg.eventradar.core.arr
import sg.eventradar.core.bool
import sg.eventradar.core.dbl
import sg.eventradar.core.get
import sg.eventradar.core.int
import sg.eventradar.core.obj
import sg.eventradar.core.str
import sg.eventradar.core.walk

private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

/** Extracts the JSON object assigned in `marker = {...}` inside a script, by matching braces. */
internal fun extractJsonAfter(html: String, marker: String): String? {
    val i = html.indexOf(marker).takeIf { it >= 0 } ?: return null
    val start = html.indexOf('{', i).takeIf { it >= 0 } ?: return null
    var depth = 0; var inStr = false; var esc = false
    for (k in start until html.length) {
        val c = html[k]
        if (inStr) { if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false; continue }
        when (c) {
            '"' -> inStr = true
            '{' -> depth++
            '}' -> { depth--; if (depth == 0) return html.substring(start, k + 1) }
        }
    }
    return null
}

/**
 * Meetup search and group pages are Next.js pages with an Apollo cache in __NEXT_DATA__.
 * Events are objects with title + dateTime + eventUrl; venue and group are references into the cache.
 */
object MeetupParser {
    fun parse(html: String, pageUrl: String): List<Event> {
        val doc = Jsoup.parse(html, pageUrl)
        val data = doc.selectFirst("script#__NEXT_DATA__")?.data()
        val out = mutableListOf<Event>()
        if (data != null) {
            val root = runCatching { lenientJson.parseToJsonElement(data) }.getOrNull()
            if (root != null) {
                val cache = mutableMapOf<String, JsonObject>()
                root.walk { o ->
                    for (key in listOf("__APOLLO_STATE__", "apolloState")) {
                        o[key].obj()?.forEach { (k, v) -> v.obj()?.let { cache[k] = it } }
                    }
                }
                fun deref(e: JsonElement?): JsonObject? {
                    val o = e.obj() ?: return null
                    return o["__ref"].str()?.let { cache[it] } ?: o
                }
                root.walk { o ->
                    if (o["title"] != null && o["dateTime"] != null && o["eventUrl"] != null) {
                        runCatching { toEvent(o, ::deref) }.getOrNull()?.let { out += it }
                    }
                }
            }
        }
        out += JsonLdParser.parse(doc, pageUrl)
        return out.distinctBy { it.id }
    }

    private fun toEvent(o: JsonObject, deref: (JsonElement?) -> JsonObject?): Event? {
        val url = o["eventUrl"].str() ?: return null
        val venue = deref(o["venue"])
        val group = deref(o["group"])
        val isOnline = o["eventType"].str() == "ONLINE" || o["isOnline"].bool() == true
        val city = venue["city"].str()
        if (!isOnline && city != null && !city.contains("Singapore", true) && venue["country"].str()?.lowercase() !in listOf(null, "sg")) return null
        val fee = deref(o["feeSettings"])
        val amount = fee["amount"].dbl()
        val rsvps = deref(o["rsvps"]) ?: deref(o["going"])
        val photo = deref(o["featuredEventPhoto"])
        return Event(
            id = Text.canonicalUrl(url),
            title = o["title"].str()!!.trim(),
            description = Text.htmlToText(o["description"].str()),
            startMs = Dates.parse(o["dateTime"].str())?.ms,
            endMs = Dates.parse(o["endTime"].str())?.ms,
            venueName = if (isOnline) "Online" else venue["name"].str(),
            address = listOfNotNull(venue["address"].str(), venue["city"].str()).joinToString(", ").ifBlank { null },
            isOnline = isOnline,
            organiser = group["name"].str(),
            url = url,
            registerUrl = url,
            imageUrl = photo["highResUrl"].str() ?: photo["baseUrl"].str(),
            isFree = amount?.let { it == 0.0 } ?: (fee == null),
            priceText = if (amount != null && amount > 0) "${fee["currency"].str() ?: "SGD"} ${amount}" else if (fee == null) "Free" else null,
            registration = if (o["status"].str() == "CANCELLED") RegStatus.CANCELLED else RegStatus.OPEN,
            guestCount = rsvps["totalCount"].int() ?: o["going"].int(),
            detailsFetched = o["description"].str() != null,
        )
    }
}

/** Eventbrite search pages embed results in window.__SERVER_DATA__, and event pages carry JSON-LD. */
object EventbriteParser {
    fun parse(html: String, pageUrl: String): List<Event> {
        val out = mutableListOf<Event>()
        extractJsonAfter(html, "__SERVER_DATA__")?.let { body ->
            runCatching { lenientJson.parseToJsonElement(body) }.getOrNull()?.walk { o ->
                if (o["name"] != null && o["start_date"] != null && o["url"] != null) {
                    runCatching { toEvent(o) }.getOrNull()?.let { out += it }
                }
            }
        }
        out += JsonLdParser.parse(Jsoup.parse(html, pageUrl), pageUrl)
        return out.distinctBy { it.id }
    }

    private fun toEvent(o: JsonObject): Event? {
        val name = (o["name"].str() ?: o["name"]["text"].str()) ?: return null
        val url = o["url"].str() ?: return null
        val tz = o["timezone"].str()?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() } ?: sg.eventradar.core.SGT
        fun dt(d: String?, t: String?) = d?.let { Dates.parse(if (t != null) "${d}T$t" else d, tz) }
        val start = dt(o["start_date"].str(), o["start_time"].str())
        val venue = o["primary_venue"].obj()
        val ticket = o["ticket_availability"].obj()
        val online = o["is_online_event"].bool() == true
        val city = venue["address"]["city"].str()
        if (!online && city != null && !city.contains("Singapore", true)) return null
        return Event(
            id = Text.canonicalUrl(url),
            title = name.trim(),
            description = Text.clean(o["summary"].str() ?: ""),
            startMs = start?.ms,
            endMs = dt(o["end_date"].str(), o["end_time"].str())?.ms,
            allDay = start?.allDay ?: false,
            venueName = if (online) "Online" else venue["name"].str(),
            address = venue["address"]["localized_address_display"].str(),
            isOnline = online,
            organiser = o["primary_organizer"]["name"].str(),
            url = url,
            registerUrl = o["tickets_url"].str() ?: url,
            imageUrl = o["image"]["url"].str(),
            isFree = ticket["is_free"].bool(),
            priceText = if (ticket["is_free"].bool() == true) "Free" else ticket["minimum_ticket_price"]["display"].str(),
            registration = when {
                ticket["is_sold_out"].bool() == true -> RegStatus.SOLD_OUT
                ticket["has_available_tickets"].bool() == false -> RegStatus.CLOSED
                else -> RegStatus.OPEN
            },
        )
    }
}

/** iCalendar (.ics) feeds, e.g. calendar subscriptions. */
object IcsParser {
    fun parse(body: String): List<Event> {
        val lines = body.replace("\r\n", "\n").replace("\n ", "").replace("\n\t", "").lines()
        val out = mutableListOf<Event>()
        var cur: MutableMap<String, Pair<Map<String, String>, String>>? = null
        for (line in lines) {
            when {
                line == "BEGIN:VEVENT" -> cur = mutableMapOf()
                line == "END:VEVENT" -> { cur?.let { toEvent(it) }?.let { out += it }; cur = null }
                cur != null -> {
                    val colon = line.indexOf(':').takeIf { it > 0 } ?: continue
                    val head = line.substring(0, colon).split(';')
                    val params = head.drop(1).mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1].trim('"') } }.toMap()
                    cur[head[0].uppercase()] = params to line.substring(colon + 1)
                }
            }
        }
        return out
    }

    private fun unescape(s: String) = s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")

    private fun date(v: Pair<Map<String, String>, String>?): sg.eventradar.core.When? {
        val (params, raw) = v ?: return null
        val zone = params["TZID"]?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() } ?: sg.eventradar.core.SGT
        return when {
            raw.length == 8 -> Dates.parse("${raw.substring(0, 4)}-${raw.substring(4, 6)}-${raw.substring(6, 8)}", zone)
            raw.endsWith("Z") -> Dates.parse(
                "${raw.substring(0, 4)}-${raw.substring(4, 6)}-${raw.substring(6, 8)}T${raw.substring(9, 11)}:${raw.substring(11, 13)}:${raw.substring(13, 15)}Z")
            raw.length >= 15 -> Dates.parse(
                "${raw.substring(0, 4)}-${raw.substring(4, 6)}-${raw.substring(6, 8)}T${raw.substring(9, 11)}:${raw.substring(11, 13)}:${raw.substring(13, 15)}", zone)
            else -> null
        }
    }

    private fun toEvent(p: Map<String, Pair<Map<String, String>, String>>): Event? {
        val title = p["SUMMARY"]?.second?.let(::unescape) ?: return null
        val desc = p["DESCRIPTION"]?.second?.let(::unescape) ?: ""
        val url = p["URL"]?.second
            ?: Regex("""https?://\S+""").find(desc)?.value
            ?: return null
        val loc = p["LOCATION"]?.second?.let(::unescape)
        val start = date(p["DTSTART"])
        val online = loc?.let { it.startsWith("http") || it.contains("online", true) } ?: false
        if (p["STATUS"]?.second == "CANCELLED") return null
        return Event(
            id = Text.canonicalUrl(url),
            title = title.trim(),
            description = Text.clean(desc),
            startMs = start?.ms,
            endMs = date(p["DTEND"])?.ms,
            allDay = start?.allDay ?: false,
            venueName = if (online) "Online" else loc?.substringBefore(",")?.trim(),
            address = loc?.takeIf { !online },
            isOnline = online,
            organiser = p["ORGANIZER"]?.first?.get("CN"),
            url = url,
            registerUrl = url,
            detailsFetched = desc.isNotBlank(),
        )
    }
}

/** RSS/Atom feeds. The event date is read from the text when the feed has no event fields. */
object RssParser {
    fun parse(body: String, now: Long): List<Event> {
        val doc = Jsoup.parse(body, "", Parser.xmlParser())
        val items = doc.select("item, entry")
        return items.mapNotNull { item ->
            val title = item.selectFirst("title")?.text()?.trim() ?: return@mapNotNull null
            val link = item.selectFirst("link")?.let { it.attr("href").ifBlank { it.text() } }?.trim() ?: return@mapNotNull null
            val html = item.selectFirst("content|encoded, content, description, summary")?.text() ?: ""
            val text = Text.htmlToText(html)
            val start = Dates.findInText("$title\n$text", now)
            Event(
                id = Text.canonicalUrl(link), title = title, description = text,
                startMs = start?.ms, allDay = start?.allDay ?: false,
                url = link, registerUrl = link, detailsFetched = text.isNotBlank(),
            )
        }
    }
}

/**
 * Any web page. Events come from JSON-LD on the page; links matching [linkPattern] are returned
 * so their detail pages can be read with [detail].
 */
object HtmlListingParser {
    data class Listing(val events: List<Event>, val links: List<String>)

    fun listing(html: String, pageUrl: String, linkPattern: String?): Listing {
        val doc = Jsoup.parse(html, pageUrl)
        val events = JsonLdParser.parse(doc, pageUrl)
        val links = if (linkPattern == null) emptyList() else {
            val re = Regex(linkPattern, RegexOption.IGNORE_CASE)
            doc.select("a[href]").mapNotNull { a -> a.absUrl("href").substringBefore('#').takeIf { it.isNotBlank() && re.containsMatchIn(it) } }
                .filter { Text.canonicalUrl(it) != Text.canonicalUrl(pageUrl) }
                .distinctBy { Text.canonicalUrl(it) }
        }
        return Listing(events, links)
    }

    /** Reads one event page: JSON-LD first, otherwise page title, meta description and a date found in the text. */
    fun detail(html: String, pageUrl: String, now: Long): Event? {
        val doc = Jsoup.parse(html, pageUrl)
        JsonLdParser.parse(doc, pageUrl).firstOrNull()?.let { return it.copy(id = Text.canonicalUrl(pageUrl), url = pageUrl) }
        return fallback(doc, pageUrl, now)
    }

    private fun fallback(doc: Document, pageUrl: String, now: Long): Event? {
        val title = doc.selectFirst("meta[property=og:title]")?.attr("content")?.takeIf { it.isNotBlank() }
            ?: doc.selectFirst("h1")?.text()?.takeIf { it.isNotBlank() }
            ?: doc.title().takeIf { it.isNotBlank() }
            ?: return null
        doc.select("script, style, nav, header, footer, noscript, form").remove()
        val main = doc.selectFirst("main, article, [role=main], .content, #content") ?: doc.body()
        val text = Text.htmlToText(main?.html() ?: "")
        val start = Dates.findInText((doc.selectFirst("meta[property=og:description], meta[name=description]")?.attr("content") ?: "") + "\n" + text, now)
            ?: return null // not an event page we can date
        val metaDesc = doc.selectFirst("meta[property=og:description], meta[name=description]")?.attr("content")
        val all = (metaDesc ?: "") + "\n" + text
        val reg = when {
            Regex("(applications?|registrations?|sign[- ]?ups?) (will )?(open|opening) soon|coming soon|stay tuned|save the date", RegexOption.IGNORE_CASE).containsMatchIn(all) -> RegStatus.NOT_YET_OPEN
            Regex("(applications?|registrations?) (are |is )?(now )?closed", RegexOption.IGNORE_CASE).containsMatchIn(all) -> RegStatus.CLOSED
            Regex("waitlist", RegexOption.IGNORE_CASE).containsMatchIn(all) -> RegStatus.WAITLIST
            Regex("(register|apply|sign up) (now|here|today)|applications? (are |is )?(now )?open|registration (is )?(now )?open", RegexOption.IGNORE_CASE).containsMatchIn(all) -> RegStatus.OPEN
            else -> RegStatus.UNKNOWN
        }
        return Event(
            id = Text.canonicalUrl(pageUrl),
            title = title.substringBefore(" | ").trim(),
            description = (if (metaDesc != null && !text.contains(metaDesc.take(40))) metaDesc + "\n\n" + text else text).take(6000),
            startMs = start.ms, allDay = start.allDay,
            endMs = Dates.findRangeEnd(all, now),
            url = pageUrl, registerUrl = pageUrl,
            registration = reg,
            imageUrl = doc.selectFirst("meta[property=og:image]")?.attr("content"),
            detailsFetched = true,
        )
    }
}

/** Public Telegram channel preview pages (https://t.me/s/<channel>). */
object TelegramParser {
    data class Post(val url: String, val timeMs: Long?, val message: sg.eventradar.core.EmailMessage)

    fun parse(html: String, channel: String): List<Post> {
        val doc = Jsoup.parse(html, "https://t.me/")
        return doc.select(".tgme_widget_message").mapNotNull { m ->
            val post = m.attr("data-post").ifBlank { return@mapNotNull null }
            val textEl = m.selectFirst(".tgme_widget_message_text") ?: return@mapNotNull null
            val preview = m.selectFirst(".tgme_widget_message_link_preview")
            val text = Text.htmlToText(textEl.html()) + (preview?.let { "\n" + it.text() } ?: "")
            val time = m.selectFirst("time[datetime]")?.attr("datetime")?.let { Dates.parse(it)?.ms }
            val html2 = textEl.html() + (preview?.outerHtml() ?: "")
            Post(
                "https://t.me/$post", time,
                sg.eventradar.core.EmailMessage(
                    id = "tg:$post", from = channel,
                    subject = text.lineSequence().firstOrNull { it.isNotBlank() }?.take(140) ?: "",
                    text = text, html = html2, receivedMs = time ?: System.currentTimeMillis(),
                ),
            )
        }
    }
}


/** Bevy-run community sites (gdg.community.dev): the public event_slim API returns {"results":[...]} as JSON. */
object BevyParser {
    fun parse(body: String, organiser: String): List<Event> {
        val root = runCatching { lenientJson.parseToJsonElement(body) }.getOrNull() ?: return emptyList()
        val items = root["results"].arr() ?: root.arr() ?: return emptyList()
        return items.mapNotNull { it.obj() }.mapNotNull { o: JsonObject ->
            val title = o["title"].str() ?: return@mapNotNull null
            val url = o["url"].str() ?: return@mapNotNull null
            val type = o["event_type_title"].str().orEmpty()
            val online = type.contains("virtual", true) || type.contains("online", true)
            val venue = o["venue_name"].str()
            val pic = o["cropped_picture_url"].str() ?: o["picture"]["url"].str() ?: o["cropped_banner_url"].str()
            Event(
                id = Text.canonicalUrl(url),
                title = title.trim(),
                description = Text.htmlToText(o["description_short"].str() ?: o["description"].str()).let { d -> if (type.isNotBlank()) "$type. $d" else d },
                startMs = Dates.parse(o["start_date"].str())?.ms,
                endMs = Dates.parse(o["end_date"].str())?.ms,
                venueName = if (online) "Online" else venue,
                address = listOfNotNull(o["venue_address"].str(), o["venue_city"].str()).joinToString(", ").ifBlank { null },
                isOnline = online,
                organiser = o["chapter"]["title"].str() ?: organiser,
                url = url,
                registerUrl = url,
                imageUrl = pic,
                registration = RegStatus.OPEN,
            )
        }
    }
}
