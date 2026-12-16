package sg.eventradar.core

import sg.eventradar.core.parse.HtmlListingParser

/**
 * Live check of every source, run in CI: prints what each source returns so broken ones are visible.
 * Run with: SKIP_ANDROID=1 ./gradlew :core:probe
 */
private val client = okhttp3.OkHttpClient.Builder().followRedirects(true).callTimeout(java.time.Duration.ofSeconds(30)).build()

/** Prints what a page really contains, to fix sources that return nothing. */
private fun diagnose(url: String) {
    println("\n--- $url")
    runCatching {
        val req = okhttp3.Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
            .header("Accept", "text/html,application/json;q=0.9,*/*;q=0.8").build()
        client.newCall(req).execute().use { r ->
            val body = r.body?.string() ?: ""
            println("status=${r.code} final=${r.request.url} len=${body.length} type=${r.header("content-type")}")
            val doc = org.jsoup.Jsoup.parse(body, url)
            println("title=${doc.title().take(100)} | jsonld=${doc.select("script[type=application/ld+json]").size} | nextdata=${body.contains("__NEXT_DATA__")} | nuxt=${body.contains("__NUXT__")}")
            val links = doc.select("a[href]").map { it.absUrl("href") }.distinct()
            println("links=${links.size}; event-ish:")
            links.filter { it.contains("event", true) }.take(25).forEach { println("   $it") }
            Regex("https?:\\/?\\/?[^\"'\\s]{0,80}(api|graphql|json)[^\"'\\s]{0,80}").findAll(body).map { it.value }.distinct().take(12).forEach { println("   api? $it") }
            if (url.endsWith(".json") || r.header("content-type")?.contains("json") == true || url.endsWith("/ical")) println(body.take(1500))
            if (url.contains("vtools.ieee.org/m/")) Regex("(?i)(date|time|start)[^<]{0,120}").findAll(doc.text()).take(8).forEach { println("   text: ${it.value}") }
        }
    }.onFailure { println("ERROR ${it.message}") }
}

fun main() {
    System.getenv("PROBE_DIAG_URLS")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach(::diagnose)
    if (System.getenv("PROBE_DIAG") != null) {
        listOf(
            "https://www.ntu.edu.sg/innovates/news-events/events", "https://computing.smu.edu.sg/events",
            "https://www.tech.gov.sg/events/stackx-cybersecurity-2026/",
        ).forEach(::diagnose)
        println("\n--- detail pages")
        listOf(
            "https://www.ntu.edu.sg/computing/news-events/events/detail/2027/01/07/default-calendar/ccds-research-fest-2027",
            "https://www.tech.gov.sg/events/stackx-cybersecurity-2026/",
        ).forEach { u ->
            runCatching {
                val e = HtmlListingParser.detail(OkHttpFetcher().get(u), u, System.currentTimeMillis())
                println("$u -> ${e?.title} | ${e?.startMs?.let { Dates.format(it, "d MMM yyyy HH:mm") }} | ${e?.registration}")
            }.onFailure { println("$u -> ERROR ${it.message}") }
        }
    }
    val engine = RadarEngine(OkHttpFetcher(), threads = 8, log = { println("[engine] $it") })
    // PROBE_ONLY=id1,id2 checks just those sources (quick runs when adding new ones).
    val only = System.getenv("PROBE_ONLY")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
    val sources = if (only.isNullOrEmpty()) DefaultSources.all else DefaultSources.all.filter { it.id in only }
    val r = engine.run(EngineState(), sources, force = true)
    println("\n===== SOURCE REPORT =====")
    for (s in sources) {
        val st = r.state.statuses[s.id]
        val mine = r.state.events.values.filter { e -> e.sources.any { it.sourceId == s.id } }
        println("${if (st?.lastError == null && mine.isNotEmpty()) "OK  " else "FAIL"} ${s.id.padEnd(22)} events=${mine.size.toString().padEnd(4)} error=${st?.lastError ?: "-"}")
        mine.sortedByDescending { it.score }.take(4).forEach { println("       · [${it.score}] ${it.title.take(70)} | ${it.startMs?.let { ms -> Dates.format(ms, "d MMM yyyy") }}") }
    }
    val total = r.state.events.values
    println("\nTotal events: ${total.size}, career-relevant (>=${CareerScorer.MIN_SHOWN}): ${total.count { it.score >= CareerScorer.MIN_SHOWN }}, organisers followed: ${r.state.followedCalendars.size}")
    println("\n===== HACKATHONS FOUND =====")
    total.filter { e -> e.gains.any { it.type == GainType.COMPETITION } }.sortedBy { it.startMs }.forEach {
        println("  ${it.startMs?.let { ms -> Dates.format(ms, "d MMM yyyy") }} · ${it.title.take(70)} · ${it.sources.joinToString { s -> s.sourceId }}")
    }

    // How a first-year NTU Computer Science student would see things.
    val cs = Profile(university = "Nanyang Technological University (NTU)", yearOfStudy = 1, course = "Computer Science",
        interests = setOf(GainType.COMPETITION, GainType.HIRING, GainType.SKILLS, GainType.INDUSTRY), freeTimes = setOf(TimeSlot.WEEKDAY_EVENING, TimeSlot.WEEKEND))
    println("\n===== CS STUDENT: TOP 25 =====")
    total.map { it to Personal.match(it, cs) }.sortedByDescending { it.second.score }.take(25).forEach { (e, m) ->
        println("  [${m.score}] ${e.title.take(60)} · base ${e.score} · ${e.gains.joinToString { it.type.name }} · ${m.reasons.joinToString("; ")}")
    }
    println("\n===== CS STUDENT: CHECKS =====")
    total.filter { Regex("forest|garden|hike|hack.?(&|n|and).?roll|mud", RegexOption.IGNORE_CASE).containsMatchIn(it.title) }.forEach { e ->
        val m = Personal.match(e, cs)
        println("  [${m.score}] ${e.title.take(60)} · base ${e.score} · ${e.gains.joinToString { it.type.name }} · topics ${e.topics} · ${m.reasons.joinToString("; ")} · dontMiss=${DontMiss.reason(e)}")
    }

    // Business and engineering students, to check the new sectors rank sensibly.
    for ((label, course) in listOf("BUSINESS" to "Business", "ENGINEERING" to "Mechanical Engineering", "ROBOTICS" to "Electrical and Electronic Engineering")) {
        val p = cs.copy(course = course)
        println("\n===== $label STUDENT: TOP 15 =====")
        total.map { it to Personal.match(it, p) }.sortedByDescending { it.second.score }.take(15).forEach { (e, m) ->
            println("  [${m.score}] ${e.title.take(60)} · base ${e.score} · topics ${e.topics.joinToString()} · ${e.sources.joinToString { s -> s.sourceId }}")
        }
    }
}
