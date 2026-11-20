package com.booxcover.app.preferences

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.booxcover.app.R
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

enum class ScaleMode {
    FIT_CENTER,
    CENTER_CROP
}

enum class MarginColor {
    WHITE,
    BLACK
}

enum class FallbackMode {
    TYPOGRAPHIC_COVER,
    CUSTOM_WALLPAPER
}

enum class ProgressOverlayStyle(
    @param:StringRes val displayNameRes: Int,
    @param:StringRes val descriptionRes: Int,
    val showsText: Boolean = true
) {
    EDGE_BAR(
        displayNameRes = R.string.progress_style_edge_bar_name,
        descriptionRes = R.string.progress_style_edge_bar_desc,
        showsText = false
    ),
    CORNER_PILL(
        displayNameRes = R.string.progress_style_corner_pill_name,
        descriptionRes = R.string.progress_style_corner_pill_desc
    ),
    FOOTER(
        displayNameRes = R.string.progress_style_footer_name,
        descriptionRes = R.string.progress_style_footer_desc
    ),
    BOOKMARK(
        displayNameRes = R.string.progress_style_bookmark_name,
        descriptionRes = R.string.progress_style_bookmark_desc
    )
}

enum class ProgressFormat {
    PERCENT,
    PAGE
}

enum class ProgressOverlayPosition(@param:StringRes val displayNameRes: Int) {
    TOP(R.string.progress_pos_top),
    BOTTOM(R.string.progress_pos_bottom),
    LEFT(R.string.progress_pos_left),
    RIGHT(R.string.progress_pos_right),
    TOP_LEFT(R.string.progress_pos_top_left),
    TOP_RIGHT(R.string.progress_pos_top_right),
    MID_LEFT(R.string.progress_pos_mid_left),
    MID_RIGHT(R.string.progress_pos_mid_right),
    BOTTOM_LEFT(R.string.progress_pos_bottom_left),
    BOTTOM_RIGHT(R.string.progress_pos_bottom_right);

    companion object {
        fun optionsFor(style: ProgressOverlayStyle): List<ProgressOverlayPosition> = when (style) {
            ProgressOverlayStyle.EDGE_BAR -> listOf(TOP, BOTTOM, LEFT, RIGHT)
            ProgressOverlayStyle.FOOTER -> listOf(TOP, BOTTOM)
            ProgressOverlayStyle.BOOKMARK -> listOf(TOP_LEFT, TOP_RIGHT)
            ProgressOverlayStyle.CORNER_PILL -> listOf(
                TOP_LEFT,
                TOP_RIGHT,
                MID_LEFT,
                MID_RIGHT,
                BOTTOM_LEFT,
                BOTTOM_RIGHT
            )
        }

        fun defaultFor(style: ProgressOverlayStyle): ProgressOverlayPosition = when (style) {
            ProgressOverlayStyle.EDGE_BAR,
            ProgressOverlayStyle.FOOTER -> BOTTOM
            ProgressOverlayStyle.BOOKMARK -> TOP_RIGHT
            ProgressOverlayStyle.CORNER_PILL -> BOTTOM_RIGHT
        }
    }
}

data class RenderConfig(
    val scaleMode: ScaleMode = ScaleMode.FIT_CENTER,
    val marginColor: MarginColor = MarginColor.WHITE,
    val fallbackScaleMode: ScaleMode = scaleMode,
    val fallbackMarginColor: MarginColor = marginColor,
    val fallbackMode: FallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
    val hasCustomWallpaper: Boolean = false,
    val customWallpaperRevision: Long = 0L,
    val showProgressOverlay: Boolean = false,
    val progressOverlayStyle: ProgressOverlayStyle = ProgressOverlayStyle.EDGE_BAR,
    val progressFormat: ProgressFormat = ProgressFormat.PERCENT,
    val progressPositions: Map<ProgressOverlayStyle, ProgressOverlayPosition> = emptyMap()
) {
    fun effectiveScaleMode(isFallback: Boolean): ScaleMode =
        if (isFallback) fallbackScaleMode else scaleMode

    fun effectiveMarginColor(isFallback: Boolean): MarginColor =
        if (isFallback) fallbackMarginColor else marginColor

    fun effectiveProgressPosition(style: ProgressOverlayStyle = progressOverlayStyle): ProgressOverlayPosition {
        val allowed = ProgressOverlayPosition.optionsFor(style)
        val saved = progressPositions[style]
        return if (saved != null && saved in allowed) saved else ProgressOverlayPosition.defaultFor(style)
    }
}

data class SyncHistoryRecord(
    val lastSyncedBookUuid: String? = null,
    val lastSyncedBookTitle: String? = null,
    val lastSyncedCacheKey: String? = null,
    val lastSyncedTimestampMillis: Long = 0L,
    val lastSyncedFileSizeBytes: Long = 0L,
    val lastSyncedWriteMethod: String? = null,
    val lastSyncedMediaUri: String? = null,
    val lastSyncedTriggerSource: String? = null
)

class SyncPreferences(private val context: Context) {

    companion object {
        const val PREFS_NAME = "booxcover_sync_prefs"
        const val KEY_SCALE_MODE = "scale_mode"
        const val KEY_MARGIN_COLOR = "margin_color"
        const val KEY_FALLBACK_SCALE_MODE = "fallback_scale_mode"
        const val KEY_FALLBACK_MARGIN_COLOR = "fallback_margin_color"
        const val KEY_FALLBACK_MODE = "fallback_mode"
        const val KEY_HAS_CUSTOM_WALLPAPER = "has_custom_wallpaper"
        const val KEY_CUSTOM_WALLPAPER_REVISION = "custom_wallpaper_revision"
        const val KEY_SHOW_PROGRESS_OVERLAY = "show_progress_overlay"
        const val KEY_PROGRESS_OVERLAY_STYLE = "progress_overlay_style"
        const val KEY_PROGRESS_FORMAT = "progress_format"
        const val KEY_PROGRESS_POS_PREFIX = "progress_pos_"
        const val KEY_LAST_SYNCED_UUID = "last_synced_book_uuid"
        const val KEY_LAST_SYNCED_TITLE = "last_synced_book_title"
        const val KEY_LAST_SYNCED_CACHE_KEY = "last_synced_cache_key"
        const val KEY_LAST_SYNCED_TIMESTAMP = "last_synced_timestamp"
        const val KEY_LAST_SYNCED_SIZE_BYTES = "last_synced_size_bytes"
        const val KEY_LAST_SYNCED_WRITE_METHOD = "last_synced_write_method"
        const val KEY_LAST_SYNCED_MEDIA_URI = "last_synced_media_uri"
        const val KEY_LAST_SYNCED_TRIGGER_SOURCE = "last_synced_trigger_source"
        const val KEY_APP_ENABLED = "app_enabled"
        const val KEY_AUTO_SYNC_ENABLED = "auto_sync_enabled"
        const val KEY_NAVIBALL_QUICK_SYNC = "naviball_quick_sync"
        const val KEY_HAS_COMPLETED_ONBOARDING = "has_completed_onboarding"
        const val KEY_ONBOARDING_STAGE = "onboarding_stage"
        const val KEY_ONBOARDING_LINK_CONFIRMED = "onboarding_link_confirmed"
        const val KEY_RESUME_SETTINGS_ON_LAUNCH = "resume_settings_on_launch"
        const val KEY_SELECTED_LANGUAGE = "selected_language"
        const val KEY_APP_UI_SCALE = "app_ui_scale"
        const val KEY_QUICK_TILE_ADDED = "quick_tile_added"
        const val KEY_CRASH_REPORTING_ENABLED = "crash_reporting_enabled"
        const val KEY_CACHED_PANEL_WIDTH = "cached_panel_width"
        const val KEY_CACHED_PANEL_HEIGHT = "cached_panel_height"
        const val KEY_DEFAULT_CROP_X = "default_crop_x"
        const val KEY_DEFAULT_CROP_Y = "default_crop_y"

        const val WALLPAPER_FILENAME = "fallback_wallpaper.img"
        val APP_UI_SCALE_OPTIONS = listOf(0.9f, 1.0f, 1.15f, 1.25f)

        fun sanitizeAppUiScale(value: Float): Float =
            APP_UI_SCALE_OPTIONS.minByOrNull { kotlin.math.abs(it - value) } ?: 1.0f
    }

    private val prefs by lazy {
        @Suppress("DEPRECATION")
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE or Context.MODE_MULTI_PROCESS)
    }

    fun loadConfig(): RenderConfig {
        val scaleStr = prefs.getString(KEY_SCALE_MODE, ScaleMode.FIT_CENTER.name)
        val marginStr = prefs.getString(KEY_MARGIN_COLOR, MarginColor.WHITE.name)
        val fallbackStr = prefs.getString(KEY_FALLBACK_MODE, FallbackMode.TYPOGRAPHIC_COVER.name)
        val hasWallpaperFlag = prefs.getBoolean(KEY_HAS_CUSTOM_WALLPAPER, false)
        val wallpaperFile = getWallpaperFile()
        val hasValidWallpaper = hasWallpaperFlag && wallpaperFile.exists() && wallpaperFile.length() > 0
        val wallpaperRevision = if (hasValidWallpaper) {
            prefs.getLong(KEY_CUSTOM_WALLPAPER_REVISION, wallpaperFile.lastModified())
        } else {
            0L
        }

        val scaleMode = parseScaleMode(scaleStr, ScaleMode.FIT_CENTER)
        val marginColor = parseMarginColor(marginStr, MarginColor.WHITE)

        // Default fallback framing to the existing Cover Art setting on upgrade
        // until the user explicitly sets a separate Fallback framing preference.
        val fallbackScaleStr = prefs.getString(KEY_FALLBACK_SCALE_MODE, null)
        val fallbackMarginStr = prefs.getString(KEY_FALLBACK_MARGIN_COLOR, null)
        val fallbackScaleMode = if (fallbackScaleStr != null) {
            parseScaleMode(fallbackScaleStr, scaleMode)
        } else {
            scaleMode
        }
        val fallbackMarginColor = if (fallbackMarginStr != null) {
            parseMarginColor(fallbackMarginStr, marginColor)
        } else {
            marginColor
        }

        val fallbackMode = try {
            FallbackMode.valueOf(fallbackStr ?: FallbackMode.TYPOGRAPHIC_COVER.name)
        } catch (_: IllegalArgumentException) {
            FallbackMode.TYPOGRAPHIC_COVER
        }

        val showProgressOverlay = prefs.getBoolean(KEY_SHOW_PROGRESS_OVERLAY, false)
        val progressOverlayStyle = try {
            ProgressOverlayStyle.valueOf(
                prefs.getString(KEY_PROGRESS_OVERLAY_STYLE, ProgressOverlayStyle.EDGE_BAR.name)
                    ?: ProgressOverlayStyle.EDGE_BAR.name
            )
        } catch (_: IllegalArgumentException) {
            ProgressOverlayStyle.EDGE_BAR
        }
        val progressFormat = try {
            ProgressFormat.valueOf(
                prefs.getString(KEY_PROGRESS_FORMAT, ProgressFormat.PERCENT.name)
                    ?: ProgressFormat.PERCENT.name
            )
        } catch (_: IllegalArgumentException) {
            ProgressFormat.PERCENT
        }

        val progressPositions = ProgressOverlayStyle.entries.associateWith { style ->
            val defaultPos = ProgressOverlayPosition.defaultFor(style)
            val raw = prefs.getString("$KEY_PROGRESS_POS_PREFIX${style.name}", defaultPos.name)
            val parsed = try {
                ProgressOverlayPosition.valueOf(raw ?: defaultPos.name)
            } catch (_: IllegalArgumentException) {
                defaultPos
            }
            if (parsed in ProgressOverlayPosition.optionsFor(style)) parsed else defaultPos
        }

        return RenderConfig(
            scaleMode = scaleMode,
            marginColor = marginColor,
            fallbackScaleMode = fallbackScaleMode,
            fallbackMarginColor = fallbackMarginColor,
            fallbackMode = fallbackMode,
            hasCustomWallpaper = hasValidWallpaper,
            customWallpaperRevision = wallpaperRevision,
            showProgressOverlay = showProgressOverlay,
            progressOverlayStyle = progressOverlayStyle,
            progressFormat = progressFormat,
            progressPositions = progressPositions
        )
    }

    private fun parseScaleMode(raw: String?, default: ScaleMode): ScaleMode = try {
        ScaleMode.valueOf(raw ?: default.name)
    } catch (_: IllegalArgumentException) {
        default
    }

    private fun parseMarginColor(raw: String?, default: MarginColor): MarginColor = try {
        MarginColor.valueOf(raw ?: default.name)
    } catch (_: IllegalArgumentException) {
        default
    }

    fun setScaleMode(mode: ScaleMode) {
        prefs.edit { putString(KEY_SCALE_MODE, mode.name) }
    }

    fun setMarginColor(color: MarginColor) {
        prefs.edit { putString(KEY_MARGIN_COLOR, color.name) }
    }

    fun setFallbackScaleMode(mode: ScaleMode) {
        prefs.edit { putString(KEY_FALLBACK_SCALE_MODE, mode.name) }
    }

    fun setFallbackMarginColor(color: MarginColor) {
        prefs.edit { putString(KEY_FALLBACK_MARGIN_COLOR, color.name) }
    }

    fun setFallbackMode(mode: FallbackMode) {
        prefs.edit { putString(KEY_FALLBACK_MODE, mode.name) }
    }

    fun setShowProgressOverlay(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_SHOW_PROGRESS_OVERLAY, enabled) }
    }

    fun setProgressOverlayStyle(style: ProgressOverlayStyle) {
        prefs.edit { putString(KEY_PROGRESS_OVERLAY_STYLE, style.name) }
    }

    fun setProgressFormat(format: ProgressFormat) {
        prefs.edit { putString(KEY_PROGRESS_FORMAT, format.name) }
    }

    fun setProgressOverlayPosition(style: ProgressOverlayStyle, position: ProgressOverlayPosition) {
        val allowed = ProgressOverlayPosition.optionsFor(style)
        val sanitized = if (position in allowed) position else ProgressOverlayPosition.defaultFor(style)
        prefs.edit(commit = true) {
            putString("$KEY_PROGRESS_POS_PREFIX${style.name}", sanitized.name)
        }
    }

    fun getDefaultCropOffset(): Pair<Float, Float> {
        val x = prefs.getFloat(KEY_DEFAULT_CROP_X, 0.5f).coerceIn(0f, 1f)
        val y = prefs.getFloat(KEY_DEFAULT_CROP_Y, 0.5f).coerceIn(0f, 1f)
        return x to y
    }

    fun setDefaultCropOffset(offsetX: Float, offsetY: Float) {
        prefs.edit(commit = true) {
            putFloat(KEY_DEFAULT_CROP_X, offsetX.coerceIn(0f, 1f))
            putFloat(KEY_DEFAULT_CROP_Y, offsetY.coerceIn(0f, 1f))
        }
    }

    fun getCropOffset(uuid: String): Pair<Float, Float> {
        val (defaultX, defaultY) = getDefaultCropOffset()
        val x = if (prefs.contains("crop_x_$uuid")) {
            prefs.getFloat("crop_x_$uuid", defaultX)
        } else {
            defaultX
        }
        val y = if (prefs.contains("crop_y_$uuid")) {
            prefs.getFloat("crop_y_$uuid", defaultY)
        } else {
            defaultY
        }
        return x.coerceIn(0f, 1f) to y.coerceIn(0f, 1f)
    }

    fun setCropOffset(
        uuid: String,
        offsetX: Float,
        offsetY: Float,
        updateDefault: Boolean = true
    ) {
        val clampedX = offsetX.coerceIn(0f, 1f)
        val clampedY = offsetY.coerceIn(0f, 1f)
        prefs.edit(commit = true) {
            putFloat("crop_x_$uuid", clampedX)
            putFloat("crop_y_$uuid", clampedY)
            if (updateDefault) {
                putFloat(KEY_DEFAULT_CROP_X, clampedX)
                putFloat(KEY_DEFAULT_CROP_Y, clampedY)
            }
        }
    }

    fun getWallpaperCropOffset(): Pair<Float, Float> {
        val x = prefs.getFloat("crop_x_wallpaper", 0.5f).coerceIn(0f, 1f)
        val y = prefs.getFloat("crop_y_wallpaper", 0.5f).coerceIn(0f, 1f)
        return x to y
    }

    fun setWallpaperCropOffset(offsetX: Float, offsetY: Float) {
        prefs.edit(commit = true) {
            putFloat("crop_x_wallpaper", offsetX.coerceIn(0f, 1f))
            putFloat("crop_y_wallpaper", offsetY.coerceIn(0f, 1f))
        }
    }

    var isAppEnabled: Boolean
        get() = prefs.getBoolean(KEY_APP_ENABLED, true)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_APP_ENABLED, value) }
        }

    var isAutoSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SYNC_ENABLED, false)
        set(value) {
            prefs.edit { putBoolean(KEY_AUTO_SYNC_ENABLED, value) }
        }

    var isNaviBallQuickSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_NAVIBALL_QUICK_SYNC, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_NAVIBALL_QUICK_SYNC, value) }
        }

    var hasCompletedOnboarding: Boolean
        get() = prefs.getBoolean(KEY_HAS_COMPLETED_ONBOARDING, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_HAS_COMPLETED_ONBOARDING, value) }
        }

    var onboardingStage: String?
        get() = prefs.getString(KEY_ONBOARDING_STAGE, null)
        set(value) {
            prefs.edit(commit = true) {
                if (value == null) remove(KEY_ONBOARDING_STAGE) else putString(KEY_ONBOARDING_STAGE, value)
            }
        }

    var onboardingLinkConfirmed: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_LINK_CONFIRMED, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_ONBOARDING_LINK_CONFIRMED, value) }
        }

    fun saveOnboardingProgress(stageName: String, linkConfirmed: Boolean) {
        prefs.edit(commit = true) {
            putString(KEY_ONBOARDING_STAGE, stageName)
            putBoolean(KEY_ONBOARDING_LINK_CONFIRMED, linkConfirmed)
        }
    }

    fun resetOnboardingProgress() {
        prefs.edit(commit = true) {
            remove(KEY_ONBOARDING_STAGE)
            putBoolean(KEY_ONBOARDING_LINK_CONFIRMED, false)
        }
    }

    var resumeSettingsOnLaunch: Boolean
        get() = prefs.getBoolean(KEY_RESUME_SETTINGS_ON_LAUNCH, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_RESUME_SETTINGS_ON_LAUNCH, value) }
        }

    fun consumeResumeSettingsOnLaunch(): Boolean {
        val pending = resumeSettingsOnLaunch
        if (pending) {
            resumeSettingsOnLaunch = false
        }
        return pending
    }

    var selectedLanguageCode: String
        get() = prefs.getString(KEY_SELECTED_LANGUAGE, "EN") ?: "EN"
        set(value) {
            prefs.edit { putString(KEY_SELECTED_LANGUAGE, value) }
        }

    var appUiScale: Float
        get() = sanitizeAppUiScale(prefs.getFloat(KEY_APP_UI_SCALE, 1.0f))
        set(value) {
            prefs.edit(commit = true) { putFloat(KEY_APP_UI_SCALE, sanitizeAppUiScale(value)) }
        }

    var isQuickTileAdded: Boolean
        get() = prefs.getBoolean(KEY_QUICK_TILE_ADDED, false)
        set(value) {
            prefs.edit { putBoolean(KEY_QUICK_TILE_ADDED, value) }
        }

    var isCrashReportingEnabled: Boolean
        get() = prefs.getBoolean(KEY_CRASH_REPORTING_ENABLED, true)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_CRASH_REPORTING_ENABLED, value) }
        }

    fun setCachedPanelDimensions(width: Int, height: Int) {
        if (width > 0 && height > 0) {
            prefs.edit {
                putInt(KEY_CACHED_PANEL_WIDTH, width)
                putInt(KEY_CACHED_PANEL_HEIGHT, height)
            }
        }
    }

    fun getCachedPanelDimensions(): Pair<Int, Int>? {
        val w = prefs.getInt(KEY_CACHED_PANEL_WIDTH, 0)
        val h = prefs.getInt(KEY_CACHED_PANEL_HEIGHT, 0)
        return if (w > 0 && h > 0) w to h else null
    }

    @Suppress("unused")
    var lastSyncedBookUuid: String?
        get() = prefs.getString(KEY_LAST_SYNCED_UUID, null)
        set(value) {
            prefs.edit { putString(KEY_LAST_SYNCED_UUID, value) }
        }

    fun recordSuccessfulSync(
        uuid: String,
        title: String,
        cacheKey: String,
        timestampMillis: Long,
        fileSizeBytes: Long,
        writeMethod: String,
        mediaUri: String?,
        triggerSource: String = "Manual In-App"
    ) {
        prefs.edit {
            putString(KEY_LAST_SYNCED_UUID, uuid)
            putString(KEY_LAST_SYNCED_TITLE, title)
            putString(KEY_LAST_SYNCED_CACHE_KEY, cacheKey)
            putLong(KEY_LAST_SYNCED_TIMESTAMP, timestampMillis)
            putLong(KEY_LAST_SYNCED_SIZE_BYTES, fileSizeBytes)
            putString(KEY_LAST_SYNCED_WRITE_METHOD, writeMethod)
            putString(KEY_LAST_SYNCED_MEDIA_URI, mediaUri)
            putString(KEY_LAST_SYNCED_TRIGGER_SOURCE, triggerSource)
        }
    }

    fun loadSyncHistory(): SyncHistoryRecord {
        return SyncHistoryRecord(
            lastSyncedBookUuid = prefs.getString(KEY_LAST_SYNCED_UUID, null),
            lastSyncedBookTitle = prefs.getString(KEY_LAST_SYNCED_TITLE, null),
            lastSyncedCacheKey = prefs.getString(KEY_LAST_SYNCED_CACHE_KEY, null),
            lastSyncedTimestampMillis = prefs.getLong(KEY_LAST_SYNCED_TIMESTAMP, 0L),
            lastSyncedFileSizeBytes = prefs.getLong(KEY_LAST_SYNCED_SIZE_BYTES, 0L),
            lastSyncedWriteMethod = prefs.getString(KEY_LAST_SYNCED_WRITE_METHOD, null),
            lastSyncedMediaUri = prefs.getString(KEY_LAST_SYNCED_MEDIA_URI, null),
            lastSyncedTriggerSource = prefs.getString(KEY_LAST_SYNCED_TRIGGER_SOURCE, null)
        )
    }

    fun getWallpaperFile(): File {
        return File(context.filesDir, WALLPAPER_FILENAME)
    }

    fun getCustomWallpaperLastModified(): Long {
        val file = getWallpaperFile()
        return if (file.exists()) file.lastModified() else 0L
    }

    fun saveCustomWallpaper(inputStream: InputStream): Boolean {
        return try {
            val targetFile = getWallpaperFile()
            val tempFile = File(context.filesDir, "$WALLPAPER_FILENAME.tmp")
            inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            if (tempFile.exists() && tempFile.length() > 0) {
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                val renamed = tempFile.renameTo(targetFile)
                if (renamed) {
                    val nextRevision = prefs.getLong(KEY_CUSTOM_WALLPAPER_REVISION, 0L) + 1L
                    prefs.edit {
                        putBoolean(KEY_HAS_CUSTOM_WALLPAPER, true)
                        putLong(KEY_CUSTOM_WALLPAPER_REVISION, nextRevision)
                        putFloat("crop_x_wallpaper", 0.5f)
                        putFloat("crop_y_wallpaper", 0.5f)
                    }
                    true
                } else {
                    tempFile.delete()
                    false
                }
            } else {
                tempFile.delete()
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun removeCustomWallpaper(): Boolean {
        return try {
            val targetFile = getWallpaperFile()
            if (targetFile.exists()) {
                targetFile.delete()
            }
            prefs.edit { putBoolean(KEY_HAS_CUSTOM_WALLPAPER, false) }
            true
        } catch (_: Exception) {
            false
        }
    }
}
