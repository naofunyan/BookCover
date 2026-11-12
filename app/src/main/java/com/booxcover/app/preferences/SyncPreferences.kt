package com.booxcover.app.preferences

import android.content.Context
import androidx.core.content.edit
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

data class RenderConfig(
    val scaleMode: ScaleMode = ScaleMode.FIT_CENTER,
    val marginColor: MarginColor = MarginColor.WHITE,
    val fallbackMode: FallbackMode = FallbackMode.TYPOGRAPHIC_COVER,
    val hasCustomWallpaper: Boolean = false
)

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
        const val KEY_FALLBACK_MODE = "fallback_mode"
        const val KEY_HAS_CUSTOM_WALLPAPER = "has_custom_wallpaper"
        const val KEY_LAST_SYNCED_UUID = "last_synced_book_uuid"
        const val KEY_LAST_SYNCED_TITLE = "last_synced_book_title"
        const val KEY_LAST_SYNCED_CACHE_KEY = "last_synced_cache_key"
        const val KEY_LAST_SYNCED_TIMESTAMP = "last_synced_timestamp"
        const val KEY_LAST_SYNCED_SIZE_BYTES = "last_synced_size_bytes"
        const val KEY_LAST_SYNCED_WRITE_METHOD = "last_synced_write_method"
        const val KEY_LAST_SYNCED_MEDIA_URI = "last_synced_media_uri"
        const val KEY_LAST_SYNCED_TRIGGER_SOURCE = "last_synced_trigger_source"
        const val KEY_AUTO_SYNC_ENABLED = "auto_sync_enabled"
        const val KEY_CACHED_PANEL_WIDTH = "cached_panel_width"
        const val KEY_CACHED_PANEL_HEIGHT = "cached_panel_height"

        const val WALLPAPER_FILENAME = "fallback_wallpaper.img"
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

        val scaleMode = try {
            ScaleMode.valueOf(scaleStr ?: ScaleMode.FIT_CENTER.name)
        } catch (_: IllegalArgumentException) {
            ScaleMode.FIT_CENTER
        }

        val marginColor = try {
            MarginColor.valueOf(marginStr ?: MarginColor.WHITE.name)
        } catch (_: IllegalArgumentException) {
            MarginColor.WHITE
        }

        val fallbackMode = try {
            FallbackMode.valueOf(fallbackStr ?: FallbackMode.TYPOGRAPHIC_COVER.name)
        } catch (_: IllegalArgumentException) {
            FallbackMode.TYPOGRAPHIC_COVER
        }

        return RenderConfig(
            scaleMode = scaleMode,
            marginColor = marginColor,
            fallbackMode = fallbackMode,
            hasCustomWallpaper = hasValidWallpaper
        )
    }

    fun setScaleMode(mode: ScaleMode) {
        prefs.edit { putString(KEY_SCALE_MODE, mode.name) }
    }

    fun setMarginColor(color: MarginColor) {
        prefs.edit { putString(KEY_MARGIN_COLOR, color.name) }
    }

    fun setFallbackMode(mode: FallbackMode) {
        prefs.edit { putString(KEY_FALLBACK_MODE, mode.name) }
    }

    fun getCropOffset(uuid: String): Pair<Float, Float> {
        val x = prefs.getFloat("crop_x_$uuid", 0.5f)
        val y = prefs.getFloat("crop_y_$uuid", 0.5f)
        return x to y
    }

    fun setCropOffset(uuid: String, offsetX: Float, offsetY: Float) {
        prefs.edit {
            putFloat("crop_x_$uuid", offsetX.coerceIn(0f, 1f))
            putFloat("crop_y_$uuid", offsetY.coerceIn(0f, 1f))
        }
    }

    fun getWallpaperCropOffset(): Pair<Float, Float> {
        val x = prefs.getFloat("crop_x_wallpaper", 0.5f)
        val y = prefs.getFloat("crop_y_wallpaper", 0.5f)
        return x to y
    }

    fun setWallpaperCropOffset(offsetX: Float, offsetY: Float) {
        prefs.edit {
            putFloat("crop_x_wallpaper", offsetX.coerceIn(0f, 1f))
            putFloat("crop_y_wallpaper", offsetY.coerceIn(0f, 1f))
        }
    }

    var isAutoSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SYNC_ENABLED, false)
        set(value) {
            prefs.edit { putBoolean(KEY_AUTO_SYNC_ENABLED, value) }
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
                    prefs.edit { putBoolean(KEY_HAS_CUSTOM_WALLPAPER, true) }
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
