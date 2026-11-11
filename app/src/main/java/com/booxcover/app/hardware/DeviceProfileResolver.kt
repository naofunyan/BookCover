package com.booxcover.app.hardware

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.min

/**
 * Universal Hardware Support Matrix profile and resolution detection for Onyx Boox devices.
 * Resolves true physical panel dimensions bypassing software navigation bars and orientation flips.
 */
data class DeviceProfile(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val firmwareDisplay: String,
    val sdkInt: Int,
    val androidRelease: String,
    val rawWidth: Int,
    val rawHeight: Int,
    val panelWidth: Int,
    val panelHeight: Int,
    val aspectRatio: String,
    val formFactorLabel: String
)

data class NormalizedDimensions(
    val panelWidth: Int,
    val panelHeight: Int,
    val aspectRatio: String,
    val formFactorLabel: String
)

object DeviceProfileResolver {

    /**
     * Resolves the hardware profile for the current running device.
     */
    fun resolve(context: Context): DeviceProfile {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val (rawWidth, rawHeight) = extractRawDimensions(windowManager)
        val normalized = normalizeDimensions(rawWidth, rawHeight)

        return DeviceProfile(
            manufacturer = Build.MANUFACTURER,
            brand = Build.BRAND,
            model = Build.MODEL,
            device = Build.DEVICE,
            firmwareDisplay = Build.DISPLAY,
            sdkInt = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE,
            rawWidth = rawWidth,
            rawHeight = rawHeight,
            panelWidth = normalized.panelWidth,
            panelHeight = normalized.panelHeight,
            aspectRatio = normalized.aspectRatio,
            formFactorLabel = normalized.formFactorLabel
        )
    }

    @Suppress("DEPRECATION")
    internal fun extractRawDimensions(windowManager: WindowManager): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    /**
     * Pure function to normalize dimensions to portrait orientation and classify the form factor.
     */
    fun normalizeDimensions(rawWidth: Int, rawHeight: Int): NormalizedDimensions {
        val panelWidth = min(rawWidth, rawHeight).coerceAtLeast(1)
        val panelHeight = max(rawWidth, rawHeight).coerceAtLeast(1)

        val gcdVal = gcd(panelWidth, panelHeight).coerceAtLeast(1)
        val reducedW = panelWidth / gcdVal
        val reducedH = panelHeight / gcdVal

        // Determine friendly aspect ratio name
        val ratioRatio = panelHeight.toDouble() / panelWidth.toDouble()
        val ratioString = when {
            reducedW == 1 && reducedH == 2 -> "1:2 (9:18)"
            reducedW == 9 && reducedH == 16 -> "9:16"
            reducedW == 3 && reducedH == 4 -> "3:4"
            // Kaleido 3 / Carta 1264x1680 (79:105 ≈ 1.329, near 3:4)
            panelWidth == 1264 && panelHeight == 1680 -> "3:4 ($reducedW:$reducedH)"
            // Go 6 / Poke 5 1072x1448 (134:181 ≈ 1.35, near 3:4)
            panelWidth == 1072 && panelHeight == 1448 -> "3:4 ($reducedW:$reducedH)"
            // Tab Mini C / Nova 1404x1872 (117:156 = 3:4)
            panelWidth == 1404 && panelHeight == 1872 -> "3:4"
            // Note Air / Go 10.3 1860x2480 (93:124 = 3:4)
            panelWidth == 1860 && panelHeight == 2480 -> "3:4"
            // Max Lumi / Tab X 2400x3200 (3:4)
            panelWidth == 2400 && panelHeight == 3200 -> "3:4"
            panelWidth == 1650 && panelHeight == 2200 -> "3:4"
            panelWidth == 758 && panelHeight == 1024 -> "3:4 ($reducedW:$reducedH)"
            ratioRatio in 1.30..1.36 -> "3:4 ($reducedW:$reducedH)"
            ratioRatio in 1.95..2.05 -> "1:2 ($reducedW:$reducedH)"
            else -> "$reducedW:$reducedH"
        }

        val formFactor = when {
            // 6.13" Phone (Palma, Palma 2)
            panelWidth == 824 && panelHeight == 1648 -> "6.13\" Phone (Palma / Carta 1200)"
            // 6.0" Compact (Go 6, Poke 5, Poke 4 Lite)
            (panelWidth == 1072 && panelHeight == 1448) || (panelWidth == 758 && panelHeight == 1024) ->
                "6.0\" Compact (Go 6 / Poke 5)"
            // 7.0" Ergonomic (Go Color 7, Page, Leaf 2 / 3)
            panelWidth == 1264 && panelHeight == 1680 ->
                "7.0\" Ergonomic (Go Color 7 / Page)"
            // 7.8" Mid-size (Tab Mini C, Nova Air2 / C)
            panelWidth == 1404 && panelHeight == 1872 ->
                "7.8\" Mid-size / 10.3\" Note (Nova / Tab Mini C / Note)"
            // 10.3" Note (Go 10.3, Note Air 3C / 4C, Tab Ultra C Pro)
            panelWidth == 1860 && panelHeight == 2480 ->
                "10.3\" Note (Go 10.3 / Note Air 3C / Tab Ultra)"
            // 13.3" Large (Note Max, Tab X, Max Lumi 2)
            (panelWidth == 2400 && panelHeight == 3200) || (panelWidth == 1650 && panelHeight == 2200) ->
                "13.3\" Large (Tab X / Max Lumi 2)"
            else -> "Universal E-Ink Panel (${panelWidth}x${panelHeight})"
        }

        return NormalizedDimensions(
            panelWidth = panelWidth,
            panelHeight = panelHeight,
            aspectRatio = ratioString,
            formFactorLabel = formFactor
        )
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = a
        var y = b
        while (y != 0) {
            val t = y
            y = x % y
            x = t
        }
        return x
    }
}
