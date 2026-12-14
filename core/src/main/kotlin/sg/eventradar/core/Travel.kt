package sg.eventradar.core

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Rough public-transport travel time from the user's campus to an event, worked out on the phone
 * from the venue's name, area or postal code. No map service is called.
 */
object Travel {
    data class Spot(val lat: Double, val lng: Double)

    private fun re(s: String) = Regex(s, RegexOption.IGNORE_CASE)

    private val campuses = listOf(
        re("nanyang technological|\\bntu\\b") to Spot(1.3483, 103.6831),
        re("national university of singapore|\\bnus\\b") to Spot(1.2966, 103.7764),
        re("singapore management university|\\bsmu\\b") to Spot(1.2966, 103.8500),
        re("technology and design|\\bsutd\\b") to Spot(1.3413, 103.9638),
        re("singapore institute of technology|\\bsit\\b") to Spot(1.4136, 103.9100),
        re("social sciences|\\bsuss\\b") to Spot(1.3295, 103.7765),
        re("arts singapore|\\buas\\b|lasalle|nafa") to Spot(1.3010, 103.8510),
    )

    /** Well-known venues and areas, checked before postal codes. */
    private val places = campuses + listOf(
        re("lorong ai|one-?north|fusionopolis|biopolis|block ?71|ayer rajah|launchpad|central exchange|pixel") to Spot(1.2990, 103.7875),
        re("sginnovate|carpenter st") to Spot(1.2868, 103.8466),
        re("mapletree business city|pasir panjang|google") to Spot(1.2750, 103.7990),
        re("frasers tower|cecil st|raffles place|marina one|one raffles|tanjong pagar|shenton|cbd|telok ayer") to Spot(1.2800, 103.8495),
        re("marina bay sands|sands expo|gardens by the bay") to Spot(1.2834, 103.8607),
        re("suntec|city hall|esplanade|raffles city|bras basah|bugis") to Spot(1.2945, 103.8560),
        re("singapore expo|expo dr|changi") to Spot(1.3349, 103.9614),
        re("orchard|somerset") to Spot(1.3040, 103.8320),
        re("jurong east|international business park|jem\\b|westgate") to Spot(1.3330, 103.7430),
        re("paya lebar|plq") to Spot(1.3180, 103.8930),
        re("punggol") to Spot(1.4040, 103.9020),
        re("woodlands") to Spot(1.4360, 103.7860),
        re("tampines") to Spot(1.3530, 103.9450),
        re("harbourfront|vivocity|sentosa") to Spot(1.2650, 103.8220),
    )

    /** First two digits of a Singapore postal code → rough centre of its district. */
    private val sectors: Map<Int, Spot> = buildMap {
        fun put(range: IntRange, s: Spot) = range.forEach { put(it, s) }
        put(1..6, Spot(1.2840, 103.8510)); put(7..8, Spot(1.2765, 103.8455)); put(9..10, Spot(1.2700, 103.8200))
        put(11..13, Spot(1.3000, 103.7800)); put(14..16, Spot(1.2900, 103.8100)); put(17..17, Spot(1.2930, 103.8520))
        put(18..19, Spot(1.3000, 103.8580)); put(20..21, Spot(1.3080, 103.8530)); put(22..23, Spot(1.3040, 103.8320))
        put(24..27, Spot(1.3200, 103.8000)); put(28..30, Spot(1.3200, 103.8400)); put(31..33, Spot(1.3300, 103.8500))
        put(34..37, Spot(1.3300, 103.8800)); put(38..41, Spot(1.3180, 103.8900)); put(42..45, Spot(1.3050, 103.9050))
        put(46..48, Spot(1.3240, 103.9300)); put(49..50, Spot(1.3600, 103.9800)); put(51..52, Spot(1.3530, 103.9450))
        put(53..55, Spot(1.3700, 103.8900)); put(56..57, Spot(1.3600, 103.8450)); put(58..59, Spot(1.3400, 103.7750))
        put(60..64, Spot(1.3400, 103.7100)); put(65..68, Spot(1.3700, 103.7500)); put(69..71, Spot(1.3900, 103.7000))
        put(72..73, Spot(1.4400, 103.7800)); put(75..76, Spot(1.4200, 103.8350)); put(77..78, Spot(1.3800, 103.8200))
        put(79..80, Spot(1.3950, 103.8750)); put(81..81, Spot(1.3600, 103.9800)); put(82..82, Spot(1.3900, 103.9000))
    }

    fun campus(university: String?): Spot? = university?.let { u -> campuses.firstOrNull { it.first.containsMatchIn(u) }?.second }

    fun locate(e: Event): Spot? {
        if (e.isOnline) return null
        val hay = listOfNotNull(e.venueName, e.address).joinToString(" ")
        if (hay.isBlank()) return null
        places.firstOrNull { it.first.containsMatchIn(hay) }?.let { return it.second }
        val postal = Regex("(?:singapore\\s*|\\bS\\s*\\(?)?\\b(\\d{6})\\b", RegexOption.IGNORE_CASE).findAll(hay).lastOrNull()?.groupValues?.get(1)
        return postal?.take(2)?.toIntOrNull()?.let { sectors[it] }
    }

    private fun km(a: Spot, b: Spot): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    /** Estimated minutes by MRT and bus, or null if the campus or venue isn't known. */
    fun minutes(e: Event, university: String?): Int? {
        val from = campus(university) ?: return null
        val to = locate(e) ?: return null
        val m = 12 + km(from, to) * 3.2
        return (Math.round(m / 5.0) * 5).toInt().coerceAtLeast(10)
    }
}
