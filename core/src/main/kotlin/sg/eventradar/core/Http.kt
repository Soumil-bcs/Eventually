package sg.eventradar.core

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

fun interface Http {
    /** Returns the response body, or throws [IOException] (with the HTTP code) on failure. */
    fun get(url: String): String
}

class OkHttpFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
) : Http {
    override fun get(url: String): String {
        val b = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36 EventRadar/1.0")
            .header("Accept-Language", "en-SG,en;q=0.9")
        if (url.startsWith(sg.eventradar.core.parse.LumaParser.API)) {
            b.header("Accept", "application/json").header("Origin", "https://luma.com").header("Referer", "https://luma.com/")
        } else {
            b.header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        }
        client.newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body?.string() ?: throw IOException("Empty response")
        }
    }
}
