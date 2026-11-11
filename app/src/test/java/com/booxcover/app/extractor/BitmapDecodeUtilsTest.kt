package com.booxcover.app.extractor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BitmapDecodeUtilsTest {

    @Test
    fun testSampleSizeWhenSourceMatchesTarget() {
        val sampleSize = BitmapDecodeUtils.calculateInSampleSize(
            srcWidth = 1264,
            srcHeight = 1680,
            reqWidth = 1264,
            reqHeight = 1680
        )
        assertEquals(1, sampleSize)
    }

    @Test
    fun testSampleSizeWhenSourceSmallerThanTarget() {
        val sampleSize = BitmapDecodeUtils.calculateInSampleSize(
            srcWidth = 600,
            srcHeight = 800,
            reqWidth = 1264,
            reqHeight = 1680
        )
        assertEquals(1, sampleSize)
    }

    @Test
    fun testSampleSizeForDoubleResolutionImage() {
        val sampleSize = BitmapDecodeUtils.calculateInSampleSize(
            srcWidth = 2528,
            srcHeight = 3360,
            reqWidth = 1264,
            reqHeight = 1680
        )
        assertEquals(2, sampleSize)
    }

    @Test
    fun testSampleSizeForHighResolutionCoverImage() {
        // 4000x6000 px light novel cover on Go Color 7 (1264x1680)
        val sampleSize = BitmapDecodeUtils.calculateInSampleSize(
            srcWidth = 4000,
            srcHeight = 6000,
            reqWidth = 1264,
            reqHeight = 1680
        )
        // halfWidth = 2000, halfHeight = 3000 -> 2: 1000/1500 (smaller than target) -> sampleSize=2
        // Ceiling check: maxTargetDim = 1680 * 2 = 3360. 6000 / 2 = 3000 <= 3360
        assertTrue(sampleSize in listOf(2, 4))
    }

    @Test
    fun testSampleSizeForExtremelyLargePanorama() {
        // 12000x16000 px giant comic spread on Palma (824x1648)
        val sampleSize = BitmapDecodeUtils.calculateInSampleSize(
            srcWidth = 12000,
            srcHeight = 16000,
            reqWidth = 824,
            reqHeight = 1648
        )
        // Must downsample significantly to protect RAM
        assertTrue(sampleSize >= 8)
    }
}
