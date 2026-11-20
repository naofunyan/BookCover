package com.booxcover.app.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CrashReporterTest {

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
}
