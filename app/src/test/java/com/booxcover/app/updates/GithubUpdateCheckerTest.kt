package com.booxcover.app.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
