package com.booxcover.app.hardware

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileResolverTest {

    @Test
    fun testPalmaPortraitAndLandscapeNormalization() {
        val portrait = DeviceProfileResolver.normalizeDimensions(824, 1648)
        assertEquals(824, portrait.panelWidth)
        assertEquals(1648, portrait.panelHeight)
        assertTrue(portrait.aspectRatio.contains("1:2"))
        assertTrue(portrait.formFactorLabel.contains("Palma"))

        // Landscape orientation flip
        val landscape = DeviceProfileResolver.normalizeDimensions(1648, 824)
        assertEquals(824, landscape.panelWidth)
        assertEquals(1648, landscape.panelHeight)
        assertTrue(landscape.aspectRatio.contains("1:2"))
        assertTrue(landscape.formFactorLabel.contains("Palma"))
    }

    @Test
    fun testGoColor7Normalization() {
        val dims = DeviceProfileResolver.normalizeDimensions(1264, 1680)
        assertEquals(1264, dims.panelWidth)
        assertEquals(1680, dims.panelHeight)
        assertTrue(dims.aspectRatio.contains("3:4"))
        assertTrue(dims.formFactorLabel.contains("Go Color 7"))
    }

    @Test
    fun testGo6Normalization() {
        val dims = DeviceProfileResolver.normalizeDimensions(1072, 1448)
        assertEquals(1072, dims.panelWidth)
        assertEquals(1448, dims.panelHeight)
        assertTrue(dims.aspectRatio.contains("3:4"))
        assertTrue(dims.formFactorLabel.contains("Go 6"))
    }

    @Test
    fun testNoteAirNormalization() {
        val dims = DeviceProfileResolver.normalizeDimensions(1860, 2480)
        assertEquals(1860, dims.panelWidth)
        assertEquals(2480, dims.panelHeight)
        assertEquals("3:4", dims.aspectRatio)
        assertTrue(dims.formFactorLabel.contains("10.3\" Note"))
    }

    @Test
    fun testTabXNormalization() {
        val dims = DeviceProfileResolver.normalizeDimensions(2400, 3200)
        assertEquals(2400, dims.panelWidth)
        assertEquals(3200, dims.panelHeight)
        assertEquals("3:4", dims.aspectRatio)
        assertTrue(dims.formFactorLabel.contains("13.3\" Large"))
    }

    @Test
    fun testUnknownResolutionFallback() {
        val dims = DeviceProfileResolver.normalizeDimensions(600, 900)
        assertEquals(600, dims.panelWidth)
        assertEquals(900, dims.panelHeight)
        assertEquals("2:3", dims.aspectRatio)
        assertTrue(dims.formFactorLabel.contains("Universal E-Ink Panel"))
    }

    @Test
    fun testHardwareCpuAndRamAndDpiHelpers() {
        assertEquals(
            "Qualcomm SM6350",
            DeviceProfileResolver.formatCpuLabel("QTI", "SM6350", null, "qcom", "kona")
        )
        assertEquals(
            "Qualcomm Technologies, Inc SM6115",
            DeviceProfileResolver.formatCpuLabel(
                socManufacturer = null,
                socModel = "Unknown",
                cpuinfoText = "Processor : AArch64\nHardware : Qualcomm Technologies, Inc SM6115\n",
                hardware = "qcom",
                board = "bengal"
            )
        )
        assertEquals(
            "Unknown SoC",
            DeviceProfileResolver.formatCpuLabel(null, null, null, "unknown", "")
        )

        val memKb = DeviceProfileResolver.parseMemTotalKb("MemTotal:        3842120 kB\nMemFree: 120000 kB")
        assertEquals(3842120L, memKb)
        assertEquals("4 GB RAM", DeviceProfileResolver.formatRamLabel(memKb))
        assertEquals("4 GB RAM", DeviceProfileResolver.formatRamLabel(3_540_000L))
        assertEquals("— RAM", DeviceProfileResolver.formatRamLabel(null))

        assertEquals("xhdpi", DeviceProfileResolver.classifyDensityBucket(300))
        assertEquals("tvdpi", DeviceProfileResolver.classifyDensityBucket(207))
        assertEquals("hdpi", DeviceProfileResolver.classifyDensityBucket(227))

        assertTrue(DeviceProfileResolver.detectColorEinkPanel("GoColor7_2", "GoColor7_2"))
        assertTrue(DeviceProfileResolver.detectColorEinkPanel("NoteAir4C", "NoteAir4C"))
        assertTrue(!DeviceProfileResolver.detectColorEinkPanel("Go103", "Go103"))
    }
}
