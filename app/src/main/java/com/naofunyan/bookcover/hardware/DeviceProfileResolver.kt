package com.naofunyan.bookcover.hardware

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.WindowManager
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.preferences.SyncPreferences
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
    val model: String,
    val device: String,
    val sdkInt: Int,
    val androidRelease: String,
    val panelWidth: Int,
    val panelHeight: Int,
    val aspectRatio: String,
    val formFactorLabel: String,
    val cpuLabel: String = "",
    val ramLabel: String = "",
    val densityDpi: Int = 0,
    val densityBucket: String = "",
    val isColorEink: Boolean = false,
    val hasSideButtons: Boolean = false
)

data class NormalizedDimensions(
    val panelWidth: Int,
    val panelHeight: Int,
    val aspectRatio: String,
    val formFactorLabel: String
)

object DeviceProfileResolver {

    @Volatile private var cpuInfoLoaded = false
    @Volatile private var cachedDetectedCpuLabel: String? = null
    @Volatile private var ramInfoLoaded = false
    @Volatile private var cachedDetectedRamKb: Long? = null
    @Volatile private var cachedIsColorEink: Boolean? = null
    @Volatile private var cachedHasSideButtons: Boolean? = null
    @Volatile private var lastPersistedPanelDims: Pair<Int, Int>? = null

    private val MEM_TOTAL_REGEX = Regex("""MemTotal:\s*(\d+)\s*kB""", RegexOption.IGNORE_CASE)
    private val COLOR_NOTE_AIR_REGEX = Regex("""note\s*air\s*\d*\s*c\b""")
    private val KNOWN_TWO_SIDE_BUTTON_BOOX_REGEX = Regex(
        """\b(go\s*color\s*7|go\s*7|gocolor7|go7|page|leaf\s*\d*c?|palma\s*\d*|kant\s*\d*)\b"""
    )
    private val KNOWN_NO_DUAL_SIDE_BUTTON_BOOX_REGEX = Regex(
        """\b(go\s*6|go6|go\s*10\.?3|go103|poke\s*\d*|note\s*air|note\s*max|note\s*x|note\s*\d|nova|tab\s*mini|tab\s*ultra|tab\s*x|max\s*lumi|mira)\b"""
    )
    private val PALMA_PHONE_MODEL_REGEX = Regex(
        """\b(palma\w*|kant\w*|p6\s*pro|picco\w*)\b"""
    )

    /**
     * Returns `true` if this device supports BookCover's landscape orientation & 2-column layout.
     *
     * Tablet-proportioned E-Ink readers (6.0" Go 6 / Poke 5 and up: Go Color 7, Page, Tab Mini C,
     * Note Air, Tab X) support landscape. Narrow phone-form-factor e-readers (Palma / Palma 2 /
     * Palma 2 Pro / Kant / Picco, tall >= 1.75:1 aspect panels, or < 480dp shortest width) are
     * restricted to Portrait only.
     */
    fun supportsLandscapeLayout(context: Context): Boolean {
        val (rawWidth, rawHeight) = extractRawDimensions(context, allowCachedPrefsLookup = false)
        val smallestWidthDp = try {
            val config = context.resources.configuration
            if (config.smallestScreenWidthDp > 0) {
                config.smallestScreenWidthDp
            } else {
                min(config.screenWidthDp, config.screenHeightDp).coerceAtLeast(0)
            }
        } catch (_: Throwable) {
            0
        }
        return supportsLandscapeLayout(
            panelWidthPx = rawWidth,
            panelHeightPx = rawHeight,
            smallestScreenWidthDp = smallestWidthDp,
            model = Build.MODEL,
            device = Build.DEVICE
        )
    }

    /**
     * Pure hardware + viewport check determining whether landscape orientation & 2-column layout
     * should be enabled (tablet-form E-Ink screens >= 6.0"; phone-form devices stay Portrait-only).
     */
    fun supportsLandscapeLayout(
        panelWidthPx: Int,
        panelHeightPx: Int,
        smallestScreenWidthDp: Int,
        model: String? = null,
        device: String? = null
    ): Boolean {
        val shortPx = min(panelWidthPx, panelHeightPx).coerceAtLeast(1)
        val longPx = max(panelWidthPx, panelHeightPx).coerceAtLeast(1)
        val combinedName = listOfNotNull(model, device)
            .joinToString(" ")
            .lowercase(Locale.US)

        // 1. Phone-form-factor e-readers (Palma / Palma 2 / Palma 2 Pro / Kant / P6 Pro / Picco)
        //    and tall >= 1.75:1 phone panels (e.g. 824x1648 1:2, smartphones) stay Portrait-only.
        if (PALMA_PHONE_MODEL_REGEX.containsMatchIn(combinedName)) return false
        if (longPx.toFloat() / shortPx.toFloat() >= 1.75f) return false

        // 2. Tablet-proportioned E-Ink panels (6.0" Go 6 / Poke 5 / Poke 4 Lite through 13.3" Tab X)
        //    always allow landscape even if display DPI or window insets reduce reported height.
        if (shortPx >= 750 && longPx >= 1000) return true

        // 3. Universal fallback for smaller / unknown screens: >= 480dp shortest width (above phone class).
        return smallestScreenWidthDp >= 480
    }

    /**
     * Lightweight main-thread-safe profile snapshot that avoids `/proc` reads and preference writes.
     * Used for the initial Compose frame while [resolve] completes on `Dispatchers.IO`.
     */
    fun resolveQuick(context: Context): DeviceProfile {
        val (rawWidth, rawHeight) = extractRawDimensions(context, allowCachedPrefsLookup = false)
        val normalized = normalizeDimensions(rawWidth, rawHeight)
        val (unknownSoc, unknownRam) = resolveUnknownLabels(context)
        val cpuLabel = cachedDetectedCpuLabel ?: formatCpuLabel(
            socManufacturer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MANUFACTURER else null,
            socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null,
            cpuinfoText = null,
            hardware = Build.HARDWARE,
            board = Build.BOARD,
            unknownSocLabel = unknownSoc
        )
        val ramLabel = if (ramInfoLoaded) {
            formatRamLabel(cachedDetectedRamKb, unknownRam)
        } else {
            unknownRam
        }
        return buildDeviceProfile(context, normalized, cpuLabel, ramLabel)
    }

    /**
     * Resolves the hardware profile for the current running device.
     * Call from a background thread (`Dispatchers.IO`) so `/proc` reads and cached-dimension
     * preference writes never block the UI looper.
     */
    fun resolve(context: Context): DeviceProfile {
        val (rawWidth, rawHeight) = extractRawDimensions(context)
        val normalized = normalizeDimensions(rawWidth, rawHeight)

        // Cache valid panel dimensions for background service fallback only when changed
        val currentDims = normalized.panelWidth to normalized.panelHeight
        if (lastPersistedPanelDims != currentDims) {
            try {
                SyncPreferences(context).setCachedPanelDimensions(normalized.panelWidth, normalized.panelHeight)
                lastPersistedPanelDims = currentDims
            } catch (_: Exception) {}
        }

        val (unknownSoc, unknownRam) = resolveUnknownLabels(context)
        return buildDeviceProfile(
            context = context,
            normalized = normalized,
            cpuLabel = resolveCpuLabel(unknownSoc),
            ramLabel = resolveRamLabel(context, unknownRam)
        )
    }

    private fun resolveUnknownLabels(context: Context): Pair<String, String> {
        val localized = try {
            AppLocalization.localizedContext(context)
        } catch (_: Throwable) {
            context
        }
        val unknownSoc = try {
            localized.getString(R.string.hardware_unknown_soc)
        } catch (_: Throwable) {
            "Unknown SoC"
        }
        val unknownRam = try {
            localized.getString(R.string.settings_diag_ram_unknown)
        } catch (_: Throwable) {
            "— RAM"
        }
        return unknownSoc to unknownRam
    }

    private fun buildDeviceProfile(
        context: Context,
        normalized: NormalizedDimensions,
        cpuLabel: String,
        ramLabel: String
    ): DeviceProfile {
        val densityDpi = resolveDensityDpi(context)
        val densityBucket = classifyDensityBucket(densityDpi)
        val isColorEink = cachedIsColorEink ?: detectColorEinkPanel(model = Build.MODEL, device = Build.DEVICE)
            .also { cachedIsColorEink = it }
        val hasSideButtons = cachedHasSideButtons ?: resolveHasSideButtons()
            .also { cachedHasSideButtons = it }

        return DeviceProfile(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            device = Build.DEVICE,
            sdkInt = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE,
            panelWidth = normalized.panelWidth,
            panelHeight = normalized.panelHeight,
            aspectRatio = normalized.aspectRatio,
            formFactorLabel = normalized.formFactorLabel,
            cpuLabel = cpuLabel,
            ramLabel = ramLabel,
            densityDpi = densityDpi,
            densityBucket = densityBucket,
            isColorEink = isColorEink,
            hasSideButtons = hasSideButtons
        )
    }

    private fun resolveHasSideButtons(): Boolean =
        detectSideButtonsSupport(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            device = Build.DEVICE,
            hasHardwareDualButtons = probeHardwareDualSideButtons()
        )

    private fun probeHardwareDualSideButtons(): Boolean {
        return try {
            val volumeKeys = KeyCharacterMap.deviceHasKeys(
                intArrayOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN)
            )
            if (volumeKeys.size == 2 && volumeKeys[0] && volumeKeys[1]) return true
            val pageKeys = KeyCharacterMap.deviceHasKeys(
                intArrayOf(KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN)
            )
            pageKeys.size == 2 && pageKeys[0] && pageKeys[1]
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Pure two-layer check for dual physical side buttons (volume / page-turn rockers).
     * Recognizes known 2-button and buttonless Boox families first (since Qualcomm tablets
     * without physical volume keys can still report virtual volume keys in gpio-keys),
     * falling back to [hasHardwareDualButtons] for future or non-Boox Android devices.
     */
    internal fun detectSideButtonsSupport(
        manufacturer: String?,
        model: String?,
        device: String?,
        hasHardwareDualButtons: Boolean
    ): Boolean {
        val combined = listOfNotNull(manufacturer, model, device)
            .joinToString(" ")
            .lowercase(Locale.US)
        val isOnyx = combined.contains("onyx") || combined.contains("boox")
        if (isOnyx) {
            if (KNOWN_TWO_SIDE_BUTTON_BOOX_REGEX.containsMatchIn(combined)) return true
            if (KNOWN_NO_DUAL_SIDE_BUTTON_BOOX_REGEX.containsMatchIn(combined)) return false
        }
        return hasHardwareDualButtons
    }

    /**
     * Pure check determining whether the device hardware identifiers match an Onyx Boox e-reader.
     */
    fun isOnyxBooxDevice(
        manufacturer: String?,
        model: String?,
        device: String?
    ): Boolean {
        val combined = listOfNotNull(manufacturer, model, device)
            .joinToString(" ")
            .lowercase(Locale.US)
        if (combined.contains("onyx") || combined.contains("boox")) return true
        return combined.contains("gocolor") ||
            combined.contains("noteair") ||
            combined.contains("notemax") ||
            combined.contains("tabultra") ||
            combined.contains("tabmini") ||
            combined.contains("palma") ||
            combined.contains("poke")
    }

    private fun resolveCpuLabel(unknownSocLabel: String): String {
        if (!cpuInfoLoaded) {
            val socMfg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MANUFACTURER else null
            val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null
            val cpuinfoText = try {
                val f = File("/proc/cpuinfo")
                if (f.canRead()) f.readText() else null
            } catch (_: Exception) {
                null
            }
            val detected = formatCpuLabel(
                socManufacturer = socMfg,
                socModel = socModel,
                cpuinfoText = cpuinfoText,
                hardware = Build.HARDWARE,
                board = Build.BOARD,
                unknownSocLabel = ""
            )
            cachedDetectedCpuLabel = detected.ifBlank { null }
            cpuInfoLoaded = true
        }
        return cachedDetectedCpuLabel ?: unknownSocLabel
    }

    private fun resolveRamLabel(context: Context, unknownRamLabel: String): String {
        if (!ramInfoLoaded) {
            val meminfoKb = try {
                val f = File("/proc/meminfo")
                if (f.canRead()) parseMemTotalKb(f.readText()) else null
            } catch (_: Exception) {
                null
            }
            val resolvedKb = if (meminfoKb != null && meminfoKb > 0L) {
                meminfoKb
            } else {
                try {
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
            }
            cachedDetectedRamKb = resolvedKb
            ramInfoLoaded = true
        }
        return formatRamLabel(cachedDetectedRamKb, unknownRamLabel)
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
        board: String?,
        unknownSocLabel: String = "Unknown SoC"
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

        return cleanField(hardware) ?: cleanField(board) ?: unknownSocLabel
    }

    internal fun parseMemTotalKb(meminfoText: String): Long? {
        val match = MEM_TOTAL_REGEX.find(meminfoText)
        return match?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    internal fun formatRamLabel(
        memTotalKb: Long?,
        unknownRamLabel: String = "— RAM"
    ): String {
        if (memTotalKb == null || memTotalKb <= 0L) return unknownRamLabel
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
            COLOR_NOTE_AIR_REGEX.containsMatchIn(combined)
    }

    @Suppress("DEPRECATION")
    internal fun extractRawDimensions(
        context: Context,
        allowCachedPrefsLookup: Boolean = true
    ): Pair<Int, Int> {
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
                defaultDisplay.getRealMetrics(metrics)
                if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
                    return metrics.widthPixels to metrics.heightPixels
                }
            }
        } catch (_: Exception) {}

        // Fallback: Cached physical panel dimensions in SyncPreferences (preferred over
        // resources.displayMetrics in headless Service/JobService contexts, where displayMetrics
        // may reflect inset window bounds rather than the full physical E-Ink panel).
        if (allowCachedPrefsLookup) {
            try {
                val cached = SyncPreferences(context).getCachedPanelDimensions()
                if (cached != null) {
                    return cached
                }
            } catch (_: Exception) {}
        }

        // Fallback: Resources DisplayMetrics
        try {
            val resMetrics = context.resources.displayMetrics
            if (resMetrics.widthPixels > 0 && resMetrics.heightPixels > 0) {
                return resMetrics.widthPixels to resMetrics.heightPixels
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
        val aspectRatio = panelHeight.toDouble() / panelWidth.toDouble()
        val ratioString = when {
            reducedW == 1 && reducedH == 2 -> "1:2 (9:18)"
            reducedW == 9 && reducedH == 16 -> "9:16"
            reducedW == 3 && reducedH == 4 -> "3:4"
            aspectRatio in 1.30..1.36 -> "3:4 ($reducedW:$reducedH)"
            aspectRatio in 1.95..2.05 -> "1:2 ($reducedW:$reducedH)"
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
