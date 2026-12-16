package sg.eventradar.core

import java.time.DayOfWeek
import java.time.Instant

/**
 * The match shown to the user: the general career score, adjusted for what they said they want
 * and when they are free. Alerts use this, so only good matches notify.
 */
object Personal {
    fun slotOf(e: Event): TimeSlot? {
        val s = e.startMs ?: return null
        if (e.allDay) {
            val d = Instant.ofEpochMilli(s).atZone(SGT).dayOfWeek
            return if (d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY) TimeSlot.WEEKEND else null
        }
        val t = Instant.ofEpochMilli(s).atZone(SGT)
        return when {
            t.dayOfWeek == DayOfWeek.SATURDAY || t.dayOfWeek == DayOfWeek.SUNDAY -> TimeSlot.WEEKEND
            t.hour >= 17 -> TimeSlot.WEEKDAY_EVENING
            else -> TimeSlot.WEEKDAY_DAY
        }
    }

    data class Match(val score: Int, val reasons: List<String>)

    private const val AI = "Artificial intelligence and machine learning"
    private const val SWE = "Software engineering"
    private const val DATA = "Data science and analytics"
    private const val CLOUD = "Cloud computing"
    private const val SEC = "Cybersecurity"
    private const val STARTUP = "Startups and product management"
    private const val FIN = "Finance, fintech and quantitative trading"
    private const val DESIGN = "Design and user experience"
    private const val BIZ = "Business and consulting"
    private const val MKT = "Marketing and communications"
    private const val ACC = "Accounting and audit"
    private const val LAW = "Law and legal careers"
    private const val POLICY = "Public policy and government"
    private const val HEALTH = "Healthcare and life sciences"
    private const val ENG = "Engineering and hardware"
    private const val GREEN = "Sustainability and energy"
    private const val MEDIA = "Media, arts and humanities"
    private const val EDU = "Education and social impact"

    /** Which topics suit each kind of degree. Covers most degrees taught at Singapore universities. */
    private val degreeTopics: List<Pair<Regex, Set<String>>> = listOf(
        "comput|software|information (systems|technology|engineering)|artificial|\\bai\\b|cyber|data science" to setOf(AI, SWE, DATA, CLOUD, SEC, STARTUP, DESIGN),
        "business|management|commerce|entrepreneur|marketing|real estate|hospitality|tourism" to setOf(BIZ, MKT, STARTUP, FIN, DATA),
        "accountan|accounting" to setOf(ACC, FIN, BIZ, DATA),
        "economics|finance|banking|actuarial|quantitative" to setOf(FIN, BIZ, DATA, POLICY),
        "\\blaw\\b|legal" to setOf(LAW, POLICY, BIZ),
        "electrical|electronic|mechanical|civil|chemical|aerospace|materials|engineering|robotic" to setOf(ENG, GREEN, DATA, AI, SWE),
        "biolog|bioscience|biomedical|medicine|nursing|pharmac|chemistry|food science|life science" to setOf(HEALTH, DATA, GREEN),
        "physics|mathemat|statistic" to setOf(DATA, AI, FIN, ENG, SWE),
        "design|architecture|interactive media|digital media|art" to setOf(DESIGN, MEDIA, MKT, STARTUP),
        "communication|journalism|media|english|literature|linguistic|history|philosophy|humanities|chinese|malay|tamil|language" to setOf(MEDIA, MKT, POLICY, EDU),
        "psycholog|sociolog|social work|social science|anthropolog" to setOf(EDU, HEALTH, POLICY, MEDIA, DESIGN),
        "political|public policy|international relations|global affairs|geograph" to setOf(POLICY, GREEN, EDU, LAW),
        "education|teaching" to setOf(EDU, MEDIA),
        "environment|sustainab" to setOf(GREEN, POLICY, ENG),
    ).map { (re, t) -> Regex(re, RegexOption.IGNORE_CASE) to t }

    /** The one or two topics at the heart of each kind of degree: events on these rank above general tech events. */
    private val coreTopics: List<Pair<Regex, Set<String>>> = listOf(
        "comput|software|information (systems|technology|engineering)|artificial|\\bai\\b|cyber|data science" to setOf(SWE, AI),
        "business|management|commerce|entrepreneur|marketing" to setOf(BIZ, FIN),
        "accountan|accounting" to setOf(ACC),
        "economics|finance|banking|actuarial|quantitative" to setOf(FIN),
        "electrical|electronic|mechanical|civil|chemical|aerospace|materials|robotic|mechatronic" to setOf(ENG),
    ).map { (re, t) -> Regex(re, RegexOption.IGNORE_CASE) to t }

    fun coreTopics(p: Profile): Set<String> {
        val courses = p.allCourses
        return if (courses.isBlank()) emptySet() else coreTopics.filter { it.first.containsMatchIn(courses) }.flatMap { it.second }.toSet()
    }

    private val commonWords = setOf("bachelor", "bachelors", "science", "sciences", "studies", "engineering", "with", "and", "honours", "degree",
        "major", "minor", "second", "double", "specialisation", "the", "of", "in", "for", "technology", "systems", "design", "management")

    /** Distinctive words from the user's course names, used to spot events about that subject. */
    fun courseWords(p: Profile): List<String> =
        (listOfNotNull(p.course) + p.extraProgrammes.map { it.substringAfter(": ") })
            .flatMap { it.split(Regex("[^A-Za-z]+")) }
            .map { it.lowercase() }
            .filter { it.length >= 5 && it !in commonWords }
            .distinct()

    /** Topics that fit the user: their own picks plus what suits their degrees. */
    fun fieldTopics(p: Profile): Set<String> {
        val courses = p.allCourses
        val fromDegree = if (courses.isBlank()) emptySet() else degreeTopics.filter { it.first.containsMatchIn(courses) }.flatMap { it.second }.toSet()
        return fromDegree + p.topics
    }

    fun match(e: Event, p: Profile): Match {
        var s = e.score
        val why = mutableListOf<String>()
        val flagship = e.sources.any { it.sourceId == "watchlist" }
        val competition = e.gains.any { it.type == GainType.COMPETITION }
        // Not a career event at all: your details can only lower it, never lift it into your feed.
        if (e.score < CareerScorer.MIN_SHOWN && !flagship) {
            return Match(e.score, listOf("Not a career event"))
        }
        if (p.interests.isNotEmpty() && e.gains.isNotEmpty()) {
            val hit = e.gains.map { it.type }.filter { it in p.interests }
            if (hit.isNotEmpty()) { s += 12; why += "You want ${hit.first().label.lowercase()}" }
            else if (!flagship) { s -= 20; why += "Not a kind of event you chose" }
        }
        // Courses the app has no group for (e.g. a niche SUTD course): look for the course's own words in the event.
        courseWords(p).firstOrNull { w -> Regex("\\b" + Regex.escape(w) + "\\w*", RegexOption.IGNORE_CASE).containsMatchIn(e.title + " " + e.description.take(3000)) }
            ?.let { s += 15; why += "Mentions $it" }
        val field = fieldTopics(p)
        if (field.isNotEmpty()) {
            val hit = e.topics.filter { it in field }
            val hiring = e.gains.any { it.type == GainType.HIRING }
            when {
                hit.isNotEmpty() -> {
                    val core = hit.firstOrNull { it in coreTopics(p) }
                    if (core != null) { s += 18; why += "Core to your degree (${core.lowercase()})" }
                    else { s += 10; why += "Fits your field (${hit.first().lowercase()})" }
                }
                flagship -> {}
                e.topics.isEmpty() && !hiring -> { s -= 25; why += "Not linked to your field" }
                e.topics.isNotEmpty() -> { s -= 15; why += "Mostly for other fields" }
            }
        }
        if (p.freeTimes.isNotEmpty()) {
            val slot = slotOf(e)
            if (slot != null && slot !in p.freeTimes) {
                val multiDay = e.endMs != null && e.startMs != null && e.endMs - e.startMs > 20 * 3600_000L
                // Hackathons and flagship events are worth rearranging your week for.
                if (!multiDay && !competition && !flagship) { s -= 20; why += "${slot.label}: you said you're usually busy" }
            } else if (slot != null) why += "${slot.label}: you're free"
        }
        e.startMs?.let { start ->
            val day = Instant.ofEpochMilli(start).atZone(SGT).toLocalDate().toEpochDay()
            p.busyPeriods.firstOrNull { day in it.startDay..it.endDay }?.let { s -= 30; why += "During ${it.label}" }
        }
        // Flagship events (Hack&Roll and the like) stay near the top unless they clash with exams.
        if (flagship && why.none { it.startsWith("During") }) s = maxOf(s, CareerScorer.TOP + 8)
        return Match(s.coerceIn(0, 100), why)
    }
}
