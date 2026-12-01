package com.naofunyan.bookcover.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun `parses latest non-draft release with github apk asset, checksum, and cleaned notes`() {
        val sampleJson = """
            [
              { "tag_name": "v0.8.0-draft", "draft": true, "html_url": "https://example.com/draft" },
              {
                "tag_name": "v1.1.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/naofunyan/BookCover/releases/tag/v1.1.0",
                "body": "### Verification\n- **APK Signing Certificate SHA-256:** `AABB`\n- **Checksums:** Verify checksums\n\n## What's Changed\n- Added **in-app updates** for GitHub builds\n- Fixed [NeoReader](https://example.com) sync\n",
                "assets": [
                  {
                    "name": "BookCover-v1.1.0-play.apk",
                    "size": 4100000,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.1.0/BookCover-v1.1.0-play.apk"
                  },
                  {
                    "name": "BookCover-v1.1.0-github-unsigned.apk",
                    "size": 4200000,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.1.0/BookCover-v1.1.0-github-unsigned.apk"
                  },
                  {
                    "name": "BookCover-v1.1.0-github.apk",
                    "size": 4300000,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.1.0/BookCover-v1.1.0-github.apk"
                  },
                  {
                    "name": "checksums-sha256.txt",
                    "size": 512,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.1.0/checksums-sha256.txt"
                  }
                ]
              }
            ]
        """.trimIndent()
        val parsed = GithubUpdateChecker.parseLatestReleaseFromJson(sampleJson)!!
        assertEquals("v1.1.0", parsed.tagName)
        assertEquals("https://github.com/naofunyan/BookCover/releases/tag/v1.1.0", parsed.releaseUrl)
        assertEquals("BookCover-v1.1.0-github.apk", parsed.apkAssetName)
        assertEquals(
            "https://github.com/naofunyan/BookCover/releases/download/v1.1.0/BookCover-v1.1.0-github.apk",
            parsed.apkDownloadUrl
        )
        assertEquals(4300000L, parsed.apkSizeBytes)
        assertEquals(
            "https://github.com/naofunyan/BookCover/releases/download/v1.1.0/checksums-sha256.txt",
            parsed.checksumUrl
        )
        assertTrue(parsed.supportsInAppUpdate)
        assertFalse(parsed.releaseNotes.contains("APK Signing Certificate"))
        assertTrue(parsed.releaseNotes.contains("WHAT'S CHANGED"))
        assertTrue(parsed.releaseNotes.contains("• Added in-app updates for GitHub builds"))
        assertTrue(parsed.releaseNotes.contains("• Fixed NeoReader sync"))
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
                "html_url": "https://github.com/naofunyan/BookCover/releases/tag/v0.9.0",
                "assets": [
                  { "html_url": "https://github.com/naofunyan/BookCover/releases/download/v0.9.0/app.apk" }
                ]
              }
            ]
        """.trimIndent()
        val parsed = GithubUpdateChecker.parseLatestReleaseFromJson(
            sampleJson,
            includePreReleases = false,
            requireInstallableAssets = false
        )!!
        assertEquals("v0.9.0", parsed.tagName)
        assertEquals("https://github.com/naofunyan/BookCover/releases/tag/v0.9.0", parsed.releaseUrl)
        assertFalse(parsed.supportsInAppUpdate)
    }

    @Test
    fun `skips releases still uploading assets in CI until both github apk and checksums exist`() {
        val inProgressJson = """
            [
              {
                "tag_name": "v1.2.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/naofunyan/BookCover/releases/tag/v1.2.0",
                "assets": []
              },
              {
                "tag_name": "v1.1.5",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/naofunyan/BookCover/releases/tag/v1.1.5",
                "assets": [
                  {
                    "name": "BookCover-v1.1.5-github.apk",
                    "size": 8400000,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.1.5/BookCover-v1.1.5-github.apk"
                  }
                ]
              },
              {
                "tag_name": "v1.1.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/naofunyan/BookCover/releases/tag/v1.1.0",
                "assets": [
                  {
                    "name": "BookCover-v1.1.0-github.apk",
                    "size": 8300000,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.1.0/BookCover-v1.1.0-github.apk"
                  },
                  {
                    "name": "checksums-sha256.txt",
                    "size": 368,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.1.0/checksums-sha256.txt"
                  }
                ]
              }
            ]
        """.trimIndent()

        // Default requireInstallableAssets = true skips v1.2.0 (empty assets) and v1.1.5 (missing checksums)
        val parsed = GithubUpdateChecker.parseLatestReleaseFromJson(inProgressJson)!!
        assertEquals("v1.1.0", parsed.tagName)
        assertTrue(parsed.supportsInAppUpdate)

        val onlyEmptyJson = """
            [
              {
                "tag_name": "v1.2.0",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/naofunyan/BookCover/releases/tag/v1.2.0",
                "assets": []
              }
            ]
        """.trimIndent()
        assertNull(GithubUpdateChecker.parseLatestReleaseFromJson(onlyEmptyJson))
    }

    @Test
    fun `skips prereleases for stable builds but includes them for prerelease builds`() {
        val sampleJson = """
            [
              {
                "tag_name": "v1.1.0-beta.1",
                "draft": false,
                "prerelease": true,
                "html_url": "https://github.com/naofunyan/BookCover/releases/tag/v1.1.0-beta.1",
                "assets": [
                  {
                    "name": "BookCover-v1.1.0-beta.1-github.apk",
                    "size": 8100000,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.1.0-beta.1/BookCover-v1.1.0-beta.1-github.apk"
                  },
                  {
                    "name": "checksums-sha256.txt",
                    "size": 368,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.1.0-beta.1/checksums-sha256.txt"
                  }
                ]
              },
              {
                "tag_name": "v1.0.2",
                "draft": false,
                "prerelease": false,
                "html_url": "https://github.com/naofunyan/BookCover/releases/tag/v1.0.2",
                "assets": [
                  {
                    "name": "BookCover-v1.0.2-github.apk",
                    "size": 8100000,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.0.2/BookCover-v1.0.2-github.apk"
                  },
                  {
                    "name": "checksums-sha256.txt",
                    "size": 368,
                    "browser_download_url": "https://github.com/naofunyan/BookCover/releases/download/v1.0.2/checksums-sha256.txt"
                  }
                ]
              }
            ]
        """.trimIndent()

        val stableParsed = GithubUpdateChecker.parseLatestReleaseFromJson(sampleJson, includePreReleases = false)!!
        assertEquals("v1.0.2", stableParsed.tagName)
        assertEquals("https://github.com/naofunyan/BookCover/releases/tag/v1.0.2", stableParsed.releaseUrl)

        val betaParsed = GithubUpdateChecker.parseLatestReleaseFromJson(sampleJson, includePreReleases = true)!!
        assertEquals("v1.1.0-beta.1", betaParsed.tagName)
        assertEquals("https://github.com/naofunyan/BookCover/releases/tag/v1.1.0-beta.1", betaParsed.releaseUrl)
    }

    @Test
    fun `rejects untrusted or spoofed release and asset URLs`() {
        val expectedFallback = GithubUpdateChecker.RELEASES_PAGE_URL
        val badUrls = listOf(
            null,
            "",
            "http://github.com/naofunyan/BookCover/releases/tag/v1.0.1",
            "https://evil.example/naofunyan/BookCover/releases/tag/v1.0.1",
            "https://github.com.evil.example/naofunyan/BookCover/releases/tag/v1.0.1",
            "https://github.com@evil.example/naofunyan/BookCover/releases/tag/v1.0.1",
            "https://github.com:8443/naofunyan/BookCover/releases/tag/v1.0.1",
            "https://github.com/attacker/BookCover/releases/tag/v1.0.1",
            "https://github.com/naofunyan/BookCover/releases/../../attacker/malware",
            "javascript:alert(1)"
        )
        for (url in badUrls) {
            assertEquals("Unsafe URL '$url' must fall back", expectedFallback, GithubUpdateChecker.sanitizeReleaseUrl(url))
            assertNull("Unsafe asset URL '$url' must be rejected", GithubUpdateChecker.sanitizeAssetDownloadUrl(url))
        }

        val validUrl = "https://github.com/naofunyan/BookCover/releases/tag/v1.2.0"
        assertEquals(validUrl, GithubUpdateChecker.sanitizeReleaseUrl(validUrl))

        val validAssetUrl = "https://github.com/naofunyan/BookCover/releases/download/v1.2.0/BookCover-v1.2.0-github.apk"
        assertEquals(validAssetUrl, GithubUpdateChecker.sanitizeAssetDownloadUrl(validAssetUrl))

        assertTrue(
            GithubUpdateChecker.isAllowedAssetRedirectUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-2e65be/12345"
            )
        )
        assertTrue(
            GithubUpdateChecker.isAllowedAssetRedirectUrl(
                "https://release-assets.githubusercontent.com/github-production-release-asset/12345"
            )
        )
        assertFalse(
            GithubUpdateChecker.isAllowedAssetRedirectUrl(
                "http://objects.githubusercontent.com/github-production-release-asset/12345"
            )
        )
        assertFalse(
            GithubUpdateChecker.isAllowedAssetRedirectUrl(
                "https://evil.example/BookCover.apk"
            )
        )

        val spoofedJson = """
            [
              { "tag_name": "v2.0.0", "draft": false, "html_url": "https://phishing.example/BookCover.apk" }
            ]
        """.trimIndent()
        val parsed = GithubUpdateChecker.parseLatestReleaseFromJson(
            spoofedJson,
            requireInstallableAssets = false
        )!!
        assertEquals("v2.0.0", parsed.tagName)
        assertEquals(expectedFallback, parsed.releaseUrl)
    }

    @Test
    fun `parses sha256sum manifest accurately and ignores malformed entries`() {
        val hashA = "a".repeat(64)
        val hashB = "0123456789abcdef".repeat(4)
        val manifest = """
            # comment line
            short_hash  BookCover-v1.1.0-github.apk
            $hashA  BookCover-v1.1.0-play.apk
            $hashB *./BookCover-v1.1.0-github.apk
        """.trimIndent()

        assertEquals(hashB, GithubUpdateChecker.parseChecksumForAsset(manifest, "BookCover-v1.1.0-github.apk"))
        assertEquals(hashA, GithubUpdateChecker.parseChecksumForAsset(manifest, "BookCover-v1.1.0-play.apk"))
        assertNull(GithubUpdateChecker.parseChecksumForAsset(manifest, "BookCover-v1.2.0-github.apk"))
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
