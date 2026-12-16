package sg.eventradar.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Finds out whether a newer version of the app has been released. New versions are published as
 * GitHub releases ("v0.1.23") with the app file ("Eventually-0.1.23.apk") attached.
 */
object Updates {
    const val LATEST_URL = "https://api.github.com/repos/Soumil-bcs/Eventually/releases/latest"
    const val RELEASES_PAGE = "https://github.com/Soumil-bcs/Eventually/releases/latest"

    data class Release(
        val version: String,
        val apkUrl: String,
        val sizeBytes: Long?,
        /** What changed, one line per change, ready to show. */
        val changes: List<String>,
        val publishedMs: Long?,
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Reads GitHub's "latest release" answer. Returns null when it has no app file attached. */
    fun parse(body: String): Release? {
        val o = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        if (o["draft"]?.jsonPrimitive?.content == "true" || o["prerelease"]?.jsonPrimitive?.content == "true") return null
        val version = o["tag_name"].str()?.removePrefix("v")?.trim() ?: return null
        val apk = (o["assets"] as? JsonArray).orEmpty().mapNotNull { it.obj() }
            .firstOrNull { it["name"].str()?.endsWith(".apk", ignoreCase = true) == true } ?: return null
        val url = apk["browser_download_url"].str() ?: return null
        return Release(
            version = version,
            apkUrl = url,
            sizeBytes = apk["size"]?.jsonPrimitive?.longOrNull,
            changes = changes(o["body"].str().orEmpty()),
            publishedMs = o["published_at"].str()?.let { Dates.parse(it)?.ms },
        )
    }

    /** Turns release notes into plain lines: list markers, "[skip ci]" and the "Built from" line are removed. */
    fun changes(notes: String): List<String> = notes.lines()
        .map { it.trim().removePrefix("- ").removePrefix("* ").replace("[skip ci]", "").trim() }
        .filter { it.isNotBlank() && !it.startsWith("Built from") && !it.startsWith("Download the APK") && !it.startsWith("#") }
        .distinct()
        .take(12)

    /** True when [latest] is a higher version than [current], comparing each number in turn ("0.1.23" > "0.1.9"). */
    fun isNewer(latest: String, current: String): Boolean {
        val a = numbers(latest)
        val b = numbers(current)
        if (a.isEmpty() || b.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun numbers(v: String) = v.removePrefix("v").split('.').map { it.takeWhile(Char::isDigit) }.takeWhile { it.isNotEmpty() }.map { it.toInt() }

    /** "13.2 megabytes" */
    fun sizeText(bytes: Long?): String? = bytes?.takeIf { it > 0 }?.let { String.format(java.util.Locale.ROOT, "%.1f megabytes", it / 1_048_576.0) }
}
