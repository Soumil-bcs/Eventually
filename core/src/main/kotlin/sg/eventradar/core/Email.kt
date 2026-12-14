package sg.eventradar.core

import org.jsoup.Jsoup
import java.net.URI
import java.net.URLDecoder

/** One email (or shared text). Only the parts needed to find an event. */
data class EmailMessage(
    val id: String,
    val from: String,
    val subject: String,
    val text: String,
    val html: String? = null,
    val receivedMs: Long = System.currentTimeMillis(),
)

object EmailExtractor {
    private val opt = RegexOption.IGNORE_CASE

    /** Links that point straight at an event page on a site we can read. */
    private val eventLink = Regex(
        """https?://(www\.)?(luma\.com|lu\.ma)/(?!(discover|signin|home|calendar|user|settings|create|explore|pricing)\b)[A-Za-z0-9_-]{4,}/?$""" +
            """|https?://(www\.)?eventbrite\.[a-z.]+/e/[^?#]+""" +
            """|https?://(www\.)?meetup\.com/[^/]+/events/\d+""" +
            """|https?://([a-z0-9-]+\.)?peatix\.com/event/\d+""" +
            """|https?://gdg\.community\.dev/events/details/[^?#]+""" +
            """|https?://(www\.)?(ntu|nus|smu)\.edu\.sg/.*events?/[^?#]+""",
        opt,
    )
    private val registerLink = Regex("regist|rsvp|sign[- ]?up|forms\\.(gle|office)|docs\\.google\\.com/forms|apply|ticket|tinyurl|bit\\.ly", opt)
    private val junkLink = Regex("unsubscribe|preferences|privacy|mailto:|facebook\\.com|instagram\\.com|twitter\\.com|x\\.com/|linkedin\\.com/(company|in)/|tiktok|youtube|apps\\.apple|play\\.google|\\.(png|jpe?g|gif)$", opt)
    private val eventWords = Regex(
        "\\b(event|workshop|talk|seminar|webinar|career fair|job fair|hackathon|competition|networking|meetup|conference|summit|info(rmation)? session|" +
            "masterclass|bootcamp|panel|fireside|open house|recruitment|internship|register|registration|rsvp|sign up)\\b", opt,
    )

    /** Undoes link wrappers added by Outlook Safe Links, Google and mail trackers. */
    fun unwrap(url: String): String {
        val u = runCatching { URI(url) }.getOrNull() ?: return url
        val host = u.host?.lowercase() ?: return url
        val q = u.rawQuery ?: return url
        val params = q.split('&').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        val inner = when {
            host.endsWith("safelinks.protection.outlook.com") -> params["url"]
            host == "www.google.com" || host == "google.com" -> params["q"] ?: params["url"]
            else -> params["url"] ?: params["u"] ?: params["redirect"] ?: params["target"]
        } ?: return url
        val decoded = runCatching { URLDecoder.decode(inner, "UTF-8") }.getOrDefault(inner)
        return if (decoded.startsWith("http")) unwrap(decoded) else url
    }

    fun allLinks(m: EmailMessage): List<String> {
        val out = mutableListOf<String>()
        m.html?.let { html -> Jsoup.parse(html).select("a[href]").forEach { out += it.attr("href") } }
        Regex("""https?://[^\s<>"')\]]+""").findAll(m.text).forEach { out += it.value.trimEnd('.', ',', ';') }
        return out.map { unwrap(it.trim()) }.filter { it.startsWith("http") && !junkLink.containsMatchIn(it) }.distinct()
    }

    fun eventLinks(m: EmailMessage): List<String> =
        allLinks(m).map { it.substringBefore('#') }.filter { eventLink.containsMatchIn(it.substringBefore('?')) }
            .distinctBy { Text.canonicalUrl(it) }.take(5)

    /** Registration state stated in free text, e.g. "Registration for Hack&Roll 2027 is now OPEN!". */
    fun registrationIn(text: String): RegStatus = when {
        Regex("(registration|applications?|sign[- ]?ups?)\\b[^.!\\n]{0,40}\\b(is |are )?(now )?(open|live)\\b|now open for (registration|applications?)", opt).containsMatchIn(text) -> RegStatus.OPEN
        Regex("(will open|opening) soon|coming soon|save the date|stay tuned", opt).containsMatchIn(text) -> RegStatus.NOT_YET_OPEN
        Regex("(registration|applications?) (has |have |is |are )?(now )?closed", opt).containsMatchIn(text) -> RegStatus.CLOSED
        else -> RegStatus.UNKNOWN
    }

    fun plainText(m: EmailMessage): String = m.text.ifBlank { Text.htmlToText(m.html) }

    private val subjectPrefix = Regex("^((re|fw|fwd|aw)\\s*:\\s*|\\[[^]]{1,30}]\\s*)+", opt)

    /**
     * An event read from the email text itself, for emails with no link to a known event site
     * (e.g. an NTU mailing-list email). Needs event wording and a future date.
     */
    fun fallbackEvent(m: EmailMessage, now: Long): Event? {
        val body = plainText(m)
        val subject = m.subject.replace(subjectPrefix, "").trim()
        if (subject.isBlank() || !eventWords.containsMatchIn("$subject\n$body")) return null
        // A post that is only a link (e.g. "https://hacknroll.org 👀") is not an event title.
        val words = subject.replace(Regex("https?://\\S+"), " ").split(Regex("\\s+")).count { w -> w.count(Char::isLetter) >= 2 }
        if (words < 2) return null
        val start = Dates.findInText("$subject\n$body", now) ?: return null
        val links = allLinks(m)
        val register = links.firstOrNull { registerLink.containsMatchIn(it) } ?: links.firstOrNull()
        val venue = Regex("(?im)^\\s*(?:venue|location|where|place)\\s*[:：]\\s*(.{3,100})$").find(body)?.groupValues?.get(1)?.trim()
        val online = venue?.let { Regex("zoom|teams|online|webex|virtual", opt).containsMatchIn(it) } ?: false
        return Event(
            id = "email:" + Text.normTitle(subject).take(60).replace(' ', '-') + ":" + (start.ms / 86_400_000L),
            title = subject,
            description = body.take(8000),
            startMs = start.ms, allDay = start.allDay,
            venueName = if (online) "Online" else venue, isOnline = online,
            organiser = m.from.substringBefore('<').trim().trim('"').ifBlank { null },
            url = register ?: "",
            registerUrl = register,
            registration = registrationIn("$subject\n$body"),
            detailsFetched = true,
        )
    }
}
