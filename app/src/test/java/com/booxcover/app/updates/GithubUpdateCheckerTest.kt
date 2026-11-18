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
}
