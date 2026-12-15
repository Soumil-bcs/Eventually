package sg.eventradar.core

import kotlinx.serialization.Serializable

/** Registration state, as far as the source tells us. */
@Serializable
enum class RegStatus { OPEN, NOT_YET_OPEN, APPROVAL_REQUIRED, NEAR_CAPACITY, WAITLIST, SOLD_OUT, CLOSED, CANCELLED, UNKNOWN }

/** The kinds of career value an event can give. */
@Serializable
enum class GainType(val label: String, val emoji: String) {
    HIRING("Hiring & careers", "💼"),
    MENTORSHIP("Mentoring & career advice", "🧭"),
    COMPETITION("Hackathon / competition", "🏆"),
    SKILLS("Hands-on skills", "🛠"),
    INDUSTRY("Industry talks", "🎤"),
    NETWORKING("Networking", "🤝"),
    CREDITS("Free credits / perks", "🎁"),
}

@Serializable
data class Gain(val type: GainType, val reason: String)

/** One place where an event was seen. */
@Serializable
data class SourceHit(
    val sourceId: String,
    val sourceName: String,
    val url: String,
    val firstSeenMs: Long,
)

@Serializable
data class Event(
    /** Stable key: canonical URL of the first source that reported it. */
    val id: String,
    val title: String,
    val description: String = "",
    val startMs: Long? = null,
    val endMs: Long? = null,
    /** True when only the date is known (no time). */
    val allDay: Boolean = false,
    val venueName: String? = null,
    val address: String? = null,
    val isOnline: Boolean = false,
    val organiser: String? = null,
    val hosts: List<String> = emptyList(),
    val url: String,
    val registerUrl: String? = null,
    val imageUrl: String? = null,
    val isFree: Boolean? = null,
    val priceText: String? = null,
    val registration: RegStatus = RegStatus.UNKNOWN,
    val spotsRemaining: Int? = null,
    val guestCount: Int? = null,
    val regDeadlineMs: Long? = null,
    val sources: List<SourceHit> = emptyList(),
    val firstSeenMs: Long = 0,
    val lastSeenMs: Long = 0,
    /** 0..100, how useful this event is for employability. */
    val score: Int = 0,
    val gains: List<Gain> = emptyList(),
    val topics: List<String> = emptyList(),
    val prep: List<String> = emptyList(),
    val forStudents: Boolean = false,
    /** Luma calendar that hosts it, used to discover more organisers. */
    val lumaCalendarId: String? = null,
    val lumaEventId: String? = null,
    /** True once the full description has been fetched from the event page. */
    val detailsFetched: Boolean = false,
    /** Last time the booking status was checked on the event's own page. */
    val availabilityCheckedMs: Long = 0,
)

@Serializable
enum class SourceKind {
    /** Luma city feed (all public events listed for a city), optionally with search queries. */
    LUMA_CITY,
    /** One Luma organiser calendar, by slug or cal- id. */
    LUMA_CALENDAR,
    /** Every Luma organiser calendar discovered from Singapore events. */
    LUMA_FOLLOWED_CALENDARS,
    ICS,
    RSS,
    MEETUP_SEARCH,
    EVENTBRITE_SEARCH,
    /** Any page; events are read from schema.org JSON-LD on the page and on linked detail pages. */
    HTML_LISTING,
    /** Official pages of recurring events (e.g. hacknroll.org): each URL in queries is read as one event. */
    WATCH_PAGES,
    /** A public Telegram channel (t.me/s/<name>): each post is read like an email. */
    TELEGRAM,
    /** A Bevy community API (gdg.community.dev/api/event_slim/...), returning JSON. */
    BEVY,
}

@Serializable
data class SourceConfig(
    val id: String,
    val name: String,
    val kind: SourceKind,
    val url: String = "",
    /** For LUMA_CITY: search queries to run in addition to the plain feed. For search sources: extra URLs. */
    val queries: List<String> = emptyList(),
    /** For HTML_LISTING: regex a link must match to be treated as an event page. */
    val linkPattern: String? = null,
    /** Minimum minutes between two fetches of this source. */
    val everyMinutes: Int = 15,
    val enabled: Boolean = true,
    /** Shown in the app so the user knows what the source is for. */
    val note: String = "",
)

@Serializable
data class SourceStatus(
    val sourceId: String,
    val lastRunMs: Long = 0,
    val lastOkMs: Long = 0,
    val lastCount: Int = 0,
    val lastError: String? = null,
)

/** Everything the engine remembers between runs. */
@Serializable
data class EngineState(
    val events: Map<String, Event> = emptyMap(),
    val statuses: Map<String, SourceStatus> = emptyMap(),
    /** Luma place slug -> discplace id. */
    val lumaPlaceIds: Map<String, String> = emptyMap(),
    /** Luma calendar slug -> cal id. */
    val lumaCalendarSlugs: Map<String, String> = emptyMap(),
    /** cal id -> organiser name, for calendars found through Singapore events. */
    val followedCalendars: Map<String, String> = emptyMap(),
    /** cal id -> last time that calendar was fetched. */
    val calendarLastFetchMs: Map<String, Long> = emptyMap(),
    /** Detail links already checked that were not events (url -> when), so they are not fetched again for a week. */
    val checkedLinks: Map<String, Long> = emptyMap(),
    val lastRunMs: Long = 0,
)
