package sg.eventradar.core

/** Places in Singapore where career-building events regularly happen. */
data class KnownVenue(val name: String, val area: String, val about: String, val match: Regex)

object Venues {
    private fun re(vararg w: String) = Regex(w.joinToString("|"), RegexOption.IGNORE_CASE)

    val known = listOf(
        KnownVenue("Lorong AI", "one-north", "AI community hub with frequent AI meetups, talks and builder nights.", re("lorong ai")),
        KnownVenue("BLOCK71 Singapore", "Ayer Rajah", "Startup building run with NUS Enterprise; founder talks and startup networking.", re("block ?71", "71 ayer rajah")),
        KnownVenue("PIXEL", "one-north", "IMDA innovation space used for tech and product events.", re("\\bpixel\\b.*(imda|one-?north|central exchange)", "10 central exchange green")),
        KnownVenue("SGInnovate", "Carpenter Street", "Deep tech community; AI, robotics and science talks.", re("sginnovate", "32 carpenter")),
        KnownVenue("Google Singapore", "Pasir Panjang", "Google Developer Group events and developer talks.", re("google (asia|singapore|office)", "mapletree business city", "70 pasir panjang")),
        KnownVenue("Microsoft Singapore", "Frasers Tower", "Microsoft and Azure developer events.", re("microsoft", "frasers tower")),
        KnownVenue("AWS Singapore", "Marina One / CBD", "AWS user groups, workshops and builder events.", re("amazon web services", "\\baws\\b.*(office|singapore)")),
        KnownVenue("JTC LaunchPad @ one-north", "one-north", "Startup cluster with incubators and pitch events.", re("launchpad", "79 ayer rajah", "73 ayer rajah")),
        KnownVenue("NTU", "Jurong West", "Career fairs, company talks and hackathons on campus.", re("nanyang technological", "\\bntu\\b", "50 nanyang", "the hive.*ntu", "north spine", "south spine")),
        KnownVenue("NUS", "Kent Ridge", "School of Computing and NUS Enterprise events, career talks.", re("national university of singapore", "\\bnus\\b", "kent ridge", "computing 1", "\\bcom[123]\\b")),
        KnownVenue("SMU", "Bras Basah", "Career and entrepreneurship events at SMU.", re("singapore management university", "\\bsmu\\b", "81 victoria", "stamford road.*smu")),
        KnownVenue("Marina Bay Sands Expo", "Marina Bay", "Large conferences and tech summits.", re("marina bay sands", "sands expo")),
        KnownVenue("Suntec Convention Centre", "City Hall", "Conferences, tech expos and career fairs.", re("suntec")),
        KnownVenue("Singapore EXPO", "Changi", "Major expos and career fairs.", re("singapore expo", "1 expo dr")),
    )

    fun matchKnown(e: Event): KnownVenue? {
        val hay = listOfNotNull(e.venueName, e.address).joinToString(" ")
        if (hay.isBlank()) return null
        return known.firstOrNull { it.match.containsMatchIn(hay) }
    }

    data class VenueGroup(val name: String, val area: String?, val about: String?, val events: List<Event>, val known: Boolean)

    /** Groups upcoming in-person events by venue, known career venues first, then busiest venues. */
    fun group(events: List<Event>): List<VenueGroup> {
        val physical = events.filter { !it.isOnline && (it.venueName != null || it.address != null) }
        val byKey = physical.groupBy { e -> matchKnown(e)?.name ?: (e.venueName ?: e.address!!).trim() }
        return byKey.map { (name, evs) ->
            val k = known.firstOrNull { it.name == name }
            VenueGroup(name, k?.area, k?.about, evs.sortedBy { it.startMs ?: Long.MAX_VALUE }, k != null)
        }.sortedWith(compareByDescending<VenueGroup> { it.events.sumOf { e -> e.score } })
    }
}
