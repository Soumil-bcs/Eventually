package sg.eventradar.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Builds the public event feed for the web app and the browser extension.
 * Runs in GitHub Actions on a schedule: reads the last engine state, checks the sources that are due,
 * and writes only career-relevant upcoming events. Nothing about any user is involved.
 *
 *   STATE_IN=state.json STATE_OUT=state.json FEED_OUT=events.json ./gradlew :core:feed
 */
@Serializable
data class FeedRule(val label: String, val quote: String)

@Serializable
data class FeedEvent(
    val id: String,
    val title: String,
    val description: String,
    val start: Long? = null,
    val end: Long? = null,
    val allDay: Boolean = false,
    val venue: String? = null,
    val address: String? = null,
    val online: Boolean = false,
    val organiser: String? = null,
    val url: String,
    val registerUrl: String? = null,
    val image: String? = null,
    val free: Boolean? = null,
    val price: String? = null,
    val registration: RegStatus = RegStatus.UNKNOWN,
    val spotsLeft: Int? = null,
    val deadline: Long? = null,
    val found: Long,
    val score: Int,
    val gains: List<Gain>,
    val topics: List<String>,
    val prep: List<String>,
    val forStudents: Boolean,
    val sources: List<String>,
    val flagship: Boolean,
    val seats: String,
    val dontMiss: String? = null,
    val rules: List<FeedRule>,
)

@Serializable
data class Feed(val generated: Long, val sourceCount: Int, val events: List<FeedEvent>)

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true }

fun buildFeed(state: EngineState, sourceCount: Int, now: Long): Feed {
    val empty = Profile()
    val events = state.events.values
        .map { Availability.refine(it) }
        .filter { e ->
            val flagship = e.sources.any { it.sourceId == "watchlist" }
            (e.score >= CareerScorer.MIN_SHOWN || flagship) &&
                (e.endMs ?: e.startMs ?: now) >= now - 6 * 3600_000L &&
                e.registration != RegStatus.CANCELLED
        }
        .sortedWith(compareBy<Event> { it.startMs ?: Long.MAX_VALUE }.thenByDescending { it.score })
        .map { e ->
            FeedEvent(
                id = e.id, title = e.title,
                // A short summary only: people read the full details on the organiser's own page.
                description = e.description.replace(Regex("\\s+"), " ").trim().let { if (it.length > 700) it.take(700).substringBeforeLast(' ') + "…" else it },
                start = e.startMs, end = e.endMs, allDay = e.allDay,
                venue = e.venueName, address = e.address, online = e.isOnline, organiser = e.organiser,
                url = e.url, registerUrl = e.registerUrl, image = e.imageUrl,
                free = e.isFree, price = e.priceText, registration = e.registration, spotsLeft = e.spotsRemaining,
                deadline = e.regDeadlineMs, found = e.firstSeenMs.takeIf { it > 0 } ?: now,
                score = e.score, gains = e.gains, topics = e.topics, prep = e.prep, forStudents = e.forStudents,
                sources = e.sources.map { it.sourceName }.distinct(),
                flagship = e.sources.any { it.sourceId == "watchlist" },
                seats = Availability.seats(e, now).name,
                dontMiss = DontMiss.reason(e, now),
                rules = EligibilityChecker.check(e, empty).restrictions.map { FeedRule(it.label, it.quote) },
            )
        }
    return Feed(now, sourceCount, events)
}

fun main() {
    val now = System.currentTimeMillis()
    val stateIn = System.getenv("STATE_IN")?.let(::File)?.takeIf { it.exists() && it.length() > 0 }
    val prev = stateIn?.let { runCatching { json.decodeFromString<EngineState>(it.readText()) }.getOrNull() } ?: EngineState()
    val sources = DefaultSources.all.filter { it.enabled }
    val engine = RadarEngine(OkHttpFetcher(), threads = 8, log = { println("[engine] $it") })
    val r = engine.run(prev, sources, now = now, force = prev.events.isEmpty())
    File(System.getenv("STATE_OUT") ?: "state.json").writeText(json.encodeToString(r.state))
    val feed = buildFeed(r.state, sources.size, now)
    File(System.getenv("FEED_OUT") ?: "events.json").writeText(json.encodeToString(feed))
    println("Feed: ${feed.events.size} events (${feed.events.count { it.dontMiss != null }} to apply for early) from ${r.state.events.size} seen")
}
