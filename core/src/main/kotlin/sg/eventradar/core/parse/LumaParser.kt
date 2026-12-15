package sg.eventradar.core.parse

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import sg.eventradar.core.Dates
import sg.eventradar.core.Event
import sg.eventradar.core.RegStatus
import sg.eventradar.core.Text
import sg.eventradar.core.arr
import sg.eventradar.core.bool
import sg.eventradar.core.dbl
import sg.eventradar.core.get
import sg.eventradar.core.int
import sg.eventradar.core.names
import sg.eventradar.core.obj
import sg.eventradar.core.str
import sg.eventradar.core.walk

/**
 * Luma's public JSON API (the one luma.com itself uses):
 *  - https://api.lu.ma/url?url=<slug>                       resolve a city or calendar slug to its id
 *  - https://api.lu.ma/discover/get-paginated-events?discover_place_api_id=discplace-..
 *  - https://api.lu.ma/calendar/get-items?calendar_api_id=cal-..&period=future
 *  - https://api.lu.ma/event/get?api_id=evt-..             full event, including the description
 */
object LumaParser {
    const val API = "https://api.lu.ma"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    data class Page(val events: List<Event>, val nextCursor: String?)

    fun resolveUrl(slug: String) = "$API/url?url=${enc(slug)}"
    fun cityUrl(placeId: String, query: String?, cursor: String?) = buildString {
        append("$API/discover/get-paginated-events?discover_place_api_id=").append(enc(placeId)).append("&pagination_limit=50")
        if (!query.isNullOrBlank()) append("&query=").append(enc(query))
        if (cursor != null) append("&pagination_cursor=").append(enc(cursor))
    }
    fun calendarUrl(calId: String, cursor: String?) = buildString {
        append("$API/calendar/get-items?calendar_api_id=").append(enc(calId)).append("&period=future&pagination_limit=50")
        if (cursor != null) append("&pagination_cursor=").append(enc(cursor))
    }
    fun eventUrl(eventId: String) = "$API/event/get?api_id=${enc(eventId)}"

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    /** Finds the first id with the given prefix (e.g. "discplace-" or "cal-") in a /url response. */
    fun findId(body: String, prefix: String): String? {
        val root = json.parseToJsonElement(body)
        // Prefer an "api_id" field; fall back to any string with the prefix.
        var found: String? = null
        root.walk { o -> if (found == null) o["api_id"].str()?.takeIf { it.startsWith(prefix) }?.let { found = it } }
        if (found != null) return found
        fun any(e: JsonElement): String? = when (e) {
            is JsonPrimitive -> e.str()?.takeIf { it.startsWith(prefix) }
            is JsonObject -> e.values.firstNotNullOfOrNull { any(it) }
            is JsonArray -> e.firstNotNullOfOrNull { any(it) }
        }
        return any(root)
    }

    /** Parses a discover or calendar page. Each entry looks like {event:{...}, calendar:{...}, hosts:[...], ticket_info:{...}}. */
    fun parsePage(body: String): Page {
        val root = json.parseToJsonElement(body)
        val entries = (root["entries"] ?: root["events"] ?: root["items"]).arr() ?: JsonArray(emptyList())
        val events = entries.mapNotNull { runCatching { parseEntry(it) }.getOrNull() }
        val more = root["has_more"].bool() ?: false
        return Page(events, if (more) root["next_cursor"].str() else null)
    }

    fun parseEntry(entry: JsonElement): Event? {
        val ev = entry["event"].obj() ?: entry.obj() ?: return null
        val name = ev["name"].str() ?: return null
        val slug = ev["url"].str() ?: return null
        val tz = ev["timezone"].str()
        val geo = ev["geo_address_info"].obj()
        val isOnline = ev["location_type"].str()?.let { it == "online" || it == "zoom" } ?: (geo == null)
        // Keep Singapore events (and online events run on Singapore time).
        val inSg = tz == "Asia/Singapore" ||
            listOf(geo["city"].str(), geo["city_state"].str(), geo["country"].str(), geo["full_address"].str())
                .any { it?.contains("Singapore", true) == true }
        if (!inSg) return null

        val start = Dates.parse(ev["start_at"].str())
        val end = Dates.parse(ev["end_at"].str())
        val ticket = (entry["ticket_info"] ?: ev["ticket_info"]).obj()
        val calendar = (entry["calendar"] ?: ev["calendar"]).obj()
        val hosts = entry["hosts"].names().ifEmpty { ev["hosts"].names() }
        val url = "https://luma.com/$slug"

        val reg = regStatus(ticket, ev)
        val isFree = ticket["is_free"].bool()
        val price = ticket["price"].obj()
        val maxPrice = ticket["max_price"].obj()
        val priceText = when {
            isFree == true -> "Free"
            price != null -> money(price) + (maxPrice?.let { if (it != price) " – " + money(it) else "" } ?: "")
            else -> null
        }

        val venueName = geo["address"].str()?.takeIf { !isOnline }
        val address = geo["full_address"].str() ?: geo["short_address"].str() ?: geo["city_state"].str()

        return Event(
            id = Text.canonicalUrl(url),
            title = name.trim(),
            description = Text.clean(entry["description"].str() ?: ev["description"].str() ?: ""),
            startMs = start?.ms,
            endMs = end?.ms,
            venueName = if (isOnline) "Online" else venueName,
            address = if (isOnline) null else address,
            isOnline = isOnline,
            organiser = calendar["name"].str() ?: hosts.firstOrNull(),
            hosts = hosts,
            url = url,
            registerUrl = url,
            imageUrl = ev["cover_url"].str(),
            isFree = isFree,
            priceText = priceText,
            registration = reg,
            spotsRemaining = ticket["spots_remaining"].int(),
            guestCount = entry["guest_count"].int() ?: ev["guest_count"].int(),
            lumaCalendarId = ev["calendar_api_id"].str() ?: calendar["api_id"].str(),
            lumaEventId = ev["api_id"].str(),
        )
    }

    private fun regStatus(ticket: JsonObject?, ev: JsonObject?): RegStatus {
        var reg = RegStatus.OPEN
        if (ticket != null) {
            reg = when {
                ticket["is_sold_out"].bool() == true -> RegStatus.SOLD_OUT
                ticket["spots_remaining"].int() == 0 -> RegStatus.SOLD_OUT
                ticket["is_near_capacity"].bool() == true -> RegStatus.NEAR_CAPACITY
                ticket["require_approval"].bool() == true -> RegStatus.APPROVAL_REQUIRED
                else -> RegStatus.OPEN
            }
        }
        if (ev["waitlist_status"].str() == "enabled" && reg == RegStatus.SOLD_OUT) reg = RegStatus.WAITLIST
        if (ev["registration_closed"].bool() == true || ev["is_registration_closed"].bool() == true) reg = RegStatus.CLOSED
        if (ev["status"].str()?.contains("cancel", true) == true) reg = RegStatus.CANCELLED
        return reg
    }

    /** Booking status from an /event/get response, or null when the response doesn't say. */
    fun parseAvailability(body: String): Pair<RegStatus, Int?>? {
        val root = json.parseToJsonElement(body)
        val ev = root["event"].obj() ?: root.obj()
        val ticket = (root["ticket_info"] ?: ev["ticket_info"]).obj() ?: return null
        return regStatus(ticket, ev) to ticket["spots_remaining"].int()
    }

    private fun money(o: JsonObject): String {
        val cents = o["cents"].dbl() ?: return ""
        val cur = o["currency"].str()?.uppercase() ?: "SGD"
        val amount = cents / 100.0
        val num = if (amount % 1.0 == 0.0) amount.toLong().toString() else "%.2f".format(amount)
        return if (cur == "SGD") "S$$num" else "$cur $num"
    }

    /** Reads the full description out of an /event/get response (ProseMirror JSON in description_mirror). */
    fun parseDescription(body: String): String? {
        val root = json.parseToJsonElement(body)
        val mirror = root["description_mirror"] ?: root["event"]["description_mirror"]
        if (mirror != null) {
            val sb = StringBuilder()
            mirrorText(mirror, sb)
            val text = Text.clean(sb.toString())
            if (text.isNotBlank()) return text
        }
        return (root["description"] ?: root["event"]["description"]).str()?.let { Text.htmlToText(it) }
    }

    private val blockTypes = setOf("paragraph", "heading", "list_item", "listItem", "blockquote", "code_block", "horizontal_rule")

    private fun mirrorText(node: JsonElement, sb: StringBuilder) {
        when (node) {
            is JsonObject -> {
                val type = node["type"].str()
                if (type == "hard_break" || type == "hardBreak") sb.append('\n')
                if (type == "list_item" || type == "listItem") sb.append("• ")
                node["text"].str()?.let { sb.append(it) }
                node["content"]?.let { mirrorText(it, sb) }
                if (type in blockTypes) sb.append("\n\n")
            }
            is JsonArray -> node.forEach { mirrorText(it, sb) }
            else -> {}
        }
    }
}
