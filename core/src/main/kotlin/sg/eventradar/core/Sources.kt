package sg.eventradar.core

/**
 * Built-in sources. Everything here is a public page or feed that needs no login.
 * Sources that are cheap and change fast (Luma) are checked every run; web pages less often.
 */
object DefaultSources {
    private const val EB = "https://www.eventbrite.sg/d/singapore--singapore"
    private const val MU = "https://www.meetup.com/find/?location=sg--Singapore&source=EVENTS&keywords="

    val all: List<SourceConfig> = listOf(
        SourceConfig(
            id = "luma-sg", name = "Luma: Singapore", kind = SourceKind.LUMA_CITY, url = "singapore",
            queries = listOf("career", "hiring", "internship", "AI", "hackathon", "workshop", "startup", "founders", "developer", "data", "tech talk", "networking", "product", "cybersecurity", "fintech", "students", "consulting", "marketing", "finance", "policy", "design", "sustainability", "healthcare", "law", "business", "case competition", "investment", "banking", "robotics", "engineering", "hardware", "semiconductor", "IoT", "manufacturing", "drones", "electronics", "quantum"),
            everyMinutes = 15, note = "Every public Luma event in Singapore, plus targeted searches.",
        ),
        SourceConfig("luma-lorong-ai", "Luma: Lorong AI", SourceKind.LUMA_CALENDAR, "lorong-ai", everyMinutes = 30, note = "AI community hub at one-north."),
        SourceConfig("luma-claudesg", "Luma: Claude SG Community", SourceKind.LUMA_CALENDAR, "claudesg", everyMinutes = 30),
        SourceConfig("luma-aibotbuilders", "Luma: AI Bot Builders SG", SourceKind.LUMA_CALENDAR, "aibotbuilderssg", everyMinutes = 30),
        SourceConfig(
            "luma-followed", "Luma: organisers found automatically", SourceKind.LUMA_FOLLOWED_CALENDARS, everyMinutes = 15,
            note = "Every organiser behind a career-relevant Singapore event is followed, so their next event is caught even before it is listed publicly.",
        ),
        SourceConfig(
            "meetup", "Meetup: Singapore", SourceKind.MEETUP_SEARCH, MU + "career",
            queries = listOf("tech", "developer", "AI", "data", "startup", "networking", "cloud", "python", "product management", "cybersecurity", "marketing", "finance", "design", "sustainability", "entrepreneurship", "robotics", "engineering", "hardware", "IoT", "electronics", "business", "investing").map { MU + it.replace(" ", "+") },
            everyMinutes = 60,
        ),
        SourceConfig(
            "eventbrite", "Eventbrite: Singapore", SourceKind.EVENTBRITE_SEARCH, "$EB/science-and-tech--events/",
            queries = listOf("$EB/business--events/", "$EB/career-fair/", "$EB/networking/", "$EB/internship/", "$EB/hackathon/", "$EB/tech-workshop/", "$EB/startup/", "$EB/career/", "$EB/robotics/", "$EB/engineering/", "$EB/case-competition/", "$EB/finance/"),
            everyMinutes = 60,
        ),
        SourceConfig("ntu", "NTU Computing (CCDS) events", SourceKind.HTML_LISTING, "https://www.ntu.edu.sg/computing/news-events/events", linkPattern = """ntu\.edu\.sg/computing/news-events/events/detail/20\d\d/\d\d/\d\d/.+""", everyMinutes = 180, note = "Talks, seminars and the CCDS Research Fest."),
        SourceConfig("ntu-innovates", "NTU Innovation & Entrepreneurship", SourceKind.HTML_LISTING, "https://www.ntu.edu.sg/innovates/news-events/events", linkPattern = """ntu\.edu\.sg/innovates/news-events/events/detail/.+""", everyMinutes = 360, note = "Startup and venture events."),
        // The NUS calendar feed (calfeed .ics) stopped updating in May 2025, so the upcoming list the calendar page loads is read instead.
        SourceConfig("nus", "NUS Computing events", SourceKind.HTML_LISTING, "https://events.comp.nus.edu.sg/getdata.php?refresh=1", linkPattern = """events\.comp\.nus\.edu\.sg/view/\d+""", everyMinutes = 180, note = "NUS School of Computing calendar: talks, career events and workshops."),
        // sis.smu.edu.sg sits behind a bot wall (Incapsula) even from home networks; the school moved its events to computing.smu.edu.sg.
        SourceConfig("smu", "SMU Computing events", SourceKind.HTML_LISTING, "https://computing.smu.edu.sg/events", linkPattern = """computing\.smu\.edu\.sg/events/[^?#]+""", everyMinutes = 180),
        // Business, engineering, robotics and other tech fields.
        SourceConfig("ntu-engineering", "NTU College of Engineering events", SourceKind.HTML_LISTING, "https://www.ntu.edu.sg/engineering/coe-events", linkPattern = """ntu\.edu\.sg/engineering/coe-events/detail/20\d\d/.+""", everyMinutes = 360),
        SourceConfig("ntu-mae", "NTU Mechanical and Aerospace Engineering events", SourceKind.HTML_LISTING, "https://www.ntu.edu.sg/mae/news-events/events", linkPattern = """ntu\.edu\.sg/mae/news-events/events/detail/20\d\d/.+""", note = "Robotics, manufacturing and aerospace seminars.", everyMinutes = 360),
        SourceConfig("tg-cfasg", "Telegram: CFA Society Singapore", SourceKind.TELEGRAM, "https://t.me/s/cfasocietysingapore", everyMinutes = 360, note = "Finance and investment events."),
        SourceConfig("sginnovate", "SGInnovate", SourceKind.HTML_LISTING, "https://www.sginnovate.com/events", linkPattern = """sginnovate\.com/event/[^?#/]+""", everyMinutes = 180, note = "Deep tech and AI talks."),
        SourceConfig("govtech-stack", "GovTech STACK meetups", SourceKind.HTML_LISTING, "https://www.developer.tech.gov.sg/communities/events/stack-meetups/", note = "This site blocks cloud servers, so only the phone app can read it.", linkPattern = """developer\.tech\.gov\.sg/communities/events/(stack-meetups|conferences)/[a-z0-9-]+/?$|(meetup\.com|luma\.com|lu\.ma|eventbrite\.sg)/.+""", everyMinutes = 360),
        SourceConfig("govtech-events", "GovTech events", SourceKind.HTML_LISTING, "https://www.tech.gov.sg/events/", linkPattern = """tech\.gov\.sg/events/[^?#]+""", everyMinutes = 360),
        SourceConfig("devevents-meetups", "dev.events: Singapore meetups", SourceKind.HTML_LISTING, "https://dev.events/meetups/AS/SG/Singapore/tech", linkPattern = """dev\.events/meetups/[^?#]+-[a-z0-9]{6,}$""", everyMinutes = 180),
        SourceConfig("devevents-conf", "dev.events: Singapore conferences", SourceKind.HTML_LISTING, "https://dev.events/AS/SG/tech", linkPattern = """dev\.events/conferences/[^?#]+""", everyMinutes = 360),
        SourceConfig(
            "gdg-sg", "Google Developer Groups Singapore", SourceKind.BEVY, "https://gdg.community.dev/api/event_slim/for_chapter/495/?page_size=30&status=Live&include_cohosted_events=true&visible_on_parent_chapter_only=true&order=start_date",
            // GDG Cloud Singapore and the GDG on Campus chapters at NUS, NTU, SUTD, SMU, SIT and Nanyang Polytechnic.
            queries = listOf(526, 2858, 2885, 2881, 2872, 2861, 2864).map { "https://gdg.community.dev/api/event_slim/for_chapter/$it/?page_size=30&status=Live&include_cohosted_events=true&visible_on_parent_chapter_only=true&order=start_date" },
            everyMinutes = 360, note = "DevFest, Build with AI, monthly GDG meetups and the university GDG chapters."),
        SourceConfig(
            "watchlist", "Official sites of student hackathons & competitions", SourceKind.WATCH_PAGES, everyMinutes = 360,
            queries = listOf(
                "https://hacknroll.org/",
                "https://hackomania2027.geekshacking.com/",
                "https://dlweek.com/",
                "https://yai.sg/",
            ),
            note = "Big recurring events that only announce on their own site, e.g. Hack&Roll.",
        ),
        SourceConfig("tg-hackathonsinsg", "Telegram: Hackathons in SG", SourceKind.TELEGRAM, "https://t.me/s/hackathonsinsg", everyMinutes = 120),
        SourceConfig("tg-nushackers", "Telegram: NUS Hackers", SourceKind.TELEGRAM, "https://t.me/s/nushackers", everyMinutes = 120),
        SourceConfig("peatix", "Peatix: Singapore", SourceKind.HTML_LISTING, "https://peatix.com/search?country=SG&q=career", linkPattern = """peatix\.com/event/\d+""", everyMinutes = 180, enabled = false, note = "Peatix search only works inside a browser, so it is off."),
    )
}
