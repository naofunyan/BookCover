package com.naofunyan.bookcover.telemetry

import com.naofunyan.bookcover.BuildConfig
import io.sentry.SentryEvent
import io.sentry.protocol.Device
import io.sentry.protocol.Message
import io.sentry.protocol.User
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
    fun `environment name separates flavor and build type`() {
        assertEquals("github-release", CrashReporter.resolveEnvironmentName("github", "release"))
        assertEquals("github-debug", CrashReporter.resolveEnvironmentName("github", "debug"))
        assertEquals("play-release", CrashReporter.resolveEnvironmentName("play", "release"))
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

    @Test
    fun `scrubs book titles, uuids, user identity, and device identifiers from Sentry events`() {
        val raw = "evaluateAndSync: book='Secret Memoir', uuid=abc-123-def at /storage/emulated/0/Books/memoir.epub"
        val scrubbed = CrashReporter.scrubText(raw)!!
        assertFalse(scrubbed.contains("Secret Memoir"))
        assertFalse(scrubbed.contains("abc-123-def"))
        assertFalse(scrubbed.contains("/storage/emulated/0"))
        assertEquals(
            "evaluateAndSync: book=<redacted-title>, uuid=<redacted-id> at <redacted-path>",
            scrubbed
        )

        val event = SentryEvent().apply {
            user = User().apply {
                id = "user-42"
                email = "reader@example.com"
            }
            serverName = "readers-boox"
            contexts.setDevice(Device().apply {
                name = "Alice's Boox Go"
                id = "device-id-99"
                model = "GoColor7"
            })
            message = Message().apply {
                message = "Sync failed for title=\"Private Diary\" path=/data/user/0/secret.db"
            }
        }

        val cleaned = CrashReporter.scrubPrivacyData(event)
        assertNull(cleaned.user)
        assertNull(cleaned.serverName)
        assertNull(cleaned.contexts.device?.name)
        assertNull(cleaned.contexts.device?.id)
        assertEquals("GoColor7", cleaned.contexts.device?.model)
        assertFalse(cleaned.message?.message.orEmpty().contains("Private Diary"))
        assertFalse(cleaned.message?.message.orEmpty().contains("/data/user/0"))
    }
}
