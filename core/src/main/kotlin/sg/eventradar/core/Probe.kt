package sg.eventradar.core

/**
 * Live check of every source, run in CI: prints what each source returns so broken ones are visible.
 * Run with: SKIP_ANDROID=1 ./gradlew :core:probe
 */
fun main() {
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
