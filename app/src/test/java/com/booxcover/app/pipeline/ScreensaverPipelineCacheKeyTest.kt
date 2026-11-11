package com.booxcover.app.pipeline

import com.booxcover.app.preferences.FallbackMode
import com.booxcover.app.preferences.MarginColor
import com.booxcover.app.preferences.ScaleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ScreensaverPipelineCacheKeyTest {

    @Test
    fun testCacheKeyConsistencyAndSensitivity() {
        val key1 = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )

        val key2 = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )

        // Idempotent and 64-character SHA-256
        assertEquals(key1, key2)
        assertEquals(64, key1.length)

        // Sensitive to scale mode
        val keyScaleCrop = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.CENTER_CROP,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )
        assertNotEquals(key1, keyScaleCrop)

        // Sensitive to margin color
        val keyBlackMargin = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.BLACK,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false
        )
        assertNotEquals(key1, keyBlackMargin)

        // Sensitive to forceFallback
        val keyForceFallback = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.FIT_CENTER,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = true
        )
        assertNotEquals(key1, keyForceFallback)

        // Sensitive to cropOffset
        val keyCropTop = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.CENTER_CROP,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            cropOffsetX = 0.5f,
            cropOffsetY = 0.0f
        )
        val keyCropBottom = ScreensaverPipeline.computeCacheKey(
            uuid = "uuid-1234",
            filePath = "/storage/emulated/0/Books/novel.epub",
            fileLastModified = 1700000000000L,
            fileSize = 1048576L,
            scaleMode = ScaleMode.CENTER_CROP,
            marginColor = MarginColor.WHITE,
            fallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
            customWallpaperModified = 0L,
            panelWidth = 1264,
            panelHeight = 1680,
            forceFallback = false,
            cropOffsetX = 0.5f,
            cropOffsetY = 1.0f
        )
        assertNotEquals(keyCropTop, keyCropBottom)
    }
}
