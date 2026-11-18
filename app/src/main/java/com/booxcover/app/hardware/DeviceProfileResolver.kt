package com.booxcover.app.hardware

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import com.booxcover.app.preferences.SyncPreferences
import java.io.File
import java.util.Locale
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
    val formFactorLabel: String,
    val cpuLabel: String = "",
    val ramLabel: String = "",
    val densityDpi: Int = 0,
    val densityBucket: String = "",
    val isColorEink: Boolean = false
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
        val (rawWidth, rawHeight) = extractRawDimensions(context)
        val normalized = normalizeDimensions(rawWidth, rawHeight)

        // Cache the valid panel dimensions for background service fallback
        try {
            SyncPreferences(context).setCachedPanelDimensions(normalized.panelWidth, normalized.panelHeight)
        } catch (_: Exception) {}

        val cpuLabel = resolveCpuLabel()
        val ramLabel = resolveRamLabel(context)
        val densityDpi = resolveDensityDpi(context)
        val densityBucket = classifyDensityBucket(densityDpi)
        val isColorEink = detectColorEinkPanel(model = Build.MODEL, device = Build.DEVICE)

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
            formFactorLabel = normalized.formFactorLabel,
            cpuLabel = cpuLabel,
            ramLabel = ramLabel,
            densityDpi = densityDpi,
            densityBucket = densityBucket,
            isColorEink = isColorEink
        )
    }

    private fun resolveCpuLabel(): String {
        val socMfg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MANUFACTURER else null
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null
        val cpuinfoText = try {
            val f = File("/proc/cpuinfo")
            if (f.canRead()) f.readText() else null
        } catch (_: Exception) {
            null
        }
        return formatCpuLabel(
            socManufacturer = socMfg,
            socModel = socModel,
            cpuinfoText = cpuinfoText,
            hardware = Build.HARDWARE,
            board = Build.BOARD
        )
    }

    private fun resolveRamLabel(context: Context): String {
        val meminfoKb = try {
            val f = File("/proc/meminfo")
            if (f.canRead()) parseMemTotalKb(f.readText()) else null
        } catch (_: Exception) {
            null
        }
        if (meminfoKb != null && meminfoKb > 0L) {
            return formatRamLabel(meminfoKb)
        }
        val amKb = try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val info = ActivityManager.MemoryInfo()
                am.getMemoryInfo(info)
                if (info.totalMem > 0L) info.totalMem / 1024L else null
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
        return formatRamLabel(amKb)
    }

    private fun resolveDensityDpi(context: Context): Int {
        return try {
            val resDpi = context.resources.displayMetrics.densityDpi
            if (resDpi > 0) resDpi else DisplayMetrics.DENSITY_DEFAULT
        } catch (_: Exception) {
            DisplayMetrics.DENSITY_DEFAULT
        }
    }

    internal fun formatCpuLabel(
        socManufacturer: String?,
        socModel: String?,
        cpuinfoText: String?,
        hardware: String?,
        board: String?
    ): String {
        fun cleanField(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            return if (trimmed.isEmpty() || trimmed.equals("unknown", ignoreCase = true)) null else trimmed
        }

        val cleanModel = cleanField(socModel)
        val cleanMfg = cleanField(socManufacturer)?.let { mfg ->
            if (mfg.equals("QTI", ignoreCase = true)) "Qualcomm" else mfg
        }
        if (cleanModel != null) {
            return if (cleanMfg != null && !cleanModel.contains(cleanMfg, ignoreCase = true)) {
                "$cleanMfg $cleanModel"
            } else {
                cleanModel
            }
        }

        if (!cpuinfoText.isNullOrBlank()) {
            val line = cpuinfoText.lineSequence()
                .map { it.trim() }
                .firstOrNull {
                    it.startsWith("Hardware", ignoreCase = true) ||
                        it.startsWith("model name", ignoreCase = true)
                }
            val parsed = cleanField(line?.substringAfter(':', ""))
            if (parsed != null) return parsed
        }

        return cleanField(hardware) ?: cleanField(board) ?: "Unknown SoC"
    }

    internal fun parseMemTotalKb(meminfoText: String): Long? {
        val match = Regex("""MemTotal:\s*(\d+)\s*kB""", RegexOption.IGNORE_CASE).find(meminfoText)
        return match?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    internal fun formatRamLabel(memTotalKb: Long?): String {
        if (memTotalKb == null || memTotalKb <= 0L) return "— RAM"
        val gb = memTotalKb / (1024.0 * 1024.0)
        val roundedTier = when {
            gb in 1.45..2.05 -> 2
            gb in 2.45..3.05 -> 3
            gb in 3.15..4.05 -> 4
            gb in 4.95..6.05 -> 6
            gb in 6.95..8.05 -> 8
            gb in 10.5..12.1 -> 12
            gb in 14.2..16.2 -> 16
            else -> null
        }
        return if (roundedTier != null) {
            "$roundedTier GB RAM"
        } else {
            String.format(Locale.US, "%.1f GB RAM", gb)
        }
    }

    internal fun classifyDensityBucket(dpi: Int): String = when {
        dpi <= 0 -> "unknown"
        dpi <= 120 -> "ldpi"
        dpi <= 160 -> "mdpi"
        dpi <= 213 -> "tvdpi"
        dpi <= 240 -> "hdpi"
        dpi <= 320 -> "xhdpi"
        dpi <= 480 -> "xxhdpi"
        else -> "xxxhdpi"
    }

    internal fun detectColorEinkPanel(model: String, device: String): Boolean {
        val combined = "$model $device".lowercase(Locale.US)
        return combined.contains("color") ||
            combined.contains("tabminic") ||
            combined.contains("noteminic") ||
            combined.contains("tabultrac") ||
            combined.contains("tabxc") ||
            combined.contains("novaairc") ||
            combined.contains("palma2pro") ||
            Regex("""note\s*air\s*\d*\s*c\b""").containsMatchIn(combined)
    }

    @Suppress("DEPRECATION")
    internal fun extractRawDimensions(context: Context): Pair<Int, Int> {
        val windowManager = try {
            context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        } catch (_: Exception) {
            null
        }

        if (windowManager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val bounds = windowManager.maximumWindowMetrics.bounds
                    if (bounds.width() > 0 && bounds.height() > 0) {
                        return bounds.width() to bounds.height()
                    }
                } catch (_: Exception) {}

                try {
                    val bounds = windowManager.currentWindowMetrics.bounds
                    if (bounds.width() > 0 && bounds.height() > 0) {
                        return bounds.width() to bounds.height()
                    }
                } catch (_: Exception) {}
            } else {
                try {
                    val metrics = DisplayMetrics()
                    windowManager.defaultDisplay.getRealMetrics(metrics)
                    if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
                        return metrics.widthPixels to metrics.heightPixels
                    }
                } catch (_: Exception) {}
            }
        }

        // Fallback for Service contexts: DisplayManager
        try {
            val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val defaultDisplay = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
            if (defaultDisplay != null) {
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION")
                defaultDisplay.getRealMetrics(metrics)
                if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
                    return metrics.widthPixels to metrics.heightPixels
                }
            }
        } catch (_: Exception) {}

        // Fallback: Resources DisplayMetrics
        try {
            val resMetrics = context.resources.displayMetrics
            if (resMetrics.widthPixels > 0 && resMetrics.heightPixels > 0) {
                return resMetrics.widthPixels to resMetrics.heightPixels
            }
        } catch (_: Exception) {}

        // Fallback: Cached dimensions in SyncPreferences
        try {
            val cached = SyncPreferences(context).getCachedPanelDimensions()
            if (cached != null) {
                return cached
            }
        } catch (_: Exception) {}

        // Ultimate safe fallback: Standard Carta 3:4 default (1264 x 1680)
        return 1264 to 1680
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
