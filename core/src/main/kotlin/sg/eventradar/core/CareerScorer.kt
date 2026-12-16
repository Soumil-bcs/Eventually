package sg.eventradar.core

/**
 * Scores how much an event helps a university student's employability (0..100), explains why,
 * and writes a preparation checklist. Pure keyword rules: transparent, free to run and testable.
 */
object CareerScorer {
    val TOPICS: List<String> get() = topicRules.keys.toList()

    /** Score bands shown in the app. */
    const val TOP = 50
    const val GOOD = 30
    const val MIN_SHOWN = 20

    private class Rule(val type: GainType, val weight: Int, val reason: String, vararg words: String) {
        val regex = Regex("\\b(" + words.joinToString("|") + ")\\b", RegexOption.IGNORE_CASE)
    }

    private val rules = listOf(
        Rule(GainType.HIRING, 40, "Employers are recruiting, or it's a career fair",
            "career fairs?", "job fairs?", "hiring", "we'?re hiring", "recruit(?:ing|ment|ers?)?", "internships?", "intern",
            "graduate (?:programme|program|roles?)", "talent (?:day|fair|showcase|acquisition)", "open house", "careers? (?:talk|day|night|fest|week|expo)",
            "job openings?", "employers?", "headhunt\\w*", "placement", "attachment", "industry attachment"),
        Rule(GainType.MENTORSHIP, 28, "Career advice, mentoring or reviews",
            "mentor(?:s|ship|ing)?", "office hours", "coffee chats?", "resume (?:review|clinic|workshop)", "cv (?:review|clinic)",
            "mock interviews?", "interview (?:prep|tips|skills)", "portfolio review", "linkedin", "career (?:advice|coaching|guidance|clinic)",
            "personal branding", "ask me anything", "ama"),
        Rule(GainType.COMPETITION, 30, "A hackathon or competition looks strong on a résumé",
            "hackathons?", "hack ?days?", "hack(?:sprint|athon)", "datathon", "ideathon", "buildathon", "game ?jam", "ctf", "capture the flag",
            "competitions?", "(?:coding|case|innovation|data|ai|design|business|tech|pitch|startup|product|hackathon|security|cyber) challenges?",
            "pitch(?:ing)? (?:competition|night|day)", "case competition", "prize pool", "demo day"),
        Rule(GainType.SKILLS, 22, "You build skills hands-on",
            "workshops?", "hands-on", "bootcamp", "masterclass", "tutorial", "codelab", "study jam", "build (?:with|session|night|day)",
            "training", "certification", "certificate", "course", "crash course", "live coding", "coding session", "learn to", "lab"),
        Rule(GainType.INDUSTRY, 16, "Talks by people working in the industry",
            "talks?", "tech talk", "panel", "panel discussion", "fireside chat", "keynote", "conference", "summit", "symposium", "seminar",
            "webinar", "lecture", "sharing session", "speakers?", "forum", "showcase", "expo", "convention", "tech week"),
        Rule(GainType.NETWORKING, 14, "Meet people in the industry",
            "networking", "meetups?", "mixer", "community night", "founders?", "startups?", "connect with", "meet (?:the|fellow)",
            "builders?", "community", "people in tech", "professionals"),
        Rule(GainType.CREDITS, 10, "Free credits, tools or perks",
            "credits?", "free api", "api credits", "free tier", "swag", "vouchers?", "free subscription", "perks"),
    )

    private val topicRules = mapOf(
        "Artificial intelligence and machine learning" to Regex("\\b(ai|a\\.i\\.|artificial intelligence|machine learning|ml|llms?|genai|generative|gpt|claude|openai|agents?|agentic|deep learning|computer vision|nlp|rag)\\b", RegexOption.IGNORE_CASE),
        "Software engineering" to Regex("\\b(software|developers?|devs?|engineering|coding|programming|hack(?:athon)?s?|hackers?|code|python|javascript|typescript|react|kotlin|java|golang|rust|open source|github|api|web ?dev|mobile|app development|devops|backend|frontend|full ?stack)\\b", RegexOption.IGNORE_CASE),
        "Data science and analytics" to Regex("\\b(data science|data engineering|analytics|data analyst|sql|big data|data)\\b", RegexOption.IGNORE_CASE),
        "Cloud computing" to Regex("\\b(cloud|aws|azure|gcp|google cloud|kubernetes|docker|serverless)\\b", RegexOption.IGNORE_CASE),
        "Cybersecurity" to Regex("\\b(cyber ?security|security|infosec|ctf|pentest\\w*|soc|blue team|red team)\\b", RegexOption.IGNORE_CASE),
        "Startups and product management" to Regex("\\b(startups?|founders?|entrepreneur\\w*|venture|vc|product management|product managers?|pm|go-to-market|incubator|accelerator)\\b", RegexOption.IGNORE_CASE),
        "Finance, fintech and quantitative trading" to Regex("\\b(fintech|quant\\w*|trading|banking|finance|investment|investing|private equity|venture capital|asset management|wealth management|equity research|cfa|blockchain|web3|crypto)\\b", RegexOption.IGNORE_CASE),
        "Design and user experience" to Regex("\\b(ux|ui|product design|figma|design thinking)\\b", RegexOption.IGNORE_CASE),
        "Business and consulting" to Regex("\\b(consult\\w*|business strategy|business analys\\w*|management|operations|supply chain|logistics|strategy|case (?:competition|challenge|interview)s?|mba|corporate|business school)\\b", RegexOption.IGNORE_CASE),
        "Marketing and communications" to Regex("\\b(marketing|branding|brand|advertising|public relations|pr|social media|content creat\\w*|copywriting|communications|growth)\\b", RegexOption.IGNORE_CASE),
        "Accounting and audit" to Regex("\\b(accounting|accountancy|audit\\w*|tax|big four|big 4|cpa|acca)\\b", RegexOption.IGNORE_CASE),
        "Law and legal careers" to Regex("\\b(law|legal|lawyers?|litigation|legal tech|compliance|regulat\\w*)\\b", RegexOption.IGNORE_CASE),
        "Public policy and government" to Regex("\\b(public policy|policy|government|public service|civil service|govtech|ministry|diplomac\\w*|international relations)\\b", RegexOption.IGNORE_CASE),
        "Healthcare and life sciences" to Regex("\\b(healthcare|health ?tech|medtech|biotech|life sciences|pharma\\w*|clinical|medical|biomedical)\\b", RegexOption.IGNORE_CASE),
        "Engineering and hardware" to Regex("\\b(hardware|robot\\w*|ros2?|mechatronics|automation|autonomous (?:systems|vehicles|robots)|electronics?|electrical engineering|semiconductors?|chips?|ic design|embedded|iot|internet of things|mechanical|civil engineering|structural engineering|chemical engineering|manufacturing|industry 4\\.0|3d printing|additive manufacturing|cad|aerospace|aviation|drones?|uavs?|quantum|photonics|batter(?:y|ies)|electric vehicles?)\\b", RegexOption.IGNORE_CASE),
        "Sustainability and energy" to Regex("\\b(sustainab\\w*|climate (?:tech|change|action|finance|policy)|esg|clean ?tech|renewables?|energy (?:sector|transition|industry|tech\\w*|storage|efficiency)|carbon (?:markets?|capture|accounting|credits?)|green (?:tech\\w*|finance|economy|jobs|buildings?))\\b", RegexOption.IGNORE_CASE),
        "Media, arts and humanities" to Regex("\\b(journalism|media|film|publishing|writing|humanities|history|philosophy|literature|museum|arts? (?:management|industry)|creative industr\\w*)\\b", RegexOption.IGNORE_CASE),
        "Education and social impact" to Regex("\\b(education|edtech|teaching|social impact|non-?profit|ngo|social enterprise|volunteer\\w*|community development)\\b", RegexOption.IGNORE_CASE),
    )

    private val studentRegex = Regex("\\b(students?|undergrad\\w*|university|uni|varsity|campus|ntu|nus|smu|sutd|sit|suss|youths?|fresh grads?|graduates?|early[- ]career|beginners?)\\b", RegexOption.IGNORE_CASE)

    /** Leisure events: heavily penalised unless they also have a strong career signal. */
    private val leisureRegex = Regex(
        "\\b(party|parties|concert|gig|yoga|pilates|meditation|wine|whisky|whiskey|beer|cocktails?|brunch|dating|singles|speed dating|karaoke|" +
            "run club|running club|hike|hikes|hiking|hikers?|trek|trekking|forest (?:walk|trail|hike|bathing|trek)s?|mud|muddy|nature walks?|nature lovers?|" +
            "gardening|gardeners?|green thumbs?|herbs|botanic\\w*|birdwatch\\w*|kayak\\w*|camping|picnics?|island hopping|" +
            "zumba|dance|clubbing|pickleball|badminton|tennis|futsal|cycling|bike ride|brompton|flowers?|floral|bouquets?|ikebana|miniature painting|painting class|rave|dj|tarot|astrology|pottery|art jam|candle making|terrarium|" +
            "kids|children|toddlers?|family day|parenting|bazaar|flea market|countdown|christmas party|movie night|board games?|" +
            "mahjong|mums?|moms?|mothers?|mummies|mummy|mommy|new parents|parents|babies|baby|pregnan\\w*|maternity|choir|singing|sing|sing-?along|retirees|seniors? club|knitting|crochet|cooking class|baking|" +
            "focus groups?|focus group discussions?|research participants?|participants (?:needed|wanted)|token of appreciation|paid (?:study|survey)|survey participants?|" +
            "mahjong|wellness retreat|sound bath|breathwork|fitness|bootcamp workout|marathon|cycling|religious|worship|church|prayer)\\b",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Words that tie an event to work, study or industry. An event with none of them (a hike, a gardening
     * day) can't be a career event, whatever else it happens to mention.
     */
    private val professionalRegex = Regex(
        "\\b(careers?|jobs?|intern\\w*|hiring|recruit\\w*|industry|professionals?|professional development|startups?|founders?|entrepreneur\\w*|" +
            "tech|technology|technologies|software|developers?|engineer\\w*|coding|code|programming|hack\\w*|data|analytics|ai|a\\.i\\.|" +
            "artificial intelligence|machine learning|llms?|product|business|finance|fintech|banking|consult\\w*|marketing|ux|ui|cloud|" +
            "cyber\\w*|security|research|science|policy|investors?|venture|resumes?|résumés?|cv|linkedin|portfolio|leadership|compan(?:y|ies)|" +
            "employers?|corporate|blockchain|web3|robotics|innovation|digital|devops|open source|github|api|workshop|bootcamp|conference|summit|" +
            "panel|webinar|seminar|talk by|speakers?|mentor\\w*|accounting|audit|legal|law firm|consulting|strategy|economics|healthcare|biotech|" +
            "medtech|design thinking|figma|journalism|publishing|media industry|competition|case competition|pitch)\\b",
        RegexOption.IGNORE_CASE,
    )

    /** Selling or MLM patterns that are not worth a student's time. */
    private val spamRegex = Regex("\\b(get rich|passive income|financial freedom|forex signals|mlm|wealth seminar|property investment seminar|trading secrets|unfranchise|amway|network marketing|multi-level marketing|be your own boss|ubp)\\b", RegexOption.IGNORE_CASE)

    fun score(e: Event): Event {
        val title = e.title
        val text = title + "\n" + e.description.take(4000) + "\n" + (e.organiser ?: "") + " " + e.hosts.joinToString(" ")
        val gains = mutableListOf<Gain>()
        var score = 0
        for (r in rules) {
            val inTitle = r.regex.find(title)
            val inBody = r.regex.find(text.substring(title.length))
            val inText = inTitle ?: inBody
            if (inText != null) {
                // Full weight when the title says it, a bonus when the description confirms it.
                val w = when {
                    inTitle != null && inBody != null -> (r.weight * 1.25).toInt()
                    inTitle != null -> r.weight
                    else -> (r.weight * 0.6).toInt()
                }
                score += w
                gains += Gain(r.type, "${r.reason} (\"${inText.value.lowercase()}\")")
            }
        }
        val topics = topicRules.filter { (_, re) -> re.containsMatchIn(text) }.keys.toList()
        score += minOf(topics.size, 2) * 6
        val forStudents = studentRegex.containsMatchIn(text)
        if (forStudents) score += 8

        val leisure = leisureRegex.findAll(title).count() * 2 + leisureRegex.findAll(text).count()
        val strongCareer = gains.any { it.type in setOf(GainType.HIRING, GainType.COMPETITION, GainType.MENTORSHIP, GainType.SKILLS) }
        if (leisure > 0) score -= if (strongCareer) 6 * minOf(leisure, 2) else 15 * minOf(leisure, 3)
        if (spamRegex.containsMatchIn(text)) score -= 50
        if (e.registration == RegStatus.CANCELLED) score = 0
        // Popularity is a weak signal of quality.
        e.guestCount?.let { if (it >= 100) score += 4 else if (it >= 40) score += 2 }

        var final = score.coerceIn(0, 100)
        // No link to work or industry at all: never shown as a career event.
        if (!professionalRegex.containsMatchIn(text)) final = minOf(final, MIN_SHOWN - 1)
        // Flagship events on the hand-picked watchlist (Hack&Roll, HackoMania...) are always worth a look.
        if (e.sources.any { it.sourceId == "watchlist" }) final = maxOf(final, TOP + 8)
        return e.copy(score = final, gains = gains.sortedBy { it.type.ordinal }, topics = topics, forStudents = forStudents, prep = prep(e, gains))
    }

    private fun prep(e: Event, gains: List<Gain>): List<String> {
        val types = gains.map { it.type }.toSet()
        val out = mutableListOf<String>()
        if (e.registration == RegStatus.APPROVAL_REQUIRED) out += "The host approves each guest, so apply early and fill in the form properly. Say what you study and why you want to attend."
        if (e.registration == RegStatus.NEAR_CAPACITY) out += "It's almost full, so register now."
        if (e.registration == RegStatus.SOLD_OUT || e.registration == RegStatus.WAITLIST) out += "It's full. Join the waitlist and check again the day before, because places often open up."
        if (GainType.HIRING in types) {
            out += "Update your résumé. Bring a few printed copies and keep a PDF on your phone."
            out += "Find out which companies are attending and choose 3 to talk to. Read their careers pages and internship roles."
            out += "Prepare a 30-second introduction: who you are, what you've built and which roles you want."
        }
        if (GainType.MENTORSHIP in types) out += "Write down 2 or 3 specific questions, for example about your résumé, projects or internship search, and bring your résumé."
        if (GainType.COMPETITION in types) {
            out += "Check the team size, who can enter and the registration deadline. Find teammates early."
            out += "Set up your laptop and tools beforehand. A past project or GitHub link helps when forming teams."
        }
        if (GainType.SKILLS in types) out += "Bring a charged laptop and its charger. Install any tools listed in the description before you arrive."
        if (GainType.INDUSTRY in types) out += "Read up on the speakers and prepare one good question. It's an easy way to start a conversation afterwards."
        if (GainType.NETWORKING in types || GainType.HIRING in types) out += "Have your LinkedIn QR code ready, and connect with the people you meet on the same day with a short note."
        if (GainType.CREDITS in types) out += "Sign up with the email address you want the credits or perks sent to, and read how to claim them."
        if (!e.isOnline && e.startMs != null) out += "Plan your route and aim to arrive 10 minutes early. The first and last 15 minutes are the best time to talk to people."
        return out
    }
}
