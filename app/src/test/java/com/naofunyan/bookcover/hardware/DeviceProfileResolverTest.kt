package com.naofunyan.bookcover.hardware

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

    @Test
    fun testDetectSideButtonsSupportAcrossBooxLineupAndFallback() {
        // Known 2-side-button Boox devices -> always enabled
        assertTrue(DeviceProfileResolver.detectSideButtonsSupport("ONYX", "GoColor7", "GoColor7", false))
        assertTrue(DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Go Color 7 (Gen II)", "GoColor7_2", false))
        assertTrue(DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Go 7", "Go7", false))
        assertTrue(DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Page", "Page", false))
        assertTrue(DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Leaf 2", "Leaf2", false))
        assertTrue(DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Palma 2", "Palma2", false))

        // Known 0-button or 1-button Boox tablets -> disabled even if gpio-keys reports virtual volume keys
        assertTrue(!DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Poke 5", "Poke5", true))
        assertTrue(!DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Go 6", "Go6", true))
        assertTrue(!DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Go 10.3", "Go103", true))
        assertTrue(!DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Note Air 3C", "NoteAir3C", true))
        assertTrue(!DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Note Max", "NoteMax", true))
        assertTrue(!DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Tab Mini C", "TabMiniC", true))
        assertTrue(!DeviceProfileResolver.detectSideButtonsSupport("ONYX", "Tab Ultra C Pro", "TabUltraCPro", true))

        // Unknown / future device falls back to hardware key check
        assertTrue(DeviceProfileResolver.detectSideButtonsSupport("ONYX", "FutureReader", "future", true))
        assertTrue(!DeviceProfileResolver.detectSideButtonsSupport("ONYX", "FutureReader", "future", false))
        assertTrue(DeviceProfileResolver.detectSideButtonsSupport("Google", "Pixel 9", "tokay", true))
        assertTrue(!DeviceProfileResolver.detectSideButtonsSupport("Google", "Pixel 9", "tokay", false))
    }

    @Test
    fun testSupportsLandscapeLayout_restrictsPhoneFormOnlyAndAllowsTabletForm() {
        // Phone-form e-readers (Palma / Palma 2 / Palma 2 Pro / Kant / Picco) -> Portrait only
        assertTrue(!DeviceProfileResolver.supportsLandscapeLayout(824, 1648, 412, "Palma", "Palma"))
        assertTrue(!DeviceProfileResolver.supportsLandscapeLayout(1648, 824, 412, "Palma2", "Palma2"))
        assertTrue(!DeviceProfileResolver.supportsLandscapeLayout(824, 1648, 620, "Palma2Pro", "Palma2Pro"))
        assertTrue(!DeviceProfileResolver.supportsLandscapeLayout(824, 1648, 620, "Generic", "Generic"))
        assertTrue(!DeviceProfileResolver.supportsLandscapeLayout(600, 900, 327, "Picco", "Picco"))

        // Generic narrow Android smartphone -> Portrait only
        assertTrue(!DeviceProfileResolver.supportsLandscapeLayout(1080, 2400, 411, "Pixel 9", "tokay"))

        // 6.0" tablet-form e-readers (Go 6, Poke 5, Poke 4 Lite) -> Landscape enabled
        assertTrue(DeviceProfileResolver.supportsLandscapeLayout(1072, 1448, 536, "Go6", "Go6"))
        assertTrue(DeviceProfileResolver.supportsLandscapeLayout(1072, 1448, 536, "Poke5", "Poke5"))
        assertTrue(DeviceProfileResolver.supportsLandscapeLayout(758, 1024, 505, "Poke4Lite", "Poke4Lite"))

        // 7.0"+ Boox tablets -> Landscape enabled
        assertTrue(DeviceProfileResolver.supportsLandscapeLayout(1264, 1680, 632, "GoColor7_2", "GoColor7_2"))
        assertTrue(DeviceProfileResolver.supportsLandscapeLayout(1264, 1680, 460, "Page", "Page"))
        assertTrue(DeviceProfileResolver.supportsLandscapeLayout(1404, 1872, 702, "TabMiniC", "TabMiniC"))
        assertTrue(DeviceProfileResolver.supportsLandscapeLayout(1860, 2480, 930, "NoteAir4C", "NoteAir4C"))
        assertTrue(DeviceProfileResolver.supportsLandscapeLayout(2400, 3200, 1200, "TabX", "TabX"))
        assertTrue(DeviceProfileResolver.supportsLandscapeLayout(1650, 2200, 1000, "MaxLumi2", "MaxLumi2"))

        // Unknown small vs tablet fallback via 480dp phone/tablet cutoff
        assertTrue(DeviceProfileResolver.supportsLandscapeLayout(600, 800, 500, "FutureTablet", "FutureTablet"))
        assertTrue(!DeviceProfileResolver.supportsLandscapeLayout(600, 800, 400, "FuturePocket", "FuturePocket"))
    }
}
