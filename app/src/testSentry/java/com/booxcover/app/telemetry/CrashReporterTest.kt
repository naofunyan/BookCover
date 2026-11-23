package com.booxcover.app.telemetry

import com.booxcover.app.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashReporterTest {

    @Test
    fun `crash reporting is supported on sentry-enabled flavors`() {
        assertTrue(CrashReporter.isSupported)
        assertTrue(
            "Expected github or play flavor, got ${BuildConfig.FLAVOR_DISTRIBUTION}",
            BuildConfig.FLAVOR_DISTRIBUTION in setOf("github", "play")
        )
    }

    @Test
    fun `scrubs storage paths containing spaces and book filenames`() {
        val raw = "Failed to open /storage/emulated/0/Books/The Great Gatsby (2024).epub due to IO error"
        val scrubbed = CrashReporter.scrubText(raw)!!
        assertFalse(scrubbed.contains("The Great Gatsby"))
        assertFalse(scrubbed.contains("/storage/emulated/0"))
        assertEquals("Failed to open <redacted-path> due to IO error", scrubbed)
    }

    @Test
    fun `scrubs content uris and plain paths`() {
        val raw = "URI content://com.android.externalstorage.documents/tree/primary%3ABooks failed at /sdcard/Pictures/cover.png"
        val scrubbed = CrashReporter.scrubText(raw)!!
        assertEquals("URI <redacted-uri> failed at <redacted-path>", scrubbed)
    }

    @Test
    fun `scrubs removable sd card pdf and cbz filenames and file uris`() {
        val raw = "Error reading file:///storage/4A21-0000/Manga/One Piece Vol 1.cbz and /storage/4A21-0000/Docs/My Secret Notes.pdf"
        val scrubbed = CrashReporter.scrubText(raw)!!
        assertFalse(scrubbed.contains("4A21-0000"))
        assertFalse(scrubbed.contains("My Secret Notes"))
        assertTrue(scrubbed.contains("<redacted-uri>"))
        assertTrue(scrubbed.contains("<redacted-path>"))
    }

    @Test
    fun `handles null and blank strings safely`() {
        assertNull(CrashReporter.scrubText(null))
        assertEquals("", CrashReporter.scrubText(""))
        assertEquals("   ", CrashReporter.scrubText("   "))
    }
}
