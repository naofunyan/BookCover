package com.naofunyan.bookcover.preferences

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.service.ForegroundReaderEvent
import com.naofunyan.bookcover.updates.GithubReleaseInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

enum class ScaleMode {
    FIT_CENTER,
    CENTER_CROP,
    STRETCH,
    FRAMED
}

enum class MarginColor {
    AUTO,
    WHITE,
    BLACK
}

enum class CanvasOrientation {
    AUTO,
    PORTRAIT,
    LANDSCAPE
}

enum class FallbackMode {
    TYPOGRAPHIC_COVER,
    CUSTOM_WALLPAPER
}

enum class TypographicStyle(
    @param:StringRes val displayNameRes: Int,
    @param:StringRes val descriptionRes: Int
) {
    CLASSIC(
        displayNameRes = R.string.framing_typo_style_classic,
        descriptionRes = R.string.framing_typo_style_classic_desc
    ),
    SWISS_GRID(
        displayNameRes = R.string.framing_typo_style_swiss_grid,
        descriptionRes = R.string.framing_typo_style_swiss_grid_desc
    ),
    SPINE(
        displayNameRes = R.string.framing_typo_style_spine,
        descriptionRes = R.string.framing_typo_style_spine_desc
    ),
    POSTER(
        displayNameRes = R.string.framing_typo_style_poster,
        descriptionRes = R.string.framing_typo_style_poster_desc
    ),
    LITERARY(
        displayNameRes = R.string.framing_typo_style_literary,
        descriptionRes = R.string.framing_typo_style_literary_desc
    ),
    ART_DECO(
        displayNameRes = R.string.framing_typo_style_art_deco,
        descriptionRes = R.string.framing_typo_style_art_deco_desc
    ),
    OBI(
        displayNameRes = R.string.framing_typo_style_obi,
        descriptionRes = R.string.framing_typo_style_obi_desc
    )
}

enum class SideButtonAction(
    @param:StringRes val shortLabelRes: Int,
    @param:StringRes val displayNameRes: Int,
    @param:StringRes val descriptionRes: Int
) {
    SCROLL_PAGE(
        shortLabelRes = R.string.settings_side_buttons_short_scroll,
        displayNameRes = R.string.settings_side_buttons_opt_scroll,
        descriptionRes = R.string.settings_side_buttons_desc_scroll
    ),
    SWITCH_TABS(
        shortLabelRes = R.string.settings_side_buttons_short_tabs,
        displayNameRes = R.string.settings_side_buttons_opt_tabs,
        descriptionRes = R.string.settings_side_buttons_desc_tabs
    ),
    ROTATE_COVER(
        shortLabelRes = R.string.settings_side_buttons_short_rotate,
        displayNameRes = R.string.settings_side_buttons_opt_rotate,
        descriptionRes = R.string.settings_side_buttons_desc_rotate
    ),
    SYSTEM_VOLUME(
        shortLabelRes = R.string.settings_side_buttons_short_volume,
        displayNameRes = R.string.settings_side_buttons_opt_volume,
        descriptionRes = R.string.settings_side_buttons_desc_volume
    )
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

enum class OwnerInfoPosition(@param:StringRes val displayNameRes: Int) {
    BOTTOM(R.string.preview_align_bottom_short),
    TOP(R.string.preview_align_top_short)
}

enum class ProgressOverlayPosition(@param:StringRes val displayNameRes: Int) {
    TOP(R.string.preview_align_top_short),
    BOTTOM(R.string.preview_align_bottom_short),
    LEFT(R.string.preview_align_left_short),
    RIGHT(R.string.preview_align_right_short),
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
    val canvasOrientation: CanvasOrientation = CanvasOrientation.AUTO,
    val fallbackScaleMode: ScaleMode = ScaleMode.FIT_CENTER,
    val fallbackMarginColor: MarginColor = marginColor,
    val fallbackCanvasOrientation: CanvasOrientation = canvasOrientation,
    val fallbackMode: FallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
    val typographicStyle: TypographicStyle = TypographicStyle.CLASSIC,
    val hasCustomWallpaper: Boolean = false,
    val customWallpaperRevision: Long = 0L,
    val showProgressOverlay: Boolean = false,
    val progressOverlayStyle: ProgressOverlayStyle = ProgressOverlayStyle.EDGE_BAR,
    val progressFormat: ProgressFormat = ProgressFormat.PERCENT,
    val progressPositions: Map<ProgressOverlayStyle, ProgressOverlayPosition> = emptyMap(),
    val einkEnhancementEnabled: Boolean = true,
    val privacyModeEnabled: Boolean = false,
    val privacyExclusions: PrivacyExclusionsConfig = PrivacyExclusionsConfig(),
    val ownerInfoText: String = "",
    val ownerInfoPosition: OwnerInfoPosition = OwnerInfoPosition.BOTTOM
) {
    val hasOwnerInfo: Boolean
        get() = ownerInfoText.isNotBlank()

    fun effectiveScaleMode(isFallback: Boolean): ScaleMode =
        if (isFallback) fallbackScaleMode else scaleMode

    fun effectiveMarginColor(isFallback: Boolean): MarginColor =
        if (isFallback) fallbackMarginColor else marginColor

    fun effectiveTypographicMarginColor(): MarginColor =
        if (fallbackMarginColor == MarginColor.BLACK) MarginColor.BLACK else MarginColor.WHITE

    fun effectiveCanvasOrientation(isFallback: Boolean): CanvasOrientation =
        if (isFallback) fallbackCanvasOrientation else canvasOrientation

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
    val lastSyncedWriteMethod: String? = null,
    val lastSyncedMediaUri: String? = null,
    val lastSyncedProgressSignature: String? = null,
    val lastSyncedConfigFingerprint: String? = null,
    val lastSyncedSidecarPath: String? = null,
    val lastSyncedSidecarLastModified: Long = 0L,
    val lastSyncedSidecarSize: Long = 0L
)

data class LastBookCoverSnapshot(
    val uuid: String,
    val title: String,
    val bookPath: String = "",
    val extension: String = "",
    val cacheKey: String = "",
    val progressSignature: String? = null,
    val configFingerprint: String? = null,
    val sidecarCoverPath: String? = null,
    val sidecarFileLastModified: Long = 0L,
    val sidecarFileSize: Long = 0L
)

class SyncPreferences(private val context: Context) {

    companion object {
        const val PREFS_NAME = "bookcover_sync_prefs"
        const val KEY_SCALE_MODE = "scale_mode"
        const val KEY_MARGIN_COLOR = "margin_color"
        const val KEY_CANVAS_ORIENTATION = "canvas_orientation"
        const val KEY_FALLBACK_SCALE_MODE = "fallback_scale_mode"
        const val KEY_FALLBACK_MARGIN_COLOR = "fallback_margin_color"
        const val KEY_FALLBACK_CANVAS_ORIENTATION = "fallback_canvas_orientation"
        const val KEY_FALLBACK_MODE = "fallback_mode"
        const val KEY_TYPOGRAPHIC_STYLE = "typographic_style"
        const val MAX_PICKABLE_COVER_PAGES = 6
        const val KEY_COVER_PAGE_PREFIX = "cover_page_"
        const val KEY_FORCE_FALLBACK_PREFIX = "force_fallback_"
        private const val KEY_HAS_CUSTOM_WALLPAPER = "has_custom_wallpaper"
        private const val KEY_CUSTOM_WALLPAPER_REVISION = "custom_wallpaper_revision"
        private const val KEY_SHOW_PROGRESS_OVERLAY = "show_progress_overlay"
        const val KEY_PROGRESS_OVERLAY_STYLE = "progress_overlay_style"
        const val KEY_PROGRESS_FORMAT = "progress_format"
        const val KEY_PROGRESS_POS_PREFIX = "progress_pos_"
        const val MAX_OWNER_INFO_LENGTH = 60
        const val KEY_OWNER_INFO_TEXT = "owner_info_text"
        const val KEY_OWNER_INFO_POSITION = "owner_info_position"
        const val KEY_EINK_ENHANCEMENT_ENABLED = "eink_enhancement_enabled"
        const val KEY_PRIVACY_MODE_ENABLED = "privacy_mode_enabled"
        const val KEY_PRIVACY_TILE_ADDED = "privacy_tile_added"
        const val KEY_HIDE_READING_BANNER_IN_PRIVACY = "privacy_hide_reading_banner"
        const val KEY_HIDDEN_BOOK_BEHAVIOR = "privacy_hidden_book_behavior"
        const val KEY_IGNORED_FORMATS = "privacy_ignored_formats"
        const val KEY_IGNORED_FOLDERS = "privacy_ignored_folders"
        const val KEY_HIDDEN_BOOKS_JSON = "privacy_hidden_books_json"
        private const val KEY_HIDDEN_BOOKS_SORT_ORDER = "hidden_books_sort_order"
        private const val KEY_EXCLUDED_FOLDERS_SORT_ORDER = "excluded_folders_sort_order"
        private const val KEY_LAST_SYNCED_UUID = "last_synced_book_uuid"
        private const val KEY_LAST_SYNCED_TITLE = "last_synced_book_title"
        private const val KEY_LAST_SYNCED_CACHE_KEY = "last_synced_cache_key"
        private const val KEY_LAST_SYNCED_TIMESTAMP = "last_synced_timestamp"
        private const val KEY_LAST_SYNCED_WRITE_METHOD = "last_synced_write_method"
        private const val KEY_LAST_SYNCED_MEDIA_URI = "last_synced_media_uri"
        private const val KEY_LAST_SYNCED_PROGRESS_SIG = "last_synced_progress_sig"
        private const val KEY_LAST_SYNCED_CONFIG_FINGERPRINT = "last_synced_config_fingerprint"
        private const val KEY_LAST_SYNCED_SIDECAR_PATH = "last_synced_sidecar_path"
        private const val KEY_LAST_SYNCED_SIDECAR_MTIME = "last_synced_sidecar_mtime"
        private const val KEY_LAST_SYNCED_SIDECAR_SIZE = "last_synced_sidecar_size"
        private const val KEY_LAST_BOOK_SNAPSHOT_UUID = "last_book_snapshot_uuid"
        private const val KEY_LAST_BOOK_SNAPSHOT_TITLE = "last_book_snapshot_title"
        private const val KEY_LAST_BOOK_SNAPSHOT_PATH = "last_book_snapshot_path"
        private const val KEY_LAST_BOOK_SNAPSHOT_EXTENSION = "last_book_snapshot_extension"
        private const val KEY_LAST_BOOK_SNAPSHOT_CACHE_KEY = "last_book_snapshot_cache_key"
        private const val KEY_LAST_BOOK_SNAPSHOT_PROGRESS_SIG = "last_book_snapshot_progress_sig"
        private const val KEY_LAST_BOOK_SNAPSHOT_CONFIG_FINGERPRINT = "last_book_snapshot_config_fingerprint"
        private const val KEY_LAST_BOOK_SNAPSHOT_SIDECAR_PATH = "last_book_snapshot_sidecar_path"
        private const val KEY_LAST_BOOK_SNAPSHOT_SIDECAR_MTIME = "last_book_snapshot_sidecar_mtime"
        private const val KEY_LAST_BOOK_SNAPSHOT_SIDECAR_SIZE = "last_book_snapshot_sidecar_size"
        private const val KEY_PREV_BOOK_SNAPSHOT_UUID = "prev_book_snapshot_uuid"
        private const val KEY_PREV_BOOK_SNAPSHOT_TITLE = "prev_book_snapshot_title"
        private const val KEY_PREV_BOOK_SNAPSHOT_PATH = "prev_book_snapshot_path"
        private const val KEY_PREV_BOOK_SNAPSHOT_EXTENSION = "prev_book_snapshot_extension"
        private const val KEY_PREV_BOOK_SNAPSHOT_CACHE_KEY = "prev_book_snapshot_cache_key"
        private const val KEY_PREV_BOOK_SNAPSHOT_PROGRESS_SIG = "prev_book_snapshot_progress_sig"
        private const val KEY_PREV_BOOK_SNAPSHOT_CONFIG_FINGERPRINT = "prev_book_snapshot_config_fingerprint"
        private const val KEY_PREV_BOOK_SNAPSHOT_SIDECAR_PATH = "prev_book_snapshot_sidecar_path"
        private const val KEY_PREV_BOOK_SNAPSHOT_SIDECAR_MTIME = "prev_book_snapshot_sidecar_mtime"
        private const val KEY_PREV_BOOK_SNAPSHOT_SIDECAR_SIZE = "prev_book_snapshot_sidecar_size"
        private const val KEY_APP_ENABLED = "app_enabled"
        private const val KEY_AUTO_SYNC_ENABLED = "auto_sync_enabled"
        private const val KEY_NAVIBALL_QUICK_SYNC = "naviball_quick_sync"
        private const val KEY_SIDE_BUTTON_ACTION = "side_button_action"
        private const val KEY_HAS_COMPLETED_ONBOARDING = "has_completed_onboarding"
        private const val KEY_ONBOARDING_STAGE = "onboarding_stage"
        private const val KEY_BOOX_FREEZE_OPENED = "boox_freeze_opened"
        private const val KEY_BOOX_FREEZE_CONFIRMED = "boox_freeze_confirmed"
        private const val KEY_ONBOARDING_LINK_CONFIRMED = "onboarding_link_confirmed"
        private const val KEY_RESUME_SETTINGS_ON_LAUNCH = "resume_settings_on_launch"
        private const val KEY_SELECTED_LANGUAGE = "selected_language"
        private const val KEY_APP_UI_SCALE = "app_ui_scale"
        private const val KEY_QUICK_TILE_ADDED = "quick_tile_added"
        private const val KEY_CRASH_REPORTING_ENABLED = "crash_reporting_enabled"
        private const val KEY_BATTERY_MONITOR_ENABLED = "battery_monitor_enabled"
        private const val KEY_READER_ENABLED_PREFIX = "reader_source_enabled_"
        private const val KEY_READER_FOLDER_PREFIX = "reader_source_folder_"
        private const val KEY_USAGE_ACCESS_TIE_BREAKER = "usage_access_tie_breaker_enabled"
        private const val KEY_OBSERVED_FOREGROUND_READER_PKG = "observed_foreground_reader_pkg"
        private const val KEY_OBSERVED_FOREGROUND_READER_TS = "observed_foreground_reader_ts"
        private const val KEY_CACHED_PANEL_WIDTH = "cached_panel_width"
        private const val KEY_CACHED_PANEL_HEIGHT = "cached_panel_height"
        private const val KEY_DEFAULT_CROP_X = "default_crop_x"
        private const val KEY_DEFAULT_CROP_Y = "default_crop_y"
        private const val KEY_WALLPAPER_CROP_X = "crop_x_wallpaper"
        private const val KEY_WALLPAPER_CROP_Y = "crop_y_wallpaper"
        private const val KEY_WALLPAPER_ROTATION = "rotation_wallpaper"
        private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_ms"
        private const val KEY_LAST_UPDATE_ETAG = "last_update_etag"
        private const val KEY_CACHED_UPDATE_TAG = "cached_update_tag"
        private const val KEY_CACHED_UPDATE_URL = "cached_update_url"
        private const val KEY_CACHED_UPDATE_NOTES = "cached_update_notes"
        private const val KEY_CACHED_UPDATE_APK_NAME = "cached_update_apk_name"
        private const val KEY_CACHED_UPDATE_APK_URL = "cached_update_apk_url"
        private const val KEY_CACHED_UPDATE_APK_SIZE = "cached_update_apk_size"
        private const val KEY_CACHED_UPDATE_CHECKSUM_URL = "cached_update_checksum_url"

        const val AUTO_UPDATE_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
        private const val WALLPAPER_FILENAME = "fallback_wallpaper.img"
        private const val LAST_BOOK_COVER_FILENAME = "last_synced_book_cover.png"
        private const val PREV_BOOK_COVER_FILENAME = "prev_synced_book_cover.png"
        val APP_UI_SCALE_OPTIONS = listOf(0.9f, 1.0f, 1.15f, 1.25f)

        fun sanitizeAppUiScale(value: Float): Float =
            APP_UI_SCALE_OPTIONS.minByOrNull { kotlin.math.abs(it - value) } ?: 1.0f

        fun sanitizeOwnerInfoText(raw: String): String =
            raw.replace(Regex("[\\r\\n\\t]+"), " ")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
                .take(MAX_OWNER_INFO_LENGTH)
                .trimEnd()

        fun normalizeRotationDegrees(degrees: Int): Int {
            val normalized = ((degrees % 360) + 360) % 360
            return when {
                normalized in 45..134 -> 90
                normalized in 135..224 -> 180
                normalized in 225..314 -> 270
                else -> 0
            }
        }
    }

    @Suppress("DEPRECATION")
    private val prefs
        get() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE or Context.MODE_MULTI_PROCESS)

    private inline fun <reified T : Enum<T>> readEnum(key: String, default: T): T {
        val raw = prefs.getString(key, null) ?: return default
        return try {
            enumValueOf<T>(raw)
        } catch (_: IllegalArgumentException) {
            default
        }
    }

    fun loadConfig(): RenderConfig {
        val hasWallpaperFlag = prefs.getBoolean(KEY_HAS_CUSTOM_WALLPAPER, false)
        val wallpaperFile = getWallpaperFile()
        val hasValidWallpaper = hasWallpaperFlag && wallpaperFile.exists() && wallpaperFile.length() > 0
        val wallpaperRevision = if (hasValidWallpaper) {
            prefs.getLong(KEY_CUSTOM_WALLPAPER_REVISION, wallpaperFile.lastModified())
        } else {
            0L
        }

        val scaleMode = readEnum(KEY_SCALE_MODE, ScaleMode.FIT_CENTER)
        val isExistingInstall = prefs.getBoolean(KEY_HAS_COMPLETED_ONBOARDING, false) ||
            prefs.getLong(KEY_LAST_SYNCED_TIMESTAMP, 0L) > 0L
        val defaultMargin = if (isExistingInstall) MarginColor.WHITE else MarginColor.AUTO
        val marginColor = if (prefs.contains(KEY_MARGIN_COLOR)) {
            readEnum(KEY_MARGIN_COLOR, defaultMargin)
        } else {
            prefs.edit(commit = true) { putString(KEY_MARGIN_COLOR, defaultMargin.name) }
            defaultMargin
        }
        val canvasOrientation = readEnum(KEY_CANVAS_ORIENTATION, CanvasOrientation.AUTO)

        // Default fallback scaling to FIT_CENTER ("Fit Cover") so switching to Custom Image
        // shows the full image without cropping unless the user explicitly chooses Fill Screen.
        val fallbackScaleMode = readEnum(KEY_FALLBACK_SCALE_MODE, ScaleMode.FIT_CENTER)
        val fallbackMarginColor = readEnum(KEY_FALLBACK_MARGIN_COLOR, marginColor)
        val fallbackCanvasOrientation = readEnum(KEY_FALLBACK_CANVAS_ORIENTATION, canvasOrientation)
        val fallbackMode = readEnum(KEY_FALLBACK_MODE, FallbackMode.TYPOGRAPHIC_COVER)
        val typographicStyle = readEnum(KEY_TYPOGRAPHIC_STYLE, TypographicStyle.CLASSIC)

        val showProgressOverlay = prefs.getBoolean(KEY_SHOW_PROGRESS_OVERLAY, false)
        val progressOverlayStyle = readEnum(KEY_PROGRESS_OVERLAY_STYLE, ProgressOverlayStyle.EDGE_BAR)
        val progressFormat = readEnum(KEY_PROGRESS_FORMAT, ProgressFormat.PERCENT)

        val progressPositions = ProgressOverlayStyle.entries.associateWith { style ->
            val defaultPos = ProgressOverlayPosition.defaultFor(style)
            val parsed = readEnum("$KEY_PROGRESS_POS_PREFIX${style.name}", defaultPos)
            if (parsed in ProgressOverlayPosition.optionsFor(style)) parsed else defaultPos
        }
        val einkEnhancementEnabled = prefs.getBoolean(KEY_EINK_ENHANCEMENT_ENABLED, true)
        val privacyModeEnabled = prefs.getBoolean(KEY_PRIVACY_MODE_ENABLED, false)
        val privacyExclusions = loadPrivacyExclusions()
        val ownerInfoText = sanitizeOwnerInfoText(prefs.getString(KEY_OWNER_INFO_TEXT, "").orEmpty())
        val ownerInfoPosition = readEnum(KEY_OWNER_INFO_POSITION, OwnerInfoPosition.BOTTOM)

        return RenderConfig(
            scaleMode = scaleMode,
            marginColor = marginColor,
            canvasOrientation = canvasOrientation,
            fallbackScaleMode = fallbackScaleMode,
            fallbackMarginColor = fallbackMarginColor,
            fallbackCanvasOrientation = fallbackCanvasOrientation,
            fallbackMode = fallbackMode,
            typographicStyle = typographicStyle,
            hasCustomWallpaper = hasValidWallpaper,
            customWallpaperRevision = wallpaperRevision,
            showProgressOverlay = showProgressOverlay,
            progressOverlayStyle = progressOverlayStyle,
            progressFormat = progressFormat,
            progressPositions = progressPositions,
            einkEnhancementEnabled = einkEnhancementEnabled,
            privacyModeEnabled = privacyModeEnabled,
            privacyExclusions = privacyExclusions,
            ownerInfoText = ownerInfoText,
            ownerInfoPosition = ownerInfoPosition
        )
    }

    fun setScaleMode(mode: ScaleMode) {
        prefs.edit(commit = true) { putString(KEY_SCALE_MODE, mode.name) }
    }

    fun setMarginColor(color: MarginColor) {
        prefs.edit(commit = true) { putString(KEY_MARGIN_COLOR, color.name) }
    }

    fun setCanvasOrientation(orientation: CanvasOrientation) {
        prefs.edit(commit = true) { putString(KEY_CANVAS_ORIENTATION, orientation.name) }
    }

    fun setFallbackScaleMode(mode: ScaleMode) {
        prefs.edit(commit = true) { putString(KEY_FALLBACK_SCALE_MODE, mode.name) }
    }

    fun setFallbackMarginColor(color: MarginColor) {
        prefs.edit(commit = true) { putString(KEY_FALLBACK_MARGIN_COLOR, color.name) }
    }

    fun setFallbackCanvasOrientation(orientation: CanvasOrientation) {
        prefs.edit(commit = true) { putString(KEY_FALLBACK_CANVAS_ORIENTATION, orientation.name) }
    }

    fun setFallbackMode(mode: FallbackMode) {
        prefs.edit(commit = true) { putString(KEY_FALLBACK_MODE, mode.name) }
    }

    fun setTypographicStyle(style: TypographicStyle) {
        prefs.edit(commit = true) { putString(KEY_TYPOGRAPHIC_STYLE, style.name) }
    }

    fun setShowProgressOverlay(enabled: Boolean) {
        prefs.edit(commit = true) { putBoolean(KEY_SHOW_PROGRESS_OVERLAY, enabled) }
    }

    fun setProgressOverlayStyle(style: ProgressOverlayStyle) {
        prefs.edit(commit = true) { putString(KEY_PROGRESS_OVERLAY_STYLE, style.name) }
    }

    fun setProgressFormat(format: ProgressFormat) {
        prefs.edit(commit = true) { putString(KEY_PROGRESS_FORMAT, format.name) }
    }

    fun setProgressOverlayPosition(style: ProgressOverlayStyle, position: ProgressOverlayPosition) {
        val allowed = ProgressOverlayPosition.optionsFor(style)
        val sanitized = if (position in allowed) position else ProgressOverlayPosition.defaultFor(style)
        prefs.edit(commit = true) {
            putString("$KEY_PROGRESS_POS_PREFIX${style.name}", sanitized.name)
        }
    }

    fun setOwnerInfo(text: String, position: OwnerInfoPosition) {
        val sanitized = sanitizeOwnerInfoText(text)
        prefs.edit(commit = true) {
            putString(KEY_OWNER_INFO_TEXT, sanitized)
            putString(KEY_OWNER_INFO_POSITION, position.name)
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
        val x = prefs.getFloat(KEY_WALLPAPER_CROP_X, 0.5f).coerceIn(0f, 1f)
        val y = prefs.getFloat(KEY_WALLPAPER_CROP_Y, 0.5f).coerceIn(0f, 1f)
        return x to y
    }

    fun setWallpaperCropOffset(offsetX: Float, offsetY: Float) {
        prefs.edit(commit = true) {
            putFloat(KEY_WALLPAPER_CROP_X, offsetX.coerceIn(0f, 1f))
            putFloat(KEY_WALLPAPER_CROP_Y, offsetY.coerceIn(0f, 1f))
        }
    }

    fun getRotationDegrees(uuid: String): Int =
        normalizeRotationDegrees(prefs.getInt("rotation_$uuid", 0))

    fun setRotationDegrees(uuid: String, degrees: Int) {
        prefs.edit(commit = true) {
            putInt("rotation_$uuid", normalizeRotationDegrees(degrees))
        }
    }

    fun getWallpaperRotationDegrees(): Int =
        normalizeRotationDegrees(prefs.getInt(KEY_WALLPAPER_ROTATION, 0))

    fun setWallpaperRotationDegrees(degrees: Int) {
        prefs.edit(commit = true) {
            putInt(KEY_WALLPAPER_ROTATION, normalizeRotationDegrees(degrees))
        }
    }

    fun getCoverPageIndex(uuid: String): Int? {
        val key = "$KEY_COVER_PAGE_PREFIX$uuid"
        if (!prefs.contains(key)) return null
        return prefs.getInt(key, 0).takeIf { it >= 0 }
    }

    fun setCoverPageIndex(uuid: String, pageIndex: Int?) {
        val key = "$KEY_COVER_PAGE_PREFIX$uuid"
        prefs.edit(commit = true) {
            if (pageIndex == null || pageIndex < 0) {
                remove(key)
            } else {
                putInt(key, pageIndex)
            }
        }
    }

    fun isForceFallbackCover(uuid: String): Boolean =
        prefs.getBoolean("$KEY_FORCE_FALLBACK_PREFIX$uuid", false)

    fun setForceFallbackCover(uuid: String, enabled: Boolean) {
        val key = "$KEY_FORCE_FALLBACK_PREFIX$uuid"
        prefs.edit(commit = true) {
            if (enabled) {
                putBoolean(key, true)
            } else {
                remove(key)
            }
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
            prefs.edit(commit = true) { putBoolean(KEY_AUTO_SYNC_ENABLED, value) }
        }

    var isEinkEnhancementEnabled: Boolean
        get() = prefs.getBoolean(KEY_EINK_ENHANCEMENT_ENABLED, true)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_EINK_ENHANCEMENT_ENABLED, value) }
        }

    var isPrivacyModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_PRIVACY_MODE_ENABLED, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_PRIVACY_MODE_ENABLED, value) }
        }

    var isPrivacyTileAdded: Boolean
        get() = prefs.getBoolean(KEY_PRIVACY_TILE_ADDED, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_PRIVACY_TILE_ADDED, value) }
        }

    var hideReadingBannerInPrivacyMode: Boolean
        get() = prefs.getBoolean(KEY_HIDE_READING_BANNER_IN_PRIVACY, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_HIDE_READING_BANNER_IN_PRIVACY, value) }
        }

    var hiddenBooksSortOrder: HiddenBooksSortOrder
        get() = readEnum(KEY_HIDDEN_BOOKS_SORT_ORDER, HiddenBooksSortOrder.NEWEST)
        set(value) {
            prefs.edit(commit = true) { putString(KEY_HIDDEN_BOOKS_SORT_ORDER, value.name) }
        }

    var excludedFoldersSortOrder: HiddenBooksSortOrder
        get() = readEnum(KEY_EXCLUDED_FOLDERS_SORT_ORDER, HiddenBooksSortOrder.NEWEST)
        set(value) {
            prefs.edit(commit = true) { putString(KEY_EXCLUDED_FOLDERS_SORT_ORDER, value.name) }
        }

    var isNaviBallQuickSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_NAVIBALL_QUICK_SYNC, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_NAVIBALL_QUICK_SYNC, value) }
        }

    var sideButtonAction: SideButtonAction
        get() = readEnum(KEY_SIDE_BUTTON_ACTION, SideButtonAction.SCROLL_PAGE)
        set(value) {
            prefs.edit(commit = true) { putString(KEY_SIDE_BUTTON_ACTION, value.name) }
        }

    var hasCompletedOnboarding: Boolean
        get() = prefs.getBoolean(KEY_HAS_COMPLETED_ONBOARDING, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_HAS_COMPLETED_ONBOARDING, value) }
        }

    val onboardingStage: String?
        get() = prefs.getString(KEY_ONBOARDING_STAGE, null)

    val onboardingLinkConfirmed: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_LINK_CONFIRMED, false)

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
            prefs.edit(commit = true) { putString(KEY_SELECTED_LANGUAGE, value) }
        }

    var appUiScale: Float
        get() = sanitizeAppUiScale(prefs.getFloat(KEY_APP_UI_SCALE, 1.0f))
        set(value) {
            prefs.edit(commit = true) { putFloat(KEY_APP_UI_SCALE, sanitizeAppUiScale(value)) }
        }

    var isQuickTileAdded: Boolean
        get() = prefs.getBoolean(KEY_QUICK_TILE_ADDED, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_QUICK_TILE_ADDED, value) }
        }

    var hasOpenedBooxFreeze: Boolean
        get() = prefs.getBoolean(KEY_BOOX_FREEZE_OPENED, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_BOOX_FREEZE_OPENED, value) }
        }

    var isBooxFreezeConfirmed: Boolean
        get() = prefs.getBoolean(KEY_BOOX_FREEZE_CONFIRMED, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_BOOX_FREEZE_CONFIRMED, value) }
        }

    var isCrashReportingEnabled: Boolean
        get() = prefs.getBoolean(KEY_CRASH_REPORTING_ENABLED, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_CRASH_REPORTING_ENABLED, value) }
        }

    var isBatteryMonitorEnabled: Boolean
        get() = prefs.getBoolean(KEY_BATTERY_MONITOR_ENABLED, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_BATTERY_MONITOR_ENABLED, value) }
        }

    fun isReaderSourceEnabled(sourceId: String): Boolean {
        val defaultEnabled = sourceId == ReaderSourceIds.NEOREADER
        return prefs.getBoolean("$KEY_READER_ENABLED_PREFIX$sourceId", defaultEnabled)
    }

    fun setReaderSourceEnabled(sourceId: String, enabled: Boolean) {
        prefs.edit(commit = true) { putBoolean("$KEY_READER_ENABLED_PREFIX$sourceId", enabled) }
    }

    fun getReaderCustomFolderPath(sourceId: String): String? {
        return prefs.getString("$KEY_READER_FOLDER_PREFIX$sourceId", null)?.takeIf { it.isNotBlank() }
    }

    fun setReaderCustomFolderPath(sourceId: String, path: String?) {
        prefs.edit(commit = true) {
            if (path.isNullOrBlank()) {
                remove("$KEY_READER_FOLDER_PREFIX$sourceId")
            } else {
                putString("$KEY_READER_FOLDER_PREFIX$sourceId", path.trim())
            }
        }
    }

    var isUsageAccessTieBreakerEnabled: Boolean
        get() = prefs.getBoolean(KEY_USAGE_ACCESS_TIE_BREAKER, false)
        set(value) {
            prefs.edit(commit = true) { putBoolean(KEY_USAGE_ACCESS_TIE_BREAKER, value) }
        }

    fun recordObservedForegroundReader(
        packageName: String,
        timestampMillis: Long = System.currentTimeMillis(),
        synchronous: Boolean = false
    ) {
        if (packageName.isBlank() || timestampMillis <= 0L) return
        prefs.edit(commit = synchronous) {
            putString(KEY_OBSERVED_FOREGROUND_READER_PKG, packageName.trim())
            putLong(KEY_OBSERVED_FOREGROUND_READER_TS, timestampMillis)
        }
    }

    fun loadObservedForegroundReader(): ForegroundReaderEvent? {
        val pkg = prefs.getString(KEY_OBSERVED_FOREGROUND_READER_PKG, null)?.takeIf { it.isNotBlank() }
        val ts = prefs.getLong(KEY_OBSERVED_FOREGROUND_READER_TS, 0L)
        return if (pkg != null && ts > 0L) ForegroundReaderEvent(pkg, ts) else null
    }

    fun clearObservedForegroundReader(synchronous: Boolean = false) {
        prefs.edit(commit = synchronous) {
            remove(KEY_OBSERVED_FOREGROUND_READER_PKG)
            remove(KEY_OBSERVED_FOREGROUND_READER_TS)
        }
    }

    var lastUpdateCheckMillis: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)
        set(value) {
            prefs.edit(commit = true) { putLong(KEY_LAST_UPDATE_CHECK_MS, value) }
        }

    var lastUpdateCheckEtag: String?
        get() = prefs.getString(KEY_LAST_UPDATE_ETAG, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit(commit = true) {
                if (value.isNullOrBlank()) {
                    remove(KEY_LAST_UPDATE_ETAG)
                } else {
                    putString(KEY_LAST_UPDATE_ETAG, value)
                }
            }
        }

    fun shouldAutoCheckForUpdates(
        nowMillis: Long = System.currentTimeMillis(),
        intervalMillis: Long = AUTO_UPDATE_CHECK_INTERVAL_MS
    ): Boolean {
        val lastCheck = lastUpdateCheckMillis
        if (lastCheck <= 0L) return true
        if (nowMillis < lastCheck) return true
        return (nowMillis - lastCheck) >= intervalMillis
    }

    fun saveCachedUpdateRelease(release: GithubReleaseInfo) {
        prefs.edit(commit = true) {
            putString(KEY_CACHED_UPDATE_TAG, release.tagName)
            putString(KEY_CACHED_UPDATE_URL, release.releaseUrl)
            putString(KEY_CACHED_UPDATE_NOTES, release.releaseNotes)
            if (release.apkAssetName != null) {
                putString(KEY_CACHED_UPDATE_APK_NAME, release.apkAssetName)
            } else {
                remove(KEY_CACHED_UPDATE_APK_NAME)
            }
            if (release.apkDownloadUrl != null) {
                putString(KEY_CACHED_UPDATE_APK_URL, release.apkDownloadUrl)
            } else {
                remove(KEY_CACHED_UPDATE_APK_URL)
            }
            putLong(KEY_CACHED_UPDATE_APK_SIZE, release.apkSizeBytes)
            if (release.checksumUrl != null) {
                putString(KEY_CACHED_UPDATE_CHECKSUM_URL, release.checksumUrl)
            } else {
                remove(KEY_CACHED_UPDATE_CHECKSUM_URL)
            }
        }
    }

    fun loadCachedUpdateRelease(): GithubReleaseInfo? {
        val tag = prefs.getString(KEY_CACHED_UPDATE_TAG, null)?.takeIf { it.isNotBlank() } ?: return null
        val url = prefs.getString(KEY_CACHED_UPDATE_URL, null)?.takeIf { it.isNotBlank() } ?: return null
        return GithubReleaseInfo(
            tagName = tag,
            releaseUrl = url,
            releaseNotes = prefs.getString(KEY_CACHED_UPDATE_NOTES, null).orEmpty(),
            apkAssetName = prefs.getString(KEY_CACHED_UPDATE_APK_NAME, null)?.takeIf { it.isNotBlank() },
            apkDownloadUrl = prefs.getString(KEY_CACHED_UPDATE_APK_URL, null)?.takeIf { it.isNotBlank() },
            apkSizeBytes = prefs.getLong(KEY_CACHED_UPDATE_APK_SIZE, 0L).coerceAtLeast(0L),
            checksumUrl = prefs.getString(KEY_CACHED_UPDATE_CHECKSUM_URL, null)?.takeIf { it.isNotBlank() }
        )
    }

    fun clearCachedUpdateRelease() {
        prefs.edit(commit = true) {
            remove(KEY_CACHED_UPDATE_TAG)
            remove(KEY_CACHED_UPDATE_URL)
            remove(KEY_CACHED_UPDATE_NOTES)
            remove(KEY_CACHED_UPDATE_APK_NAME)
            remove(KEY_CACHED_UPDATE_APK_URL)
            remove(KEY_CACHED_UPDATE_APK_SIZE)
            remove(KEY_CACHED_UPDATE_CHECKSUM_URL)
        }
    }

    fun setCachedPanelDimensions(width: Int, height: Int) {
        if (width > 0 && height > 0) {
            prefs.edit(commit = true) {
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

    fun recordProcessedBookState(uuid: String, progressSignature: String?) {
        prefs.edit(commit = true) {
            putString(KEY_LAST_SYNCED_UUID, uuid)
            if (progressSignature != null) {
                putString(KEY_LAST_SYNCED_PROGRESS_SIG, progressSignature)
            } else {
                remove(KEY_LAST_SYNCED_PROGRESS_SIG)
            }
        }
    }

    fun recordSuccessfulSync(
        uuid: String,
        title: String,
        cacheKey: String,
        timestampMillis: Long,
        writeMethod: String,
        mediaUri: String?,
        progressSignature: String? = null,
        configFingerprint: String? = null,
        sidecarCoverPath: String? = null,
        sidecarFileLastModified: Long = 0L,
        sidecarFileSize: Long = 0L
    ) {
        prefs.edit(commit = true) {
            putString(KEY_LAST_SYNCED_UUID, uuid)
            putString(KEY_LAST_SYNCED_TITLE, title)
            putString(KEY_LAST_SYNCED_CACHE_KEY, cacheKey)
            putLong(KEY_LAST_SYNCED_TIMESTAMP, timestampMillis)
            putString(KEY_LAST_SYNCED_WRITE_METHOD, writeMethod)
            putString(KEY_LAST_SYNCED_MEDIA_URI, mediaUri)
            if (progressSignature != null) {
                putString(KEY_LAST_SYNCED_PROGRESS_SIG, progressSignature)
            } else {
                remove(KEY_LAST_SYNCED_PROGRESS_SIG)
            }
            if (configFingerprint != null) {
                putString(KEY_LAST_SYNCED_CONFIG_FINGERPRINT, configFingerprint)
            } else {
                remove(KEY_LAST_SYNCED_CONFIG_FINGERPRINT)
            }
            if (!sidecarCoverPath.isNullOrBlank()) {
                putString(KEY_LAST_SYNCED_SIDECAR_PATH, sidecarCoverPath)
                putLong(KEY_LAST_SYNCED_SIDECAR_MTIME, sidecarFileLastModified)
                putLong(KEY_LAST_SYNCED_SIDECAR_SIZE, sidecarFileSize)
            } else {
                remove(KEY_LAST_SYNCED_SIDECAR_PATH)
                remove(KEY_LAST_SYNCED_SIDECAR_MTIME)
                remove(KEY_LAST_SYNCED_SIDECAR_SIZE)
            }
        }
    }

    fun loadSyncHistory(): SyncHistoryRecord {
        return SyncHistoryRecord(
            lastSyncedBookUuid = prefs.getString(KEY_LAST_SYNCED_UUID, null),
            lastSyncedBookTitle = prefs.getString(KEY_LAST_SYNCED_TITLE, null),
            lastSyncedCacheKey = prefs.getString(KEY_LAST_SYNCED_CACHE_KEY, null),
            lastSyncedTimestampMillis = prefs.getLong(KEY_LAST_SYNCED_TIMESTAMP, 0L),
            lastSyncedWriteMethod = prefs.getString(KEY_LAST_SYNCED_WRITE_METHOD, null),
            lastSyncedMediaUri = prefs.getString(KEY_LAST_SYNCED_MEDIA_URI, null),
            lastSyncedProgressSignature = prefs.getString(KEY_LAST_SYNCED_PROGRESS_SIG, null),
            lastSyncedConfigFingerprint = prefs.getString(KEY_LAST_SYNCED_CONFIG_FINGERPRINT, null),
            lastSyncedSidecarPath = prefs.getString(KEY_LAST_SYNCED_SIDECAR_PATH, null),
            lastSyncedSidecarLastModified = prefs.getLong(KEY_LAST_SYNCED_SIDECAR_MTIME, 0L),
            lastSyncedSidecarSize = prefs.getLong(KEY_LAST_SYNCED_SIDECAR_SIZE, 0L)
        )
    }

    fun getWallpaperFile(): File {
        return File(context.filesDir, WALLPAPER_FILENAME)
    }

    fun getLastBookCoverSnapshotFile(): File {
        return File(context.filesDir, LAST_BOOK_COVER_FILENAME)
    }

    fun getPrevBookCoverSnapshotFile(): File {
        return File(context.filesDir, PREV_BOOK_COVER_FILENAME)
    }

    private fun copyFileAtomically(src: File, dst: File): Boolean {
        val tmp = File(dst.parentFile ?: context.filesDir, "${dst.name}.tmp")
        return try {
            src.inputStream().use { input ->
                FileOutputStream(tmp).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            if (!tmp.exists() || tmp.length() <= 0L) {
                tmp.delete()
                return false
            }
            val renamed = tmp.renameTo(dst) || run {
                if (dst.exists()) {
                    dst.delete()
                }
                tmp.renameTo(dst)
            }
            if (!renamed) {
                tmp.delete()
            }
            renamed
        } catch (_: Exception) {
            tmp.delete()
            false
        }
    }

    fun saveLastBookCoverSnapshot(
        snapshot: LastBookCoverSnapshot,
        writePng: (OutputStream) -> Boolean
    ): Boolean {
        if (snapshot.uuid.isBlank()) return false
        val targetFile = getLastBookCoverSnapshotFile()
        val tempFile = File(context.filesDir, "$LAST_BOOK_COVER_FILENAME.tmp")
        return try {
            val written = FileOutputStream(tempFile).use { output ->
                val ok = writePng(output)
                output.flush()
                ok
            }
            if (!written || !tempFile.exists() || tempFile.length() <= 0L) {
                tempFile.delete()
                return false
            }
            val existingSlot0 = loadLastBookCoverSnapshot()
            val promotedToSlot1 = if (existingSlot0 != null && existingSlot0.uuid != snapshot.uuid) {
                copyFileAtomically(targetFile, getPrevBookCoverSnapshotFile())
            } else {
                false
            }
            val renamed = tempFile.renameTo(targetFile) || run {
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                tempFile.renameTo(targetFile)
            }
            if (!renamed) {
                tempFile.delete()
                return false
            }
            prefs.edit(commit = true) {
                if (promotedToSlot1 && existingSlot0 != null) {
                    putString(KEY_PREV_BOOK_SNAPSHOT_UUID, existingSlot0.uuid)
                    putString(KEY_PREV_BOOK_SNAPSHOT_TITLE, existingSlot0.title)
                    putString(KEY_PREV_BOOK_SNAPSHOT_PATH, existingSlot0.bookPath)
                    putString(KEY_PREV_BOOK_SNAPSHOT_EXTENSION, existingSlot0.extension)
                    putString(KEY_PREV_BOOK_SNAPSHOT_CACHE_KEY, existingSlot0.cacheKey)
                    if (existingSlot0.progressSignature != null) {
                        putString(KEY_PREV_BOOK_SNAPSHOT_PROGRESS_SIG, existingSlot0.progressSignature)
                    } else {
                        remove(KEY_PREV_BOOK_SNAPSHOT_PROGRESS_SIG)
                    }
                    if (existingSlot0.configFingerprint != null) {
                        putString(KEY_PREV_BOOK_SNAPSHOT_CONFIG_FINGERPRINT, existingSlot0.configFingerprint)
                    } else {
                        remove(KEY_PREV_BOOK_SNAPSHOT_CONFIG_FINGERPRINT)
                    }
                    if (!existingSlot0.sidecarCoverPath.isNullOrBlank()) {
                        putString(KEY_PREV_BOOK_SNAPSHOT_SIDECAR_PATH, existingSlot0.sidecarCoverPath)
                        putLong(KEY_PREV_BOOK_SNAPSHOT_SIDECAR_MTIME, existingSlot0.sidecarFileLastModified)
                        putLong(KEY_PREV_BOOK_SNAPSHOT_SIDECAR_SIZE, existingSlot0.sidecarFileSize)
                    } else {
                        remove(KEY_PREV_BOOK_SNAPSHOT_SIDECAR_PATH)
                        remove(KEY_PREV_BOOK_SNAPSHOT_SIDECAR_MTIME)
                        remove(KEY_PREV_BOOK_SNAPSHOT_SIDECAR_SIZE)
                    }
                }
                putString(KEY_LAST_BOOK_SNAPSHOT_UUID, snapshot.uuid)
                putString(KEY_LAST_BOOK_SNAPSHOT_TITLE, snapshot.title)
                putString(KEY_LAST_BOOK_SNAPSHOT_PATH, snapshot.bookPath)
                putString(KEY_LAST_BOOK_SNAPSHOT_EXTENSION, snapshot.extension)
                putString(KEY_LAST_BOOK_SNAPSHOT_CACHE_KEY, snapshot.cacheKey)
                if (snapshot.progressSignature != null) {
                    putString(KEY_LAST_BOOK_SNAPSHOT_PROGRESS_SIG, snapshot.progressSignature)
                } else {
                    remove(KEY_LAST_BOOK_SNAPSHOT_PROGRESS_SIG)
                }
                if (snapshot.configFingerprint != null) {
                    putString(KEY_LAST_BOOK_SNAPSHOT_CONFIG_FINGERPRINT, snapshot.configFingerprint)
                } else {
                    remove(KEY_LAST_BOOK_SNAPSHOT_CONFIG_FINGERPRINT)
                }
                if (!snapshot.sidecarCoverPath.isNullOrBlank()) {
                    putString(KEY_LAST_BOOK_SNAPSHOT_SIDECAR_PATH, snapshot.sidecarCoverPath)
                    putLong(KEY_LAST_BOOK_SNAPSHOT_SIDECAR_MTIME, snapshot.sidecarFileLastModified)
                    putLong(KEY_LAST_BOOK_SNAPSHOT_SIDECAR_SIZE, snapshot.sidecarFileSize)
                } else {
                    remove(KEY_LAST_BOOK_SNAPSHOT_SIDECAR_PATH)
                    remove(KEY_LAST_BOOK_SNAPSHOT_SIDECAR_MTIME)
                    remove(KEY_LAST_BOOK_SNAPSHOT_SIDECAR_SIZE)
                }
            }
            true
        } catch (_: Exception) {
            tempFile.delete()
            false
        }
    }

    private fun loadSnapshotSlot(
        file: File,
        uuidKey: String,
        titleKey: String,
        pathKey: String,
        extensionKey: String,
        cacheKeyKey: String,
        progressSigKey: String,
        configFpKey: String,
        sidecarPathKey: String,
        sidecarMtimeKey: String,
        sidecarSizeKey: String
    ): Pair<LastBookCoverSnapshot, File>? {
        val uuid = prefs.getString(uuidKey, null)?.takeIf { it.isNotBlank() } ?: return null
        if (!file.exists() || file.length() <= 0L) return null
        val snapshot = LastBookCoverSnapshot(
            uuid = uuid,
            title = prefs.getString(titleKey, null).orEmpty(),
            bookPath = prefs.getString(pathKey, null).orEmpty(),
            extension = prefs.getString(extensionKey, null).orEmpty(),
            cacheKey = prefs.getString(cacheKeyKey, null).orEmpty(),
            progressSignature = prefs.getString(progressSigKey, null),
            configFingerprint = prefs.getString(configFpKey, null),
            sidecarCoverPath = prefs.getString(sidecarPathKey, null),
            sidecarFileLastModified = prefs.getLong(sidecarMtimeKey, 0L),
            sidecarFileSize = prefs.getLong(sidecarSizeKey, 0L)
        )
        return snapshot to file
    }

    fun loadLastBookCoverSnapshot(): LastBookCoverSnapshot? {
        return loadSnapshotSlot(
            file = getLastBookCoverSnapshotFile(),
            uuidKey = KEY_LAST_BOOK_SNAPSHOT_UUID,
            titleKey = KEY_LAST_BOOK_SNAPSHOT_TITLE,
            pathKey = KEY_LAST_BOOK_SNAPSHOT_PATH,
            extensionKey = KEY_LAST_BOOK_SNAPSHOT_EXTENSION,
            cacheKeyKey = KEY_LAST_BOOK_SNAPSHOT_CACHE_KEY,
            progressSigKey = KEY_LAST_BOOK_SNAPSHOT_PROGRESS_SIG,
            configFpKey = KEY_LAST_BOOK_SNAPSHOT_CONFIG_FINGERPRINT,
            sidecarPathKey = KEY_LAST_BOOK_SNAPSHOT_SIDECAR_PATH,
            sidecarMtimeKey = KEY_LAST_BOOK_SNAPSHOT_SIDECAR_MTIME,
            sidecarSizeKey = KEY_LAST_BOOK_SNAPSHOT_SIDECAR_SIZE
        )?.first
    }

    fun loadBookCoverSnapshots(): List<Pair<LastBookCoverSnapshot, File>> = buildList {
        loadSnapshotSlot(
            file = getLastBookCoverSnapshotFile(),
            uuidKey = KEY_LAST_BOOK_SNAPSHOT_UUID,
            titleKey = KEY_LAST_BOOK_SNAPSHOT_TITLE,
            pathKey = KEY_LAST_BOOK_SNAPSHOT_PATH,
            extensionKey = KEY_LAST_BOOK_SNAPSHOT_EXTENSION,
            cacheKeyKey = KEY_LAST_BOOK_SNAPSHOT_CACHE_KEY,
            progressSigKey = KEY_LAST_BOOK_SNAPSHOT_PROGRESS_SIG,
            configFpKey = KEY_LAST_BOOK_SNAPSHOT_CONFIG_FINGERPRINT,
            sidecarPathKey = KEY_LAST_BOOK_SNAPSHOT_SIDECAR_PATH,
            sidecarMtimeKey = KEY_LAST_BOOK_SNAPSHOT_SIDECAR_MTIME,
            sidecarSizeKey = KEY_LAST_BOOK_SNAPSHOT_SIDECAR_SIZE
        )?.let { add(it) }
        loadSnapshotSlot(
            file = getPrevBookCoverSnapshotFile(),
            uuidKey = KEY_PREV_BOOK_SNAPSHOT_UUID,
            titleKey = KEY_PREV_BOOK_SNAPSHOT_TITLE,
            pathKey = KEY_PREV_BOOK_SNAPSHOT_PATH,
            extensionKey = KEY_PREV_BOOK_SNAPSHOT_EXTENSION,
            cacheKeyKey = KEY_PREV_BOOK_SNAPSHOT_CACHE_KEY,
            progressSigKey = KEY_PREV_BOOK_SNAPSHOT_PROGRESS_SIG,
            configFpKey = KEY_PREV_BOOK_SNAPSHOT_CONFIG_FINGERPRINT,
            sidecarPathKey = KEY_PREV_BOOK_SNAPSHOT_SIDECAR_PATH,
            sidecarMtimeKey = KEY_PREV_BOOK_SNAPSHOT_SIDECAR_MTIME,
            sidecarSizeKey = KEY_PREV_BOOK_SNAPSHOT_SIDECAR_SIZE
        )?.let { add(it) }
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
                val renamed = tempFile.renameTo(targetFile) || run {
                    if (targetFile.exists()) {
                        targetFile.delete()
                    }
                    tempFile.renameTo(targetFile)
                }
                if (renamed) {
                    val nextRevision = prefs.getLong(KEY_CUSTOM_WALLPAPER_REVISION, 0L) + 1L
                    prefs.edit(commit = true) {
                        putBoolean(KEY_HAS_CUSTOM_WALLPAPER, true)
                        putLong(KEY_CUSTOM_WALLPAPER_REVISION, nextRevision)
                        putFloat(KEY_WALLPAPER_CROP_X, 0.5f)
                        putFloat(KEY_WALLPAPER_CROP_Y, 0.5f)
                        putInt(KEY_WALLPAPER_ROTATION, 0)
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
            prefs.edit(commit = true) { putBoolean(KEY_HAS_CUSTOM_WALLPAPER, false) }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun parseIgnoredFormatGroups(names: List<String>): Set<IgnoredFormatGroup> = buildSet {
        names.forEach { name ->
            if (name == "MOBI_AZW") {
                add(IgnoredFormatGroup.MOBI)
                add(IgnoredFormatGroup.AZW)
            } else {
                runCatching { enumValueOf<IgnoredFormatGroup>(name) }.getOrNull()?.let(::add)
            }
        }
    }

    fun loadPrivacyExclusions(): PrivacyExclusionsConfig {
        val behavior = readEnum(KEY_HIDDEN_BOOK_BEHAVIOR, HiddenBookBehavior.PRIVACY_COVER)
        val ignoredFormats = parseIgnoredFormatGroups(readStringList(KEY_IGNORED_FORMATS))
        val ignoredFolders = readStringList(KEY_IGNORED_FOLDERS)
            .map { PrivacyExclusionMatcher.normalizeCanonicalPath(it) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.ROOT) }
        val hiddenBooks = readHiddenBooks()
        return PrivacyExclusionsConfig(
            hiddenBookBehavior = behavior,
            ignoredFormats = ignoredFormats,
            ignoredFolders = ignoredFolders,
            hiddenBooks = hiddenBooks
        )
    }

    fun setHiddenBookBehavior(behavior: HiddenBookBehavior) {
        prefs.edit(commit = true) { putString(KEY_HIDDEN_BOOK_BEHAVIOR, behavior.name) }
    }

    fun setIgnoredFormatEnabled(group: IgnoredFormatGroup, enabled: Boolean) {
        val updated = parseIgnoredFormatGroups(readStringList(KEY_IGNORED_FORMATS)).toMutableSet()
        if (enabled) updated.add(group) else updated.remove(group)
        writeStringList(KEY_IGNORED_FORMATS, IgnoredFormatGroup.entries.filter { it in updated }.map { it.name })
    }

    fun addIgnoredFolder(rawPath: String): Boolean {
        val normalized = PrivacyExclusionMatcher.normalizeCanonicalPath(rawPath)
        if (normalized.isBlank()) return false
        val current = readStringList(KEY_IGNORED_FOLDERS)
            .map { PrivacyExclusionMatcher.normalizeCanonicalPath(it) }
            .filter { it.isNotBlank() }
            .toMutableList()
        if (current.any { it.equals(normalized, ignoreCase = true) }) {
            return false
        }
        current.add(normalized)
        writeStringList(KEY_IGNORED_FOLDERS, current)
        return true
    }

    fun removeIgnoredFolder(rawPath: String) {
        val normalized = PrivacyExclusionMatcher.normalizeCanonicalPath(rawPath)
        if (normalized.isBlank()) return
        val remaining = readStringList(KEY_IGNORED_FOLDERS)
            .map { PrivacyExclusionMatcher.normalizeCanonicalPath(it) }
            .filter { it.isNotBlank() && !it.equals(normalized, ignoreCase = true) }
        writeStringList(KEY_IGNORED_FOLDERS, remaining)
    }

    fun clearIgnoredFolders(): Int {
        val current = readStringList(KEY_IGNORED_FOLDERS)
            .map { PrivacyExclusionMatcher.normalizeCanonicalPath(it) }
            .filter { it.isNotBlank() }
        if (current.isEmpty()) return 0
        writeStringList(KEY_IGNORED_FOLDERS, emptyList())
        return current.size
    }

    fun addHiddenBook(
        uuid: String = "",
        title: String,
        addedAtMillis: Long = System.currentTimeMillis(),
        rawPath: String = ""
    ): Boolean {
        val cleanUuid = uuid.trim()
        val cleanPath = if (rawPath.isNotBlank()) PrivacyExclusionMatcher.normalizeCanonicalPath(rawPath) else ""
        if (cleanUuid.isEmpty() && cleanPath.isEmpty()) return false
        val cleanTitle = title.trim()
            .ifEmpty { PrivacyExclusionMatcher.extractBookTitleFromPath(cleanPath).ifEmpty { cleanUuid } }
        val current = readHiddenBooks().toMutableList()
        val existingIdx = current.indexOfFirst { entry ->
            (cleanUuid.isNotEmpty() && entry.uuid == cleanUuid) ||
                (cleanPath.isNotEmpty() && entry.normalizedPath.equals(cleanPath, ignoreCase = true))
        }
        if (existingIdx >= 0) {
            val existing = current[existingIdx]
            val merged = existing.copy(
                uuid = existing.uuid.ifBlank { cleanUuid },
                title = cleanTitle.ifBlank { existing.title },
                normalizedPath = existing.normalizedPath.ifBlank { cleanPath }
            )
            if (merged != existing) {
                current[existingIdx] = merged
                writeHiddenBooks(current)
            }
            return false
        }
        current.add(
            0,
            HiddenBookEntry(
                uuid = cleanUuid,
                title = cleanTitle,
                addedAtMillis = addedAtMillis,
                normalizedPath = cleanPath
            )
        )
        writeHiddenBooks(current)
        return true
    }

    fun removeHiddenBook(uuid: String = "", rawPath: String = "") {
        val cleanUuid = uuid.trim()
        val cleanPath = if (rawPath.isNotBlank()) PrivacyExclusionMatcher.normalizeCanonicalPath(rawPath) else ""
        if (cleanUuid.isEmpty() && cleanPath.isEmpty()) return
        val remaining = readHiddenBooks().filterNot { entry ->
            (cleanUuid.isNotEmpty() && entry.uuid == cleanUuid) ||
                (cleanPath.isNotEmpty() && entry.normalizedPath.equals(cleanPath, ignoreCase = true))
        }
        writeHiddenBooks(remaining)
    }

    fun removeHiddenBooksByPaths(normalizedPaths: Set<String>): Int {
        if (normalizedPaths.isEmpty()) return 0
        val lowered = normalizedPaths
            .map { PrivacyExclusionMatcher.normalizeCanonicalPath(it).lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .toSet()
        if (lowered.isEmpty()) return 0
        val current = readHiddenBooks()
        val remaining = current.filterNot { entry ->
            entry.normalizedPath.isNotBlank() &&
                entry.normalizedPath.lowercase(Locale.ROOT) in lowered
        }
        val removed = current.size - remaining.size
        if (removed > 0) {
            writeHiddenBooks(remaining)
        }
        return removed
    }

    fun clearHiddenBooks(): Int {
        val current = readHiddenBooks()
        if (current.isEmpty()) return 0
        writeHiddenBooks(emptyList())
        return current.size
    }

    private fun readStringList(key: String): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val value = array.optString(i)
                    if (!value.isNullOrBlank()) add(value)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeStringList(key: String, values: List<String>) {
        val array = JSONArray()
        values.forEach { array.put(it) }
        prefs.edit(commit = true) { putString(key, array.toString()) }
    }

    private fun readHiddenBooks(): List<HiddenBookEntry> {
        val raw = prefs.getString(KEY_HIDDEN_BOOKS_JSON, null) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val uuid = obj.optString("uuid").trim()
                    val rawPath = obj.optString("path").trim()
                    val normalizedPath = if (rawPath.isNotBlank()) {
                        PrivacyExclusionMatcher.normalizeCanonicalPath(rawPath)
                    } else {
                        ""
                    }
                    if (uuid.isEmpty() && normalizedPath.isEmpty()) continue
                    val title = obj.optString("title").trim()
                        .ifEmpty { PrivacyExclusionMatcher.extractBookTitleFromPath(normalizedPath).ifEmpty { uuid } }
                    val addedAt = obj.optLong("addedAt", 0L)
                    add(
                        HiddenBookEntry(
                            uuid = uuid,
                            title = title,
                            addedAtMillis = addedAt,
                            normalizedPath = normalizedPath
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeHiddenBooks(entries: List<HiddenBookEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("uuid", entry.uuid)
                    put("title", entry.title)
                    put("addedAt", entry.addedAtMillis)
                    if (entry.normalizedPath.isNotBlank()) {
                        put("path", entry.normalizedPath)
                    }
                }
            )
        }
        prefs.edit(commit = true) { putString(KEY_HIDDEN_BOOKS_JSON, array.toString()) }
    }
}
