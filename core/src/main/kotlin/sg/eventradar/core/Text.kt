package sg.eventradar.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import org.jsoup.Jsoup
import java.net.URI
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

val SGT: ZoneId = ZoneId.of("Asia/Singapore")

/** A parsed date: epoch millis plus whether only the day was known. */
data class When(val ms: Long, val allDay: Boolean)

object Dates {
    /** Parses the date formats seen in feeds: ISO instants/offsets, local date-times (assumed SGT) and plain dates. */
    fun parse(raw: String?, zone: ZoneId = SGT): When? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        runCatching { return When(Instant.parse(s).toEpochMilli(), false) }
        runCatching { return When(OffsetDateTime.parse(s).toInstant().toEpochMilli(), false) }
        runCatching { return When(ZonedDateTime.parse(s).toInstant().toEpochMilli(), false) }
        runCatching { return When(LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli(), false) }
        runCatching {
            val f = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm[:ss]")
            return When(LocalDateTime.parse(s, f).atZone(zone).toInstant().toEpochMilli(), false)
        }
        runCatching {
            val f = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm[:ss]Z")
            return When(OffsetDateTime.parse(s, f).toInstant().toEpochMilli(), false)
        }
        runCatching { return When(LocalDate.parse(s.take(10)).atStartOfDay(zone).toInstant().toEpochMilli(), true) }
        runCatching { // RFC 1123, used by RSS
            return When(ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli(), false)
        }
        return null
    }

    private val months = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
    )
    private const val MONTH = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private val dayMonthYear = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?\s+$MONTH,?\s+(\d{4})\b""", RegexOption.IGNORE_CASE)
    private val monthDayYear = Regex("""\b$MONTH\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})\b""", RegexOption.IGNORE_CASE)
    // "16th-17th Jan 2027", "Sat 16 – Sun 17 January 2027"
    private val sameMonthRange = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?\s*(?:-|–|—|to|&)\s*(?:[A-Za-z]{3,9},?\s+)?(\d{1,2})(?:st|nd|rd|th)?\s+$MONTH,?\s+(\d{4})\b""", RegexOption.IGNORE_CASE)
    // "27 Feb – 7 Mar 2027"
    private val crossMonthRange = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?\s+$MONTH\s*(?:-|–|—|to)\s*(?:[A-Za-z]{3,9},?\s+)?(\d{1,2})(?:st|nd|rd|th)?\s+$MONTH,?\s+(\d{4})\b""", RegexOption.IGNORE_CASE)
    private val time = Regex("""\b(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm)\b|\b([01]?\d|2[0-3]):([0-5]\d)\s*(?:hrs?|h)?\b""", RegexOption.IGNORE_CASE)

    /**
     * Finds the first date in free text that is not in the past, e.g. "Wed, 15 January 2027, 6.30pm".
     * Used for pages that have no structured data.
     */
    fun findInText(text: String, now: Long, zone: ZoneId = SGT): When? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        data class Hit(val date: LocalDate, val end: Int)
        val hits = mutableListOf<Hit>()
        for (m in sameMonthRange.findAll(text)) {
            val mon = months[m.groupValues[3].take(3).lowercase()] ?: continue
            runCatching { hits += Hit(LocalDate.of(m.groupValues[4].toInt(), mon, m.groupValues[1].toInt()), m.range.first + 1) }
        }
        for (m in crossMonthRange.findAll(text)) {
            val mon = months[m.groupValues[2].take(3).lowercase()] ?: continue
            val y = m.groupValues[5].toInt()
            val mon2 = months[m.groupValues[4].take(3).lowercase()] ?: continue
            runCatching { hits += Hit(LocalDate.of(if (mon > mon2) y - 1 else y, mon, m.groupValues[1].toInt()), m.range.first + 1) }
        }
        for (m in dayMonthYear.findAll(text)) {
            val mon = months[m.groupValues[2].take(3).lowercase()] ?: continue
            runCatching { hits += Hit(LocalDate.of(m.groupValues[3].toInt(), mon, m.groupValues[1].toInt()), m.range.last) }
        }
        for (m in monthDayYear.findAll(text)) {
            val mon = months[m.groupValues[1].take(3).lowercase()] ?: continue
            runCatching { hits += Hit(LocalDate.of(m.groupValues[3].toInt(), mon, m.groupValues[2].toInt()), m.range.last) }
        }
        val hit = hits.filter { !it.date.isBefore(today) && it.date.year <= today.year + 3 }.minByOrNull { it.end } ?: return null
        val isRangeStart = sameMonthRange.containsMatchIn(text.substring(maxOf(0, hit.end - 1)).take(60)) || crossMonthRange.containsMatchIn(text.substring(maxOf(0, hit.end - 1)).take(60))
        if (isRangeStart) return When(hit.date.atStartOfDay(zone).toInstant().toEpochMilli(), true)
        // A time within 60 characters after the date belongs to it.
        val after = text.substring(hit.end + 1, minOf(text.length, hit.end + 61))
        val t = time.find(after)?.let { parseTime(it) }
        return if (t != null) When(hit.date.atTime(t).atZone(zone).toInstant().toEpochMilli(), false)
        else When(hit.date.atStartOfDay(zone).toInstant().toEpochMilli(), true)
    }

    /** End date of a range like "16th-17th Jan 2027" (end of that day), if the text has one. */
    fun findRangeEnd(text: String, now: Long, zone: ZoneId = SGT): Long? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        sameMonthRange.find(text)?.let { m ->
            val mon = months[m.groupValues[3].take(3).lowercase()] ?: return@let
            val d = runCatching { LocalDate.of(m.groupValues[4].toInt(), mon, m.groupValues[2].toInt()) }.getOrNull() ?: return@let
            if (!d.isBefore(today)) return d.atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
        }
        crossMonthRange.find(text)?.let { m ->
            val mon = months[m.groupValues[4].take(3).lowercase()] ?: return@let
            val d = runCatching { LocalDate.of(m.groupValues[5].toInt(), mon, m.groupValues[3].toInt()) }.getOrNull() ?: return@let
            if (!d.isBefore(today)) return d.atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
        }
        return null
    }

    private fun parseTime(m: MatchResult): LocalTime? = runCatching {
        if (m.groupValues[3].isNotEmpty()) {
            var h = m.groupValues[1].toInt() % 12
            if (m.groupValues[3].equals("pm", true)) h += 12
            LocalTime.of(h, m.groupValues[2].ifEmpty { "0" }.toInt())
        } else LocalTime.of(m.groupValues[4].toInt(), m.groupValues[5].toInt())
    }.getOrNull()

    fun format(ms: Long, pattern: String, zone: ZoneId = SGT): String =
        DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).format(Instant.ofEpochMilli(ms).atZone(zone))
}

object Text {
    /** HTML to readable plain text, keeping paragraph breaks. */
    fun htmlToText(html: String?): String {
        if (html.isNullOrBlank()) return ""
        if (!html.contains('<')) return clean(org.jsoup.parser.Parser.unescapeEntities(html, false))
        val doc = Jsoup.parse(html)
        doc.select("br").after("\\n")
        doc.select("p, div, li, h1, h2, h3, h4, h5, h6, tr").before("\\n\\n")
        doc.select("li").prepend("• ")
        val text = doc.text().replace("\\n", "\n")
        return clean(text)
    }

    fun clean(s: String): String =
        s.replace("\r", "")
            .lines().joinToString("\n") { it.trim().replace(Regex("[ \t ]+"), " ") }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    fun normTitle(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Canonical URL used for de-duplication: no query string tracking, no trailing slash, https, no www, lu.ma -> luma.com. */
    fun canonicalUrl(url: String): String = runCatching {
        val u = URI(url.trim())
        var host = (u.host ?: return url).lowercase().removePrefix("www.")
        if (host == "lu.ma") host = "luma.com"
        var path = (u.rawPath ?: "").trimEnd('/')
        if (host.startsWith("eventbrite.")) host = "eventbrite"
        if (host == "eventbrite") path = path.replace(Regex("^/e/.*-(\\d+)$"), "/e/$1")
        "https://$host$path"
    }.getOrDefault(url)

    fun absolute(base: String, href: String): String? = runCatching { URI(base).resolve(href.trim()).toString() }.getOrNull()
}

/** Small helpers for walking loosely-typed JSON. */
internal fun JsonElement?.obj(): JsonObject? = this as? JsonObject
internal fun JsonElement?.arr(): JsonArray? = this as? JsonArray
internal fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf { it.isNotBlank() }
internal fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull
internal fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.intOrNull
internal fun JsonElement?.dbl(): Double? = (this as? JsonPrimitive)?.doubleOrNull
internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)

/** Visits every JSON object in the tree. */
internal fun JsonElement.walk(visit: (JsonObject) -> Unit) {
    when (this) {
        is JsonObject -> { visit(this); values.forEach { it.walk(visit) } }
        is JsonArray -> forEach { it.walk(visit) }
        else -> {}
    }
}

/** Accepts a string, an array of strings, or objects with a name field. */
internal fun JsonElement?.names(): List<String> = when (this) {
    null, is JsonNull -> emptyList()
    is JsonPrimitive -> listOfNotNull(str())
    is JsonArray -> flatMap { it.names() }
    is JsonObject -> listOfNotNull(this["name"].str())
}
