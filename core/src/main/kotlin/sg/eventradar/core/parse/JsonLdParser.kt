package sg.eventradar.core.parse

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.nodes.Document
import sg.eventradar.core.Dates
import sg.eventradar.core.Event
import sg.eventradar.core.RegStatus
import sg.eventradar.core.Text
import sg.eventradar.core.arr
import sg.eventradar.core.dbl
import sg.eventradar.core.get
import sg.eventradar.core.names
import sg.eventradar.core.obj
import sg.eventradar.core.str

/**
 * Reads schema.org Event data embedded as JSON-LD. Eventbrite, Meetup, Luma, Peatix and many
 * university and government sites publish this for search engines, so it is the most reliable
 * way to read an event page without a site-specific scraper.
 */
object JsonLdParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(doc: Document, pageUrl: String): List<Event> =
        doc.select("script[type=application/ld+json]").flatMap { script ->
            val body = script.data().trim()
            val root = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return@flatMap emptyList()
            collectEvents(root).mapNotNull { runCatching { toEvent(it, pageUrl) }.getOrNull() }
        }.distinctBy { it.id }

    private fun isEvent(o: JsonObject): Boolean {
        val t = o["@type"]
        val types = when (t) {
            is JsonPrimitive -> listOfNotNull(t.str())
            is JsonArray -> t.mapNotNull { it.str() }
            else -> emptyList()
        }
        return types.any { it.endsWith("Event") || it == "Hackathon" || it == "Course" && o["startDate"] != null }
    }

    private fun collectEvents(e: JsonElement): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        fun go(x: JsonElement?) {
            when (x) {
                is JsonArray -> x.forEach { go(it) }
                is JsonObject -> {
                    if (isEvent(x)) out += x
                    else {
                        go(x["@graph"])
                        go(x["itemListElement"])
                        go(x["item"])
                        go(x["subEvent"])
                        go(x["event"])
                        go(x["events"])
                    }
                }
                else -> {}
            }
        }
        go(e)
        return out
    }

    fun toEvent(o: JsonObject, pageUrl: String): Event? {
        val name = Text.htmlToText(o["name"].str() ?: return null)
        val url = o["url"].str()?.let { Text.absolute(pageUrl, it) } ?: pageUrl
        val start = Dates.parse(o["startDate"].str())
        val end = Dates.parse(o["endDate"].str())

        val locations = when (val l = o["location"]) { is JsonArray -> l.toList(); null -> emptyList(); else -> listOf(l) }
        val place = locations.firstOrNull { it["@type"].str() != "VirtualLocation" }
        val mode = o["eventAttendanceMode"].str() ?: ""
        val isOnline = mode.contains("Online") || (place == null && locations.isNotEmpty())
        val address = when (val a = place["address"]) {
            is JsonPrimitive -> a.str()
            is JsonObject -> listOfNotNull(a["streetAddress"].str(), a["addressLocality"].str(), a["postalCode"].str())
                .distinct().joinToString(", ").ifBlank { null }
            else -> null
        }

        val offers = when (val of = o["offers"]) { is JsonArray -> of.mapNotNull { it.obj() }; is JsonObject -> listOf(of); else -> emptyList() }
        val prices = offers.mapNotNull { it["price"].dbl() ?: it["lowPrice"].dbl() ?: it["price"].str()?.toDoubleOrNull() }
        val currency = offers.firstNotNullOfOrNull { it["priceCurrency"].str() } ?: "SGD"
        val isFree = o["isAccessibleForFree"].str()?.toBooleanStrictOrNull()
            ?: if (prices.isNotEmpty()) prices.all { it == 0.0 } else null
        val priceText = when {
            isFree == true -> "Free"
            prices.isNotEmpty() -> {
                val lo = prices.min(); val hi = prices.max()
                val c = if (currency == "SGD") "S$" else "$currency "
                if (lo == hi) "$c${fmt(lo)}" else "$c${fmt(lo)} – $c${fmt(hi)}"
            }
            else -> null
        }
        val availability = offers.mapNotNull { it["availability"].str() }
        val status = o["eventStatus"].str() ?: ""
        val reg = when {
            status.contains("Cancelled") -> RegStatus.CANCELLED
            availability.any { it.contains("InStock") || it.contains("LimitedAvailability") || it.contains("PreOrder") } -> RegStatus.OPEN
            availability.isNotEmpty() && availability.all { it.contains("SoldOut") } -> RegStatus.SOLD_OUT
            else -> RegStatus.UNKNOWN
        }
        val deadline = offers.firstNotNullOfOrNull { Dates.parse(it["validThrough"].str())?.ms }
        val image = when (val i = o["image"]) {
            is JsonPrimitive -> i.str()
            is JsonArray -> i.firstOrNull()?.let { it.str() ?: it["url"].str() }
            is JsonObject -> i["url"].str()
            else -> null
        }
        val organisers = o["organizer"].names()
        val performers = o["performer"].names()

        return Event(
            id = Text.canonicalUrl(url),
            title = name,
            description = Text.htmlToText(o["description"].str()),
            startMs = start?.ms,
            endMs = end?.ms,
            allDay = start?.allDay ?: false,
            venueName = if (isOnline) "Online" else place["name"].str(),
            address = address,
            isOnline = isOnline,
            organiser = organisers.firstOrNull(),
            hosts = (organisers + performers).distinct(),
            url = url,
            registerUrl = offers.firstNotNullOfOrNull { it["url"].str() } ?: url,
            imageUrl = image,
            isFree = isFree,
            priceText = priceText,
            registration = reg,
            regDeadlineMs = deadline,
            detailsFetched = o["description"].str() != null,
        )
    }

    private fun fmt(d: Double) = if (d % 1.0 == 0.0) d.toLong().toString() else "%.2f".format(d)
}
