package sg.eventradar.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PacingTest {
    private fun at(iso: String) = Dates.parse(iso)!!.ms

    @Test
    fun nightPauseFollowsSingaporeTime() {
        assertTrue(Pacing.inQuietHours(at("2026-12-17T03:00:00+08:00"), 1, 7))
        assertTrue(Pacing.inQuietHours(at("2026-12-17T01:00:00+08:00"), 1, 7))
        assertFalse(Pacing.inQuietHours(at("2026-12-17T07:00:00+08:00"), 1, 7))
        assertFalse(Pacing.inQuietHours(at("2026-12-17T00:59:00+08:00"), 1, 7))
        assertFalse(Pacing.inQuietHours(at("2026-12-17T14:00:00+08:00"), 1, 7))
    }

    @Test
    fun nightPauseCanCrossMidnight() {
        assertTrue(Pacing.inQuietHours(at("2026-12-17T23:30:00+08:00"), 23, 7))
        assertTrue(Pacing.inQuietHours(at("2026-12-17T02:00:00+08:00"), 23, 7))
        assertFalse(Pacing.inQuietHours(at("2026-12-17T12:00:00+08:00"), 23, 7))
        assertFalse(Pacing.inQuietHours(at("2026-12-17T12:00:00+08:00"), 5, 5))
    }

    @Test
    fun batterySaverWaitsFiveHours() {
        val now = at("2026-12-17T15:00:00+08:00")
        assertEquals("battery saver", Pacing.skipReason(now, now - 4 * 3_600_000L, batterySaver = true, nightPause = true, quietStart = 1, quietEnd = 7))
        assertNull(Pacing.skipReason(now, now - 5 * 3_600_000L, batterySaver = true, nightPause = true, quietStart = 1, quietEnd = 7))
        assertNull(Pacing.skipReason(now, now - 10 * 60_000L, batterySaver = false, nightPause = true, quietStart = 1, quietEnd = 7))
        assertEquals("night pause", Pacing.skipReason(at("2026-12-17T03:00:00+08:00"), 0, batterySaver = false, nightPause = true, quietStart = 1, quietEnd = 7))
        assertNull(Pacing.skipReason(at("2026-12-17T03:00:00+08:00"), 0, batterySaver = false, nightPause = false, quietStart = 1, quietEnd = 7))
    }

    @Test
    fun hourNames() {
        assertEquals("12 AM", Pacing.hourText(0)); assertEquals("1 AM", Pacing.hourText(1)); assertEquals("12 PM", Pacing.hourText(12)); assertEquals("11 PM", Pacing.hourText(23))
    }
}
