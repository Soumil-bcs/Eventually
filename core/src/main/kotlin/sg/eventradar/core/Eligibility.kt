package sg.eventradar.core

import kotlinx.serialization.Serializable

@Serializable
enum class Citizenship(val label: String) {
    SINGAPOREAN("Singapore Citizen"),
    PR("Singapore Permanent Resident"),
    FOREIGNER("International student (Student's Pass)"),
    OTHER("Other (for example Dependant's Pass)"),
}

@Serializable
enum class TimeSlot(val label: String) { WEEKDAY_DAY("Weekday daytime"), WEEKDAY_EVENING("Weekday evenings"), WEEKEND("Weekends") }

/** Days the user is busy (e.g. exam weeks), as epoch days in Singapore time, inclusive. */
@Serializable
data class BusyPeriod(val label: String, val startDay: Long, val endDay: Long)

@Serializable
enum class Gender(val label: String) { MALE("Male"), FEMALE("Female"), OTHER("Non-binary, other or prefer not to say") }

/** The user's details, used only on the phone to check who an event is open to. Every field is optional. */
@Serializable
data class Profile(
    val university: String? = null,
    val yearOfStudy: Int? = null,
    /** Usual length of the degree in years, used for "final year" / "penultimate year". */
    val courseYears: Int = 4,
    val course: String? = null,
    /** Double degree, second major or minor, e.g. "Second major: Business". */
    val extraProgrammes: List<String> = emptyList(),
    /** Ticked "Not applicable": a single degree with no second major or minor. */
    val singleDegree: Boolean = false,
    val citizenship: Citizenship? = null,
    val birthYear: Int? = null,
    val gradYear: Int? = null,
    val gender: Gender? = null,
    val postgraduate: Boolean = false,
    // What organisers usually ask for when you register; shown with copy buttons on each event page.
    val fullName: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val linkedin: String? = null,
    val github: String? = null,
    val portfolio: String? = null,
    val resumeLink: String? = null,
    val matricNumber: String? = null,
    val dietary: String? = null,
    val tshirtSize: String? = null,
    // What the user wants (from the intro questionnaire); empty = everything.
    val interests: Set<GainType> = emptySet(),
    val topics: Set<String> = emptySet(),
    val freeTimes: Set<TimeSlot> = emptySet(),
    val busyPeriods: List<BusyPeriod> = emptyList(),
) {
    val allCourses: String get() = (listOfNotNull(course) + extraProgrammes).joinToString(" | ")
    /** Label -> value for the registration details that are filled in. */
    fun registrationFields(): List<Pair<String, String>> = listOfNotNull(
        fullName?.let { "Name" to it },
        email?.let { "Email" to it },
        phone?.let { "Phone" to it },
        university?.let { "University" to it },
        course?.let { "Course" to it },
        yearOfStudy?.let { "Year" to "Year $it" },
        gradYear?.let { "Graduation" to it.toString() },
        matricNumber?.let { "Matric no." to it },
        linkedin?.let { "LinkedIn" to it },
        github?.let { "GitHub" to it },
        portfolio?.let { "Portfolio" to it },
        resumeLink?.let { "Resume" to it },
        dietary?.let { "Dietary" to it },
        tshirtSize?.let { "T-shirt" to it },
    ).filter { it.second.isNotBlank() }

    val isEmpty get() = this == Profile()
}

enum class EligibilityStatus { ELIGIBLE, CHECK, NOT_ELIGIBLE }

/** One restriction found in the event text, and whether the profile meets it (null = can't tell). */
data class Restriction(val label: String, val quote: String, val ok: Boolean?)

data class EligibilityResult(val status: EligibilityStatus, val restrictions: List<Restriction>) {
    val summary: String get() = when (status) {
        EligibilityStatus.ELIGIBLE -> if (restrictions.isEmpty()) "No restrictions found" else "You meet the listed requirements"
        EligibilityStatus.CHECK -> "Check: " + restrictions.filter { it.ok != true }.joinToString(", ") { it.label }
        EligibilityStatus.NOT_ELIGIBLE -> "Not open to you: " + restrictions.filter { it.ok == false }.joinToString(", ") { it.label }
    }
}

/**
 * Reads who an event is open to from its title and description, and compares it with the profile.
 * Plain rules, so every verdict quotes the sentence it is based on.
 */
object EligibilityChecker {
    private val opt = RegexOption.IGNORE_CASE
    private val unis = mapOf(
        "NTU" to Regex("\\b(ntu|nanyang technological university)\\b", opt),
        "NUS" to Regex("\\b(nus|national university of singapore)\\b", opt),
        "SMU" to Regex("\\b(smu|singapore management university)\\b", opt),
        "SUTD" to Regex("\\b(sutd|singapore university of technology and design)\\b", opt),
        "SIT" to Regex("\\b(sit|singapore institute of technology)\\b", opt),
        "SUSS" to Regex("\\b(suss|singapore university of social sciences)\\b", opt),
    )
    private val exclusive = Regex("\\b(only|exclusive(ly)?|open to|restricted to|limited to|must be|eligible|reserved for|for current|matriculated)\\b", opt)
    private val studentWord = Regex("\\b(students?|undergrad\\w*|staff|alumni|community|members?)\\b", opt)

    private val citizensOnly = Regex("\\b(singapore(an)? citizens? only|only (open to )?singapore(an)? citizens?|singapore citizenship (is )?required)\\b", opt)
    private val citizensPr = Regex("\\b(singapore(ans?| citizens?)\\s*(and|&|/|or)\\s*(singapore )?(prs?|permanent residents?))|(sc\\s*/\\s*pr)|(open to (local|singaporean) students)|(singaporeans? only)\\b", opt)

    private val yearAbove = Regex("\\byear\\s*([1-5])\\s*(students?\\s*)?(and|&|or)\\s*(above|beyond|onwards|later|higher)\\b|\\byear\\s*([1-5])\\s*(onwards|\\+)", opt)
    private val yearRange = Regex("\\byear\\s*([1-5])\\s*(?:-|–|to|and|&|or|/)\\s*(?:year\\s*)?([1-5])\\s*(?:students|undergrad\\w*)", opt)
    private val yearSingle = Regex("\\b(?:only\\s+)?year\\s*([1-5])\\s+(?:students|undergrad\\w*)\\s+only\\b|\\bonly\\s+(?:for\\s+)?year\\s*([1-5])\\b", opt)
    private val finalYear = Regex("\\b(final[- ]year|graduating) (students|undergrad\\w*)\\b", opt)
    private val penultimate = Regex("\\bpenultimate[- ]year\\b", opt)
    private val firstYear = Regex("\\b(freshm[ae]n|freshies|first[- ]year students)\\b( only)?", opt)

    private val gradYears = Regex("\\b(?:graduating|graduate|graduation|class of|grads?)\\b[^.\\n]{0,30}?\\b(20[2-4]\\d)\\b(?:\\s*(?:-|–|to|and|or|/)\\s*(20[2-4]\\d))?", opt)

    private val ageRange = Regex("\\baged?\\s*(?:between\\s*)?(\\d{2})\\s*(?:-|–|to|and)\\s*(\\d{2})\\b", opt)
    private val ageMin = Regex("\\b(\\d{2})\\s*(?:years?(?: old)?)?\\s*(?:and|or)\\s*(?:above|older)\\b|\\b(\\d{2})\\+|\\baged? (\\d{2}) and above\\b", opt)
    private val ageMax = Regex("\\b(?:below|under|aged? up to|not older than)\\s*(?:the age of\\s*)?(\\d{2})\\b|\\b(\\d{2})\\s*(?:years?(?: old)?)?\\s*(?:and|or)\\s*(?:below|younger)\\b", opt)

    private val womenOnly = Regex("\\b(women[- ]only|female[- ]only|only for (women|females|ladies)|ladies only|for (women|female) (students|founders|engineers|in tech)|women in (tech|ai|stem|data|engineering)|female identifying|she\\+?/her)\\b", opt)
    private val postgradOnly = Regex("\\b(postgrad\\w* (students )?only|phd (students|candidates) only|only (open to )?(phd|postgrad\\w*|master'?s) (students|candidates))\\b", opt)
    private val undergradOnly = Regex("\\b(undergrad\\w* only|only (open to )?undergrad\\w*)\\b", opt)
    private val inviteOnly = Regex("\\b(invite[- ]only|by invitation( only)?|invitation[- ]only|closed[- ]door|members[- ]only)\\b", opt)
    private val alumniOnly = Regex("\\balumni only\\b", opt)

    private val fields = mapOf(
        "computing" to listOf("computing", "computer science", "computer engineering", "information systems", "data science", "software", "cs", "ccds", "scse"),
        "engineering" to listOf("engineering", "engineer"),
        "stem" to listOf("stem", "science", "engineering", "computing", "computer", "mathematics", "physics", "data"),
        "business" to listOf("business", "accountancy", "accounting", "finance", "economics", "nbs"),
        "law" to listOf("law"),
        "medicine" to listOf("medicine", "medical"),
        "design" to listOf("design", "art", "adm"),
    )
    private val fieldOnly = Regex("\\b(?:only (?:open to |for )?)?(computing|computer science|engineering|stem|business|law|medicine|medical|design)\\s+(?:students|undergrad\\w*|majors)\\s*only\\b|\\bonly (?:open to |for )(computing|computer science|engineering|stem|business|law|medicine|design) (?:students|undergrad\\w*|majors)\\b|\\bopen to (computing|computer science|engineering|stem|business|law|design) (?:students|undergrad\\w*|majors)\\b", opt)

    fun check(e: Event, p: Profile, nowYear: Int = java.time.LocalDate.now(SGT).year): EligibilityResult {
        val text = (e.title + ".\n" + e.description).replace(Regex("\\s+"), " ")
        val sentences = text.split(Regex("(?<=[.!?])\\s+|\\s*\\n+\\s*|\\s+[•·|]\\s+")).filter { it.isNotBlank() }
        val out = mutableListOf<Restriction>()
        /** A short, readable quote: whitespace tidied, cut around the words that matter, with "…" where it was cut. */
        fun quote(s: String, around: Regex? = null): String {
            val t = s.replace(Regex("\\s+"), " ").trim()
            if (t.length <= 160) return t
            val at = around?.find(t)?.range?.first ?: 0
            val from = (at - 60).coerceAtLeast(0)
            val to = (from + 160).coerceAtMost(t.length)
            return (if (from > 0) "…" else "") + t.substring(from, to).trim() + (if (to < t.length) "…" else "")
        }

        // University
        for (s in sentences) {
            if (!exclusive.containsMatchIn(s) || !studentWord.containsMatchIn(s)) continue
            val named = unis.filterValues { it.containsMatchIn(s) }.keys
            if (named.isEmpty() || named.size > 3) continue
            val ok = p.university?.let { u -> named.any { k -> k.equals(u.trim(), true) || unis.getValue(k).containsMatchIn(u) } }
            out += Restriction("${named.joinToString("/")} students", quote(s), ok)
            break
        }
        // Citizenship
        sentences.firstOrNull { citizensOnly.containsMatchIn(it) }?.let { s ->
            out += Restriction("Singapore Citizens only", quote(s), p.citizenship?.let { it == Citizenship.SINGAPOREAN })
        } ?: sentences.firstOrNull { citizensPr.containsMatchIn(it) }?.let { s ->
            out += Restriction("Singapore Citizens and Permanent Residents only", quote(s), p.citizenship?.let { it == Citizenship.SINGAPOREAN || it == Citizenship.PR })
        }
        // Year of study
        val y = p.yearOfStudy
        sentences.firstNotNullOfOrNull { s -> yearAbove.find(s)?.let { s to it } }?.let { (s, m) ->
            val min = (m.groupValues[1].ifEmpty { m.groupValues[5] }).toInt()
            out += Restriction("Year $min and above", quote(s), y?.let { it >= min })
        } ?: sentences.firstNotNullOfOrNull { s -> yearRange.find(s)?.let { s to it } }?.let { (s, m) ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
            out += Restriction("Year $a to $b", quote(s), y?.let { it in minOf(a, b)..maxOf(a, b) })
        } ?: sentences.firstNotNullOfOrNull { s -> yearSingle.find(s)?.let { s to it } }?.let { (s, m) ->
            val n = m.groupValues[1].ifEmpty { m.groupValues[2] }.toInt()
            out += Restriction("Year $n only", quote(s), y?.let { it == n })
        }
        sentences.firstOrNull { finalYear.containsMatchIn(it) }?.let { s ->
            out += Restriction("Final-year students", quote(s), y?.let { it >= p.courseYears })
        }
        sentences.firstOrNull { penultimate.containsMatchIn(it) }?.let { s ->
            out += Restriction("Penultimate-year students", quote(s), y?.let { it == p.courseYears - 1 })
        }
        sentences.firstOrNull { firstYear.containsMatchIn(it) && exclusive.containsMatchIn(it) }?.let { s ->
            out += Restriction("First-year students", quote(s), y?.let { it == 1 })
        }
        // Graduation year (only when the sentence restricts, e.g. "graduating in 2027 or 2028")
        for (s in sentences) {
            val m = gradYears.find(s) ?: continue
            if (!Regex("graduat|class of|grads?", opt).containsMatchIn(m.value)) continue
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toIntOrNull() ?: a
            val (lo, hi) = minOf(a, b) to maxOf(a, b)
            if (hi < nowYear - 1) continue // a past date, e.g. "founded by a graduate in 2015"
            out += Restriction(if (lo == hi) "Graduating $lo" else "Graduating $lo to $hi", quote(s), p.gradYear?.let { it in lo..hi })
            break
        }
        // Age
        val age = p.birthYear?.let { nowYear - it }
        sentences.firstNotNullOfOrNull { s -> ageRange.find(s)?.let { s to it } }?.let { (s, m) ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt()
            if (a in 12..70 && b in 12..80 && b > a) out += Restriction("Age $a–$b", quote(s), age?.let { it in (a - 1)..b })
        }
        sentences.firstNotNullOfOrNull { s -> ageMin.find(s)?.let { s to it } }?.let { (s, m) ->
            val n = listOf(m.groupValues[1], m.groupValues[2], m.groupValues[3]).first { it.isNotEmpty() }.toInt()
            if (n in 13..65 && Regex("age|years|old|\\+", opt).containsMatchIn(m.value + s))
                out += Restriction("Age $n+", quote(s), age?.let { it >= n || it == n - 1 })
        }
        sentences.firstNotNullOfOrNull { s -> ageMax.find(s)?.let { s to it } }?.let { (s, m) ->
            val n = m.groupValues[1].ifEmpty { m.groupValues[2] }.toInt()
            if (n in 15..40 && Regex("\\bage|years|old|youth", opt).containsMatchIn(s))
                out += Restriction("Age up to $n", quote(s), age?.let { it <= n })
        }
        // Gender
        val strictRe = Regex("only|exclusive", opt)
        (sentences.firstOrNull { womenOnly.containsMatchIn(it) && strictRe.containsMatchIn(it) }
            ?: sentences.firstOrNull { womenOnly.containsMatchIn(it) })?.let { s ->
            val strict = strictRe.containsMatchIn(s)
            out += Restriction(if (strict) "Women only" else "Aimed at women", quote(s),
                when (p.gender) { Gender.FEMALE -> true; Gender.MALE -> if (strict) false else null; else -> null })
        }
        // Degree level
        sentences.firstOrNull { postgradOnly.containsMatchIn(it) }?.let { s ->
            out += Restriction("Postgraduates only", quote(s), if (p.isEmpty) null else p.postgraduate)
        }
        sentences.firstOrNull { undergradOnly.containsMatchIn(it) }?.let { s ->
            out += Restriction("Undergraduates only", quote(s), if (p.isEmpty) null else !p.postgraduate)
        }
        // Field of study: a mismatch is "check", not "no", because faculties are named many ways.
        sentences.firstNotNullOfOrNull { s -> fieldOnly.find(s)?.let { s to it } }?.let { (s, m) ->
            val f = listOf(m.groupValues[1], m.groupValues[2], m.groupValues[3]).first { it.isNotEmpty() }.lowercase()
            val key = when { f.startsWith("comput") -> "computing"; f == "medical" -> "medicine"; else -> f }
            val course = p.allCourses.lowercase().ifBlank { null }
            val ok = course?.let { c -> fields[key]?.any { c.contains(it) } }
            out += Restriction("${f.replaceFirstChar { it.uppercase() }} students", quote(s), if (ok == true) true else null)
        }
        // Invitation / members
        sentences.firstOrNull { inviteOnly.containsMatchIn(it) }?.let { s -> out += Restriction("Invite or members only", quote(s, inviteOnly), null) }
        sentences.firstOrNull { alumniOnly.containsMatchIn(it) }?.let { s -> out += Restriction("Alumni only", quote(s, alumniOnly), false) }
        if (e.registration == RegStatus.APPROVAL_REQUIRED) out += Restriction("Host approves each guest", "The organiser approves each registration", null)

        val status = when {
            out.any { it.ok == false } -> EligibilityStatus.NOT_ELIGIBLE
            out.any { it.ok == null } -> EligibilityStatus.CHECK
            else -> EligibilityStatus.ELIGIBLE
        }
        return EligibilityResult(status, out)
    }
}
