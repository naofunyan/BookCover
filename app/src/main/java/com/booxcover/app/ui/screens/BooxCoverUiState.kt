package com.booxcover.app.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.hardware.DeviceProfile
import com.booxcover.app.pipeline.RenderedScreensaverResult
import com.booxcover.app.preferences.CanvasOrientation
import com.booxcover.app.preferences.FallbackMode
import com.booxcover.app.preferences.MarginColor
import com.booxcover.app.preferences.ProgressFormat
import com.booxcover.app.preferences.ProgressOverlayPosition
import com.booxcover.app.preferences.ProgressOverlayStyle
import androidx.compose.foundation.ScrollState
import com.booxcover.app.preferences.RenderConfig
import com.booxcover.app.preferences.ScaleMode
import com.booxcover.app.preferences.SideButtonAction
import com.booxcover.app.preferences.SyncHistoryRecord
import com.booxcover.app.storage.SafGrantedFolder
import com.booxcover.app.updates.UpdateCheckState

data class SideButtonScrollEvent(
    val id: Long,
    val direction: Int
)

internal suspend fun ScrollState.jumpPage(direction: Int) {
    val step = (viewportSize * 0.75f).toInt().coerceAtLeast(300)
    val target = (value + direction * step).coerceIn(0, maxValue)
    scrollTo(target)
}

data class BooxCoverUiState(
    val isAppEnabled: Boolean,
    val profile: DeviceProfile,
    val hasPermission: Boolean,
    val permissionSummary: String,
    val storageFlavor: String,
    val bookResult: BookQueryResult?,
    val isRefreshing: Boolean,
    val renderConfig: RenderConfig,
    val forceFallbackPreview: Boolean,
    val renderedResult: RenderedScreensaverResult?,
    val isRenderingPreview: Boolean,
    val cropOffsetX: Float,
    val cropOffsetY: Float,
    val rotationDegrees: Int = 0,
    val customWallpaperThumbnail: Bitmap?,
    val customWallpaperDimensions: String?,
    val customWallpaperSizeKb: Long,
    val syncHistory: SyncHistoryRecord,
    val fileExists: Boolean,
    val fileSizeBytes: Long = 0L,
    val isInSync: Boolean = false,
    val isSyncing: Boolean,
    val isNotOwnerConflict: Boolean,
    val isAutoSyncEnabled: Boolean,
    val isBatteryOptimizedWhitelisted: Boolean,
    val hasOpenedBooxFreeze: Boolean = false,
    val isBooxFreezeConfirmed: Boolean = false,
    val isNaviBallSyncEnabled: Boolean = false,
    val isQuickTileAdded: Boolean = false,
    val sideButtonAction: SideButtonAction = SideButtonAction.SCROLL_PAGE,
    val grantedBookFolders: List<SafGrantedFolder> = emptyList(),
    val selectedLanguageCode: String = "EN",
    val appUiScale: Float = 1.0f,
    val updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    val isCrashReportingSupported: Boolean = false,
    val isCrashReportingEnabled: Boolean = false
)

data class BooxCoverCallbacks(
    val onToggleAppEnabled: (Boolean) -> Unit,
    val onRefresh: () -> Unit,
    val onRequestStoragePermission: () -> Unit,
    val onToggleFallbackPreview: (Boolean) -> Unit,
    val onCropOffsetChange: (Float, Float) -> Unit,
    val onCropOffsetCommit: (Float, Float) -> Unit,
    val onRotateCover: (Int) -> Unit = {},
    val onScaleModeChange: (ScaleMode, Boolean) -> Unit,
    val onMarginColorChange: (MarginColor, Boolean) -> Unit,
    val onCanvasOrientationChange: (CanvasOrientation, Boolean) -> Unit = { _, _ -> },
    val onFallbackModeChange: (FallbackMode) -> Unit,
    val onToggleProgressOverlay: (Boolean) -> Unit,
    val onProgressStyleChange: (ProgressOverlayStyle) -> Unit,
    val onProgressFormatChange: (ProgressFormat) -> Unit,
    val onProgressPositionChange: (ProgressOverlayStyle, ProgressOverlayPosition) -> Unit = { _, _ -> },
    val onPickWallpaper: () -> Unit,
    val onRemoveWallpaper: () -> Unit,
    val onSyncNow: () -> Unit,
    val onClearConflictingCover: () -> Unit = {},
    val onToggleAutoSync: (Boolean) -> Unit,
    val onAddQuickTile: () -> Unit,
    val onOpenBooxScreensaverSettings: () -> Unit,
    val onOpenBatteryWhitelist: () -> Unit,
    val onOpenBooxAppManagement: () -> Unit = {},
    val onConfirmBooxFreezeExcluded: () -> Unit = {},
    val onToggleNaviBallSync: (Boolean) -> Unit = {},
    val onOpenNaviBallSettings: () -> Unit = {},
    val onSideButtonActionChange: (SideButtonAction) -> Unit = {},
    val onOpenOnboarding: () -> Unit = {},
    val onRemoveSafFolder: (Uri) -> Unit = {},
    val onSelectLanguage: (String) -> Unit = {},
    val onAppUiScaleChange: (Float) -> Unit = {},
    val onCheckUpdate: () -> Unit = {},
    val onOpenUpdateModal: () -> Unit = {},
    val onOpenReleaseUrl: (String) -> Unit = {},
    val onToggleCrashReporting: (Boolean) -> Unit = {},
    val onVersionBadgeTap: () -> Unit
)
