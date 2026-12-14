package sg.eventradar.core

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
            if (url.endsWith(".json") || r.header("content-type")?.contains("json") == true) println(body.take(1500))
        }
    }.onFailure { println("ERROR ${it.message}") }
}

fun main() {
    if (System.getenv("PROBE_DIAG") != null) {
        listOf(
            "https://www.ntu.edu.sg/events", "https://www.ntu.edu.sg/news/events",
            "https://www.nus.edu.sg/events", "https://news.nus.edu.sg/events/", "https://www.comp.nus.edu.sg/news-events/events/",
            "https://www.smu.edu.sg/events", "https://www.sginnovate.com/events",
            "https://www.tech.gov.sg/events/", "https://www.developer.tech.gov.sg/communities/events/stack-meetups/",
            "https://gdg.community.dev/gdg-singapore/", "https://gdg.community.dev/api/chapter_region/",
            "https://peatix.com/search?country=SG&q=career", "https://peatix.com/search/events?q=career&country=SG&p=1&size=20",
            "https://luma.com/claudesg",
        ).forEach(::diagnose)
    }
    val engine = RadarEngine(OkHttpFetcher(), threads = 8, log = { println("[engine] $it") })
    val r = engine.run(EngineState(), DefaultSources.all, force = true)
    println("\n===== SOURCE REPORT =====")
    for (s in DefaultSources.all) {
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
}
