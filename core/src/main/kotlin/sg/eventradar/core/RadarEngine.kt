package sg.eventradar.core

import sg.eventradar.core.parse.BevyParser
import sg.eventradar.core.parse.EventbriteParser
import sg.eventradar.core.parse.HtmlListingParser
import sg.eventradar.core.parse.IcsParser
import sg.eventradar.core.parse.LumaParser
import sg.eventradar.core.parse.MeetupParser
import sg.eventradar.core.parse.RssParser
import sg.eventradar.core.parse.TelegramParser
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Fetches every due source, merges what it finds into the known events, and reports which events
 * were seen for the first time. Runs on the phone, so it needs no server and no paid API.
 */
class RadarEngine(
    private val http: Http,
    private val threads: Int = 6,
    private val log: (String) -> Unit = {},
) {
    data class RunResult(
        val state: EngineState, val newEvents: List<Event>, val errors: Map<String, String>,
        val touchedIds: List<String> = emptyList(),
        /** Known events whose registration just opened (was "not open yet"). */
        val registrationOpened: List<Event> = emptyList(),
        /** Known events whose booking status changed in this run, with the status they had before. */
        val registrationChanged: List<Pair<RegStatus, Event>> = emptyList(),
    )

    @Volatile private var thriftNow = 1

    private class SourceOutput(
        val source: SourceConfig,
        val events: List<Event> = emptyList(),
        val error: String? = null,
        val placeId: String? = null,
        val calendarSlug: Pair<String, String>? = null,
        val fetchedCalendars: List<String> = emptyList(),
        val checkedLinks: List<String> = emptyList(),
    )

    companion object {
        const val FOLLOW_MIN_SCORE = 30
        const val MAX_FOLLOWED_CALENDARS = 400
        const val CALENDARS_PER_RUN = 15
        const val CALENDAR_REFETCH_MS = 60 * 60_000L
        const val DETAILS_PER_SOURCE = 15
        const val LUMA_DETAILS_PER_RUN = 40
        /** Saved and good upcoming events get their booking status re-read this often. */
        const val AVAILABILITY_RECHECK_MS = 3 * 3600_000L
        const val AVAILABILITY_PER_RUN = 20
        private const val DAY = 24 * 3600_000L
    }

    /**
     * @param force fetch every source even if it ran recently.
     * @param keepIds events never pruned (saved by the user).
     */
    fun run(
        prev: EngineState,
        sources: List<SourceConfig>,
        now: Long = System.currentTimeMillis(),
        force: Boolean = false,
        keepIds: Set<String> = emptySet(),
        /** Scales every source's interval and the extra page reads (higher = less data and battery). */
        thrift: Int = 1,
    ): RunResult {
        thriftNow = thrift.coerceIn(1, 8)
        val due = sources.filter { it.enabled && (force || now - (prev.statuses[it.id]?.lastRunMs ?: 0) >= it.everyMinutes * thrift * 60_000L - 60_000L) }
        log("Running ${due.size} of ${sources.size} sources")
        val pool = Executors.newFixedThreadPool(threads)
        val outputs = try {
            pool.invokeAll(due.map { s -> Callable { runCatching { fetchSource(s, prev, now) }.getOrElse { SourceOutput(s, error = it.message ?: it.javaClass.simpleName) } } }, 4, TimeUnit.MINUTES)
                .mapIndexed { i, f -> runCatching { f.get() }.getOrElse { SourceOutput(due[i], error = "Timed out") } }
        } finally { pool.shutdownNow() }

        val events = prev.events.toMutableMap()
        val newIds = linkedSetOf<String>()
        val statuses = prev.statuses.toMutableMap()
        val placeIds = prev.lumaPlaceIds.toMutableMap()
        val calSlugs = prev.lumaCalendarSlugs.toMutableMap()
        val calFetched = prev.calendarLastFetchMs.toMutableMap()
        val checked = prev.checkedLinks.toMutableMap()
        val errors = mutableMapOf<String, String>()

        for (out in outputs) {
            val s = out.source
            out.placeId?.let { placeIds[s.url] = it }
            out.calendarSlug?.let { calSlugs[it.first] = it.second }
            out.fetchedCalendars.forEach { calFetched[it] = now }
            out.checkedLinks.forEach { checked[it] = now }
            var count = 0
            for (raw in out.events) {
                if (isOver(raw, now)) continue
                val id = merge(events, raw, s, now)
                if (id != null) { count++; if (id.second) newIds += id.first }
            }
            if (out.error != null) errors[s.id] = out.error
            val old = statuses[s.id] ?: SourceStatus(s.id)
            statuses[s.id] = old.copy(
                lastRunMs = now,
                lastOkMs = if (out.error == null || count > 0) now else old.lastOkMs,
                lastCount = if (out.error == null || count > 0) count else old.lastCount,
                lastError = out.error,
            )
        }

        // Fill in full descriptions for new Luma events (the listing API leaves them out), and re-read the
        // booking status of saved and good upcoming events so full events stop being recommended.
        val needDetails = events.values.filter { it.lumaEventId != null && !it.detailsFetched && it.description.isBlank() }
            .sortedByDescending { if (it.id in newIds) 1 else 0 }.take(LUMA_DETAILS_PER_RUN / thrift.coerceAtLeast(1))
        val recheck = events.values.filter { e ->
            e.lumaEventId != null && e !in needDetails && !isOver(e, now) &&
                (e.id in keepIds || e.score >= CareerScorer.GOOD) &&
                (e.startMs ?: Long.MAX_VALUE) - now < 45 * DAY &&
                now - e.availabilityCheckedMs >= AVAILABILITY_RECHECK_MS * thrift
        }.sortedWith(compareByDescending<Event> { it.id in keepIds }.thenBy { it.startMs ?: Long.MAX_VALUE }).take(AVAILABILITY_PER_RUN / thrift.coerceAtLeast(1))
        val toRead = needDetails + recheck
        if (toRead.isNotEmpty()) {
            val pool2 = Executors.newFixedThreadPool(threads)
            try {
                val results = pool2.invokeAll(toRead.map { e ->
                    Callable { e.id to runCatching { http.get(LumaParser.eventUrl(e.lumaEventId!!)) }.getOrNull() }
                }, 2, TimeUnit.MINUTES)
                for (f in results) {
                    val (id, body) = runCatching { f.get() }.getOrNull() ?: continue
                    if (body == null) continue
                    val desc = runCatching { LumaParser.parseDescription(body) }.getOrNull()
                    val seats = runCatching { LumaParser.parseAvailability(body) }.getOrNull()
                    events[id]?.let {
                        events[id] = it.copy(
                            description = desc ?: it.description, detailsFetched = true,
                            registration = seats?.first ?: it.registration,
                            spotsRemaining = seats?.second ?: it.spotsRemaining,
                            availabilityCheckedMs = now,
                        )
                    }
                }
            } finally { pool2.shutdownNow() }
        }

        // Re-score everything touched, then follow organisers of career-relevant Luma events.
        for ((id, e) in events) events[id] = CareerScorer.score(Availability.refine(e))
        val followed = prev.followedCalendars.toMutableMap()
        events.values.filter { it.lumaCalendarId != null && it.score >= FOLLOW_MIN_SCORE }
            .sortedByDescending { it.score }
            .forEach { e -> if (followed.size < MAX_FOLLOWED_CALENDARS && e.lumaCalendarId !in followed) followed[e.lumaCalendarId!!] = e.organiser ?: "Luma organiser" }

        // Prune events that are over, unless saved.
        val pruned = events.filterValues { e -> e.id in keepIds || !isOver(e, now - 2 * DAY) && !(e.startMs == null && now - e.lastSeenMs > 14 * DAY) }
        val newEvents = newIds.mapNotNull { pruned[it] }
        val opened = pruned.values.filter { e -> prev.events[e.id]?.registration == RegStatus.NOT_YET_OPEN && e.registration == RegStatus.OPEN }
        val changed = pruned.values.mapNotNull { e -> prev.events[e.id]?.registration?.takeIf { it != e.registration }?.let { it to e } }

        val state = EngineState(
            events = pruned,
            statuses = statuses,
            lumaPlaceIds = placeIds,
            lumaCalendarSlugs = calSlugs,
            followedCalendars = followed,
            calendarLastFetchMs = calFetched.filterKeys { it in followed || it in calSlugs.values },
            checkedLinks = checked.filterValues { now - it < 7 * DAY },
            lastRunMs = now,
        )
        log("Done: ${pruned.size} events, ${newEvents.size} new, ${errors.size} errors")
        return RunResult(state, newEvents, errors, registrationOpened = opened, registrationChanged = changed)
    }

    /**
     * Adds events found in emails. An email linking to a known event only adds a source to it (no new alert);
     * a link to a new event is fetched and read; otherwise the email text itself is read.
     */
    fun ingestEmails(prev: EngineState, emails: List<EmailMessage>, sourceName: String = "Email", now: Long = System.currentTimeMillis()): RunResult {
        val events = prev.events.toMutableMap()
        val newIds = linkedSetOf<String>()
        val touched = linkedSetOf<String>()
        val src = SourceConfig("email", sourceName, SourceKind.HTML_LISTING)
        for (m in emails) {
            val found = mutableListOf<Event>()
            for (link in EmailExtractor.eventLinks(m)) {
                val known = events[Text.canonicalUrl(link)]
                if (known != null) { found += known; continue }
                val html = runCatching { http.get(link) }.getOrNull() ?: continue
                val e = when {
                    link.contains("meetup.com") -> MeetupParser.parse(html, link).firstOrNull()
                    link.contains("eventbrite.") -> EventbriteParser.parse(html, link).firstOrNull()
                    else -> HtmlListingParser.detail(html, link, now)
                }
                if (e != null) found += e
            }
            if (found.isEmpty()) EmailExtractor.fallbackEvent(m, now)?.let { found += it }
            for (raw in found) {
                if (isOver(raw, now)) continue
                val withMail = raw.copy(url = raw.url.ifBlank { "email:" + m.id })
                val hitName = "$sourceName: " + (m.from.substringBefore('<').trim().trim('"').ifBlank { "email" })
                val r = merge(events, withMail, src.copy(name = hitName), now) ?: continue
                touched += r.first
                if (r.second) newIds += r.first
                events[r.first]?.let { events[r.first] = CareerScorer.score(it) }
            }
        }
        val state = prev.copy(events = events)
        return RunResult(state, newIds.mapNotNull { events[it] }, emptyMap(), touched.toList())
    }

    private fun isOver(e: Event, now: Long): Boolean {
        val end = e.endMs ?: e.startMs?.let { it + if (e.allDay) DAY else 3 * 3600_000L } ?: return false
        return end < now
    }

    /** Merges [raw] into [events]. Returns (id, isNew), or null if dropped. */
    private fun merge(events: MutableMap<String, Event>, raw: Event, s: SourceConfig, now: Long): Pair<String, Boolean>? {
        if (raw.title.isBlank()) return null
        val hit = SourceHit(s.id, s.name, raw.url, now)
        val existing = events[raw.id] ?: findDuplicate(events.values, raw)
        if (existing == null) {
            events[raw.id] = raw.copy(sources = listOf(hit), firstSeenMs = now, lastSeenMs = now)
            return raw.id to true
        }
        events[existing.id] = combine(existing, raw, hit, now)
        return existing.id to false
    }

    private fun combine(a: Event, b: Event, hit: SourceHit, now: Long): Event = a.copy(
        title = a.title.ifBlank { b.title },
        description = if (b.description.length > a.description.length) b.description else a.description,
        startMs = a.startMs ?: b.startMs,
        endMs = a.endMs ?: b.endMs,
        allDay = if (a.startMs != null) a.allDay else b.allDay,
        venueName = a.venueName ?: b.venueName,
        address = a.address ?: b.address,
        organiser = a.organiser ?: b.organiser,
        hosts = (a.hosts + b.hosts).distinct(),
        registerUrl = a.registerUrl ?: b.registerUrl,
        imageUrl = a.imageUrl ?: b.imageUrl,
        isFree = b.isFree ?: a.isFree,
        priceText = b.priceText ?: a.priceText,
        registration = when {
            b.registration != RegStatus.UNKNOWN && sameSource(a, hit) -> b.registration
            a.registration == RegStatus.UNKNOWN -> b.registration
            a.registration == RegStatus.NOT_YET_OPEN && b.registration == RegStatus.OPEN -> RegStatus.OPEN
            else -> a.registration
        },
        spotsRemaining = b.spotsRemaining ?: a.spotsRemaining,
        guestCount = maxOf(a.guestCount ?: 0, b.guestCount ?: 0).takeIf { it > 0 },
        regDeadlineMs = a.regDeadlineMs ?: b.regDeadlineMs,
        sources = if (a.sources.any { it.sourceId == hit.sourceId && it.url == hit.url }) a.sources else a.sources + hit,
        lastSeenMs = now,
        lumaCalendarId = a.lumaCalendarId ?: b.lumaCalendarId,
        lumaEventId = a.lumaEventId ?: b.lumaEventId,
        detailsFetched = a.detailsFetched || b.detailsFetched,
    )

    private fun sameSource(a: Event, hit: SourceHit) = a.sources.firstOrNull()?.sourceId == hit.sourceId

    /** Same event listed on two sites: same day and very similar title. */
    private fun findDuplicate(all: Collection<Event>, e: Event): Event? {
        val day = e.startMs?.let { it / DAY } ?: return null
        val words = Text.normTitle(e.title).split(' ').filter { it.length > 1 }.toSet()
        if (words.isEmpty()) return null
        return all.firstOrNull { o ->
            val od = o.startMs?.let { it / DAY } ?: return@firstOrNull false
            if (kotlin.math.abs(od - day) > 0) return@firstOrNull false
            val ow = Text.normTitle(o.title).split(' ').filter { it.length > 1 }.toSet()
            val inter = (words intersect ow).size.toDouble()
            if (inter / (words union ow).size >= 0.7) return@firstOrNull true
            // "Hack&Roll 2027" vs "Registration for Hack&Roll 2027 is now OPEN!"
            val small = if (words.size <= ow.size) words else ow
            val big = if (words.size <= ow.size) ow else words
            small.size >= 2 && small.joinToString("").length >= 8 && big.containsAll(small) &&
                small.any { it.any(Char::isDigit) || it.length >= 5 }
        }
    }

    // ---------------------------------------------------------------- fetching

    private fun fetchSource(s: SourceConfig, st: EngineState, now: Long): SourceOutput = when (s.kind) {
        SourceKind.LUMA_CITY -> lumaCity(s, st)
        SourceKind.LUMA_CALENDAR -> lumaCalendar(s, st)
        SourceKind.LUMA_FOLLOWED_CALENDARS -> lumaFollowed(s, st, now)
        SourceKind.ICS -> SourceOutput(s, IcsParser.parse(http.get(s.url)))
        SourceKind.RSS -> SourceOutput(s, RssParser.parse(http.get(s.url), now))
        SourceKind.MEETUP_SEARCH -> multi(s) { url -> MeetupParser.parse(http.get(url), url) }
        SourceKind.EVENTBRITE_SEARCH -> multi(s) { url -> EventbriteParser.parse(http.get(url), url) }
        SourceKind.HTML_LISTING -> htmlListing(s, st, now)
        SourceKind.WATCH_PAGES -> watchPages(s, now)
        SourceKind.TELEGRAM -> telegram(s, st, now)
        SourceKind.BEVY -> multi(s) { url -> BevyParser.parse(http.get(url), s.name) }
    }

    /** Reads an event page found in a link, with the parser that suits the site. */
    private fun readEventPage(link: String, now: Long): Event? {
        val html = runCatching { http.get(link) }.getOrNull() ?: return null
        return when {
            link.contains("meetup.com") -> MeetupParser.parse(html, link).firstOrNull()
            link.contains("eventbrite.") -> EventbriteParser.parse(html, link).firstOrNull()
            else -> HtmlListingParser.detail(html, link, now)
        }
    }

    private fun watchPages(s: SourceConfig, now: Long): SourceOutput {
        val events = mutableListOf<Event>()
        var lastErr: String? = null
        var ok = 0
        for (url in s.queries) {
            runCatching {
                val html = http.get(url)
                ok++
                HtmlListingParser.detail(html, url, now)?.let { events += it }
            }.onFailure { lastErr = "${java.net.URI(url).host}: ${it.message}" }
        }
        return SourceOutput(s, events, error = if (ok == 0) lastErr else lastErr?.takeIf { events.isEmpty() })
    }

    private fun fallbackReg(text: String) = EmailExtractor.registrationIn(text)

    private fun telegram(s: SourceConfig, st: EngineState, now: Long): SourceOutput {
        val posts = TelegramParser.parse(http.get(s.url), s.name)
            .filter { it.timeMs == null || now - it.timeMs < 90 * DAY }
        val events = mutableListOf<Event>()
        val checked = mutableListOf<String>()
        var fetches = 0
        for (p in posts.reversed()) { // newest first
            var found = false
            for (l in EmailExtractor.allLinks(p.message)) {
                val k = Text.canonicalUrl(l)
                st.events[k]?.let { events += it.copy(registration = fallbackReg(p.message.text)); found = true }
            }
            val links = if (found) emptyList() else EmailExtractor.eventLinks(p.message)
            for (link in links) {
                val key = Text.canonicalUrl(link)
                if (key in st.events) { st.events[key]?.let { events += it }; found = true; continue }
                if (key in st.checkedLinks || fetches >= DETAILS_PER_SOURCE) continue
                fetches++
                val e = readEventPage(link, now)
                if (e != null) { events += e; found = true } else checked += key
            }
            if (!found) EmailExtractor.fallbackEvent(p.message, now)?.let { events += it.copy(id = Text.canonicalUrl(p.url), url = p.url, registerUrl = it.registerUrl ?: p.url) }
        }
        return SourceOutput(s, events, checkedLinks = checked)
    }

    /** Fetches the main URL and each extra URL in queries; fails only if all fail. */
    private fun multi(s: SourceConfig, fetch: (String) -> List<Event>): SourceOutput {
        val urls = listOf(s.url) + s.queries
        val events = mutableListOf<Event>()
        var lastErr: String? = null
        var ok = 0
        for (u in urls) runCatching { events += fetch(u); ok++ }.onFailure { lastErr = it.message }
        return SourceOutput(s, events, error = if (ok == 0) lastErr else null)
    }

    private fun lumaPages(firstUrl: (String?) -> String, maxPages: Int): List<Event> {
        val out = mutableListOf<Event>()
        var cursor: String? = null
        repeat(maxPages) {
            val page = LumaParser.parsePage(http.get(firstUrl(cursor)))
            out += page.events
            cursor = page.nextCursor ?: return out
        }
        return out
    }

    private fun lumaCity(s: SourceConfig, st: EngineState): SourceOutput {
        val placeId = st.lumaPlaceIds[s.url]
            ?: LumaParser.findId(http.get(LumaParser.resolveUrl(s.url)), "discplace-")
            ?: return SourceOutput(s, error = "Could not find Luma city '${s.url}'")
        val events = mutableListOf<Event>()
        events += lumaPages({ c -> LumaParser.cityUrl(placeId, null, c) }, 8)
        var lastErr: String? = null
        for (q in s.queries) runCatching { events += lumaPages({ c -> LumaParser.cityUrl(placeId, q, c) }, 2) }.onFailure { lastErr = it.message }
        return SourceOutput(s, events, error = if (events.isEmpty()) lastErr else null, placeId = placeId)
    }

    private fun lumaCalendar(s: SourceConfig, st: EngineState): SourceOutput {
        val calId = if (s.url.startsWith("cal-")) s.url else st.lumaCalendarSlugs[s.url]
            ?: LumaParser.findId(http.get(LumaParser.resolveUrl(s.url)), "cal-")
            ?: return SourceOutput(s, error = "Could not find Luma calendar '${s.url}'")
        val events = lumaPages({ c -> LumaParser.calendarUrl(calId, c) }, 3)
        return SourceOutput(s, events, calendarSlug = s.url to calId, fetchedCalendars = listOf(calId))
    }

    private fun lumaFollowed(s: SourceConfig, st: EngineState, now: Long): SourceOutput {
        val due = st.followedCalendars.keys
            .filter { now - (st.calendarLastFetchMs[it] ?: 0) >= CALENDAR_REFETCH_MS * thriftNow }
            .sortedBy { st.calendarLastFetchMs[it] ?: 0 }
            .take(CALENDARS_PER_RUN / thriftNow)
        val events = mutableListOf<Event>()
        val fetched = mutableListOf<String>()
        var lastErr: String? = null
        for (cal in due) {
            runCatching { events += lumaPages({ c -> LumaParser.calendarUrl(cal, c) }, 2); fetched += cal }
                .onFailure { lastErr = it.message }
        }
        return SourceOutput(s, events, error = if (fetched.isEmpty() && due.isNotEmpty()) lastErr else null, fetchedCalendars = fetched)
    }

    /** The date some sites put in event links, like /2027/01/07/. */
    private fun urlDate(link: String): java.time.LocalDate? =
        Regex("/(20\\d\\d)/(\\d\\d)/(\\d\\d)/").find(link)?.destructured?.let { (y, m, d) ->
            runCatching { java.time.LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }.getOrNull()
        }

    private fun htmlListing(s: SourceConfig, st: EngineState, now: Long): SourceOutput {
        val listing = HtmlListingParser.listing(http.get(s.url), s.url, s.linkPattern)
        val events = listing.events.toMutableList()
        val known = st.events.keys + events.map { it.id }
        val today = java.time.LocalDate.now(SGT)
        val toCheck = listing.links
            .filter { Text.canonicalUrl(it) !in known && Text.canonicalUrl(it) !in st.checkedLinks }
            .filterNot { link -> urlDate(link)?.isBefore(today.minusDays(1)) == true } // e.g. .../detail/2026/11/27/... is already over
            .take(DETAILS_PER_SOURCE)
        val checked = mutableListOf<String>()
        for (link in toCheck) {
            val html = runCatching { http.get(link) }.getOrNull() ?: continue
            val e = when {
                link.contains("meetup.com") -> MeetupParser.parse(html, link).firstOrNull()
                link.contains("eventbrite.") -> EventbriteParser.parse(html, link).firstOrNull()
                link.contains("luma.com") || link.contains("lu.ma") -> HtmlListingParser.detail(html, link, now)
                else -> HtmlListingParser.detail(html, link, now)
            }
            if (e != null) events += e else checked += Text.canonicalUrl(link)
        }
        return SourceOutput(s, events, checkedLinks = checked)
    }
}
