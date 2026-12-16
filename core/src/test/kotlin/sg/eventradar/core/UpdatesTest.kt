package sg.eventradar.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdatesTest {
    private fun fixture() = javaClass.getResource("/github-latest-release.json")!!.readText()

    @Test
    fun readsTheRealLatestRelease() {
        val r = assertNotNull(Updates.parse(fixture()))
        assertEquals("0.1.22", r.version)
        assertTrue(r.apkUrl.endsWith("Eventually-0.1.22.apk"))
        assertTrue((r.sizeBytes ?: 0) > 1_000_000)
        assertTrue(r.changes.isEmpty(), "the generic build line is not a change: ${r.changes}")
    }

    @Test
    fun comparesVersionsNumberByNumber() {
        assertTrue(Updates.isNewer("0.1.23", "0.1.22"))
        assertTrue(Updates.isNewer("0.1.100", "0.1.99"))
        assertTrue(Updates.isNewer("v0.2.0", "0.1.99"))
        assertFalse(Updates.isNewer("0.1.22", "0.1.22"))
        assertFalse(Updates.isNewer("0.1.9", "0.1.22"))
        assertFalse(Updates.isNewer("nonsense", "0.1.22"))
    }

    @Test
    fun noAppFileMeansNoUpdate() {
        assertNull(Updates.parse("""{"tag_name":"v0.1.30","assets":[{"name":"notes.txt","browser_download_url":"u"}]}"""))
    }

    @Test
    fun releaseNotesBecomePlainLines() {
        val notes = "## What's new\n- Full day and month names everywhere [skip ci]\n- Date colours run from green to blue\n\nBuilt from abc1234."
        assertEquals(listOf("Full day and month names everywhere", "Date colours run from green to blue"), Updates.changes(notes))
    }
}
