package sg.eventradar.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EligibilityTest {
    private val me = Profile(
        university = "NTU", yearOfStudy = 1, course = "Computer Science",
        citizenship = Citizenship.FOREIGNER, birthYear = 2007, gradYear = 2030, gender = Gender.MALE,
    )
    private fun ev(title: String, desc: String = "", reg: RegStatus = RegStatus.OPEN) =
        Event(id = title, title = title, description = desc, url = "https://x", registration = reg)
    private fun check(title: String, desc: String = "", p: Profile = me) = EligibilityChecker.check(ev(title, desc), p, nowYear = 2026)

    @Test fun `no restrictions means eligible`() {
        val r = check("AI meetup", "Join builders for talks and pizza.")
        assertEquals(EligibilityStatus.ELIGIBLE, r.status)
        assertTrue(r.restrictions.isEmpty())
    }

    @Test fun `other university only`() {
        val r = check("Career fair", "This event is open to NUS students only. Bring your matric card.")
        assertEquals(EligibilityStatus.NOT_ELIGIBLE, r.status)
        assertEquals("NUS students", r.restrictions[0].label)
        assertEquals(EligibilityStatus.ELIGIBLE, check("Career fair", "Exclusively for NTU students.").status)
    }

    @Test fun citizenship() {
        assertEquals(EligibilityStatus.NOT_ELIGIBLE, check("Govt internship talk", "Open to Singaporeans and PRs.").status)
        assertEquals(EligibilityStatus.ELIGIBLE, check("Govt internship talk", "Open to Singaporeans and PRs.", me.copy(citizenship = Citizenship.PR)).status)
        assertEquals(EligibilityStatus.NOT_ELIGIBLE, check("Scholarship tea", "Singapore citizens only.", me.copy(citizenship = Citizenship.PR)).status)
    }

    @Test fun `year of study`() {
        assertEquals(EligibilityStatus.NOT_ELIGIBLE, check("Internship fair", "For Year 2 and above students.").status)
        assertEquals(EligibilityStatus.NOT_ELIGIBLE, check("Graduate programme talk", "Final-year students are welcome to apply.").status)
        assertEquals(EligibilityStatus.NOT_ELIGIBLE, check("Summer internships", "We are looking for penultimate-year students.").status)
        assertEquals(EligibilityStatus.ELIGIBLE, check("Summer internships", "We are looking for penultimate-year students.", me.copy(yearOfStudy = 3)).status)
    }

    @Test fun `graduation year`() {
        assertEquals(EligibilityStatus.NOT_ELIGIBLE, check("Grad roles", "Candidates graduating in 2027 or 2028 should apply.").status)
        assertEquals(EligibilityStatus.ELIGIBLE, check("Our story", "Founded by an NTU graduate in 2015.").status)
    }

    @Test fun `age and gender`() {
        assertEquals(EligibilityStatus.ELIGIBLE, check("Youth summit", "For youths aged 17 to 25.").status)
        assertEquals(EligibilityStatus.NOT_ELIGIBLE, check("Women in Tech mixer", "This is a women-only event.").status)
        assertEquals(EligibilityStatus.CHECK, check("Women in AI talk", "Celebrating women in AI.").status)
    }

    @Test fun `missing profile means check`() {
        val r = check("Career fair", "Open to NUS students only.", Profile())
        assertEquals(EligibilityStatus.CHECK, r.status)
    }

    @Test fun `field and approval are soft`() {
        assertEquals(EligibilityStatus.ELIGIBLE, check("Hackathon", "Open to computing students.").status)
        assertEquals(EligibilityStatus.CHECK, check("Moot court", "Law students only.").status)
        val r = EligibilityChecker.check(ev("Founders dinner", reg = RegStatus.APPROVAL_REQUIRED), me, 2026)
        assertEquals(EligibilityStatus.CHECK, r.status)
    }
}
