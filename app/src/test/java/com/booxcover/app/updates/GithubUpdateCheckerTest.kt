package com.booxcover.app.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class GithubUpdateCheckerTest {

    @Test
    fun `compares semver and pre-release tags accurately`() {
        assertEquals(0, GithubUpdateChecker.compareReleaseVersions("0.7.0-alpha", "v0.7.0-alpha"))
        assertTrue(GithubUpdateChecker.compareReleaseVersions("0.7.0-alpha", "v0.7.0") < 0)
        assertTrue(GithubUpdateChecker.compareReleaseVersions("0.7.0-alpha", "v0.7.1-alpha") < 0)
        assertTrue(GithubUpdateChecker.compareReleaseVersions("0.7.0-alpha", "v0.8.0") < 0)
        assertTrue(GithubUpdateChecker.compareReleaseVersions("0.7.0-alpha", "v0.7.0-beta") < 0)
        assertTrue(GithubUpdateChecker.compareReleaseVersions("0.7.0-alpha", "v0.6.1-alpha") > 0)
        assertTrue(GithubUpdateChecker.compareReleaseVersions("0.7.0", "v0.7.0-rc.1") > 0)
    }

    @Test
    fun `parses latest non-draft release from GitHub API array`() {
        val sampleJson = """
            [
              { "tag_name": "v0.8.0-draft", "draft": true, "html_url": "https://example.com/draft" },
              { "tag_name": "v0.7.1-alpha", "draft": false, "html_url": "https://github.com/naofunyan/BooxCover/releases/tag/v0.7.1-alpha" }
            ]
        """.trimIndent()
        val parsed = GithubUpdateChecker.parseLatestReleaseFromJson(sampleJson)
        assertEquals(
            "v0.7.1-alpha" to "https://github.com/naofunyan/BooxCover/releases/tag/v0.7.1-alpha",
            parsed
        )
    }

    @Test
    fun `ignores nested author html_url and draft tokens inside release body`() {
        val sampleJson = """
            [
              {
                "author": {
                  "login": "naofunyan",
                  "html_url": "https://github.com/naofunyan"
                },
                "body": "Fixes \"draft\": true handling and adds assets.",
                "draft": false,
                "prerelease": false,
                "tag_name": "v0.9.0",
                "html_url": "https://github.com/naofunyan/BooxCover/releases/tag/v0.9.0",
                "assets": [
                  { "html_url": "https://github.com/naofunyan/BooxCover/releases/download/v0.9.0/app.apk" }
                ]
              }
            ]
        """.trimIndent()
        val parsed = GithubUpdateChecker.parseLatestReleaseFromJson(sampleJson, includePreReleases = false)
        assertEquals(
            "v0.9.0" to "https://github.com/naofunyan/BooxCover/releases/tag/v0.9.0",
            parsed
        )
    }

    @Test
    fun `skips prereleases for stable builds but includes them for prerelease builds`() {
        val sampleJson = """
            [
              {
                "tag_name": "v1.1.0-beta.1",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/naofunyan/BooxCover/releases/tag/v1.1.0-beta.1"
              },
              {
                "tag_name": "v1.0.2",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/naofunyan/BooxCover/releases/tag/v1.0.2"
              }
            ]
        """.trimIndent()

        val stableParsed = GithubUpdateChecker.parseLatestReleaseFromJson(sampleJson, includePreReleases = false)
        assertEquals(
            "v1.0.2" to "https://github.com/naofunyan/BooxCover/releases/tag/v1.0.2",
            stableParsed
        )

        val betaParsed = GithubUpdateChecker.parseLatestReleaseFromJson(sampleJson, includePreReleases = true)
        assertEquals(
            "v1.1.0-beta.1" to "https://github.com/naofunyan/BooxCover/releases/tag/v1.1.0-beta.1",
            betaParsed
        )
    }

    @Test
    fun `rejects untrusted or spoofed release URLs and falls back to static releases page`() {
        val expectedFallback = GithubUpdateChecker.RELEASES_PAGE_URL
        val badUrls = listOf(
            null,
            "",
            "http://github.com/naofunyan/BooxCover/releases/tag/v1.0.1",
            "https://evil.example/naofunyan/BooxCover/releases/tag/v1.0.1",
            "https://github.com.evil.example/naofunyan/BooxCover/releases/tag/v1.0.1",
            "https://github.com@evil.example/naofunyan/BooxCover/releases/tag/v1.0.1",
            "https://github.com:8443/naofunyan/BooxCover/releases/tag/v1.0.1",
            "https://github.com/attacker/BooxCover/releases/tag/v1.0.1",
            "https://github.com/naofunyan/BooxCover/releases/../../attacker/malware",
            "javascript:alert(1)"
        )
        for (url in badUrls) {
            assertEquals("Unsafe URL '$url' must fall back", expectedFallback, GithubUpdateChecker.sanitizeReleaseUrl(url))
        }

        val validUrl = "https://github.com/naofunyan/BooxCover/releases/tag/v1.2.0"
        assertEquals(validUrl, GithubUpdateChecker.sanitizeReleaseUrl(validUrl))

        val spoofedJson = """
            [
              { "tag_name": "v2.0.0", "draft": false, "html_url": "https://phishing.example/BooxCover.apk" }
            ]
        """.trimIndent()
        assertEquals("v2.0.0" to expectedFallback, GithubUpdateChecker.parseLatestReleaseFromJson(spoofedJson))
    }

    @Test
    fun `readBoundedUtf8 rejects oversized API responses`() {
        val okPayload = "hello".toByteArray(Charsets.UTF_8)
        assertEquals("hello", GithubUpdateChecker.readBoundedUtf8(ByteArrayInputStream(okPayload), maxBytes = 16))

        val oversized = ByteArray(1024) { 'A'.code.toByte() }
        try {
            GithubUpdateChecker.readBoundedUtf8(ByteArrayInputStream(oversized), maxBytes = 128)
            fail("Expected IOException when response exceeds maxBytes")
        } catch (_: IOException) {
            // Expected
        }
    }
}
