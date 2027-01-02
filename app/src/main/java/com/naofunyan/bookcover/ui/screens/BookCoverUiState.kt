package com.naofunyan.bookcover.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceStatus
import com.naofunyan.bookcover.hardware.DeviceProfile
import com.naofunyan.bookcover.pipeline.RenderedScreensaverResult
import com.naofunyan.bookcover.preferences.BookExclusionMatch
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.HiddenBookBehavior
import com.naofunyan.bookcover.preferences.HiddenBooksSortOrder
import com.naofunyan.bookcover.preferences.IgnoredFormatGroup
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.OwnerInfoPosition
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.SideButtonAction
import com.naofunyan.bookcover.preferences.SyncHistoryRecord
import com.naofunyan.bookcover.preferences.TypographicStyle
import com.naofunyan.bookcover.storage.SafGrantedFolder
import com.naofunyan.bookcover.updates.UpdateCheckState

@Immutable
data class SideButtonScrollEvent(
    val id: Long,
    val direction: Int
)

internal suspend fun ScrollState.jumpPage(direction: Int) {
    val step = (viewportSize * 0.75f).toInt().coerceAtLeast(300)
    val target = (value + direction * step).coerceIn(0, maxValue)
    scrollTo(target)
}

@Stable
data class BookCoverUiState(
    val isAppEnabled: Boolean,
    val profile: DeviceProfile,
    val hasPermission: Boolean,
    val permissionSummary: String,
    val storageFlavor: String,
    val bookResult: BookQueryResult?,
    val isRefreshing: Boolean,
    val renderConfig: RenderConfig,
    val forceFallbackPreview: Boolean,
    val isActiveBookCoverless: Boolean = false,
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
    val isPrivacyTileAdded: Boolean = false,
    val sideButtonAction: SideButtonAction = SideButtonAction.SCROLL_PAGE,
    val grantedBookFolders: List<SafGrantedFolder> = emptyList(),
    val selectedLanguageCode: String = "EN",
    val appUiScale: Float = 1.0f,
    val updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    val isCrashReportingSupported: Boolean = false,
    val isCrashReportingEnabled: Boolean = false,
    val readerSourceStatuses: List<ReaderSourceStatus> = emptyList(),
    val missingBookFolderPath: String? = null,
    val isUsageAccessSupported: Boolean = false,
    val isUsageAccessGranted: Boolean = false,
    val isUsageAccessTieBreakerEnabled: Boolean = false,
    val activeBookExclusion: BookExclusionMatch? = null,
    val hideReadingBannerInPrivacyMode: Boolean = false,
    val prunedHiddenBookTitles: List<String> = emptyList(),
    val hiddenBooksSortOrder: HiddenBooksSortOrder = HiddenBooksSortOrder.NEWEST,
    val excludedFoldersSortOrder: HiddenBooksSortOrder = HiddenBooksSortOrder.NEWEST,
    val activeBookCoverPageIndex: Int? = null,
    val isActiveBookForceFallback: Boolean = false
) {
    val isEffectivePrivacyCoverActive: Boolean
        get() = renderConfig.privacyModeEnabled ||
            (activeBookExclusion != null &&
                renderConfig.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.PRIVACY_COVER)

    val isExcludedKeepPreviousActive: Boolean
        get() = !renderConfig.privacyModeEnabled &&
            activeBookExclusion != null &&
            renderConfig.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.KEEP_PREVIOUS_COVER

    val isCoverArtLockedOut: Boolean
        get() {
            val activeBook = (bookResult as? BookQueryResult.Success)?.book
            return !isEffectivePrivacyCoverActive &&
                !isExcludedKeepPreviousActive &&
                !isActiveBookCoverless &&
                !forceFallbackPreview &&
                isActiveBookForceFallback &&
                activeBook?.sourceId != ReaderSourceIds.READEST &&
                renderedResult?.accessDeniedPath == null
        }
}

@Stable
data class BookCoverCallbacks(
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
    val onToggleEinkEnhancement: (Boolean) -> Unit = {},
    val onFallbackModeChange: (FallbackMode) -> Unit,
    val onTypographicStyleChange: (TypographicStyle) -> Unit = {},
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
    val onAddPrivacyQuickTile: () -> Unit = {},
    val onTogglePrivacyMode: (Boolean) -> Unit = {},
    val onToggleHideReadingBannerInPrivacyMode: (Boolean) -> Unit = {},
    val onHiddenBookBehaviorChange: (HiddenBookBehavior) -> Unit = {},
    val onToggleIgnoredFormat: (IgnoredFormatGroup) -> Unit = {},
    val onPickIgnoredFolder: () -> Unit = {},
    val onAddIgnoredFolder: (String) -> Unit = {},
    val onRemoveIgnoredFolder: (String) -> Unit = {},
    val onRemoveAllIgnoredFolders: () -> Unit = {},
    val onExcludedFoldersSortOrderChange: (HiddenBooksSortOrder) -> Unit = {},
    val onPickHiddenBook: () -> Unit = {},
    val onHideBook: (uuid: String, title: String, path: String) -> Unit = { _, _, _ -> },
    val onUnhideBook: (uuid: String, path: String) -> Unit = { _, _ -> },
    val onUnhideAllBooks: () -> Unit = {},
    val onPruneMissingHiddenBooks: () -> Unit = {},
    val onDismissPrunedHiddenBooksNotice: () -> Unit = {},
    val onHiddenBooksSortOrderChange: (HiddenBooksSortOrder) -> Unit = {},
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
    val onOpenReadingApps: () -> Unit = {},
    val onToggleReaderSource: (sourceId: String, enabled: Boolean) -> Unit = { _, _ -> },
    val onPickReaderFolder: (sourceId: String, suggestedPath: String?) -> Unit = { _, _ -> },
    val onClearReaderCustomFolder: (sourceId: String) -> Unit = {},
    val onGrantMissingFolder: (folderPath: String) -> Unit = {},
    val onToggleUsageAccessTieBreaker: (Boolean) -> Unit = {},
    val onOpenUsageAccessSettings: () -> Unit = {},
    val onSaveOwnerInfo: (text: String, position: OwnerInfoPosition) -> Unit = { _, _ -> },
    val onCoverPageChange: (Int) -> Unit = {},
    val onResetCoverPage: () -> Unit = {},
    val onToggleForceFallbackForBook: (Boolean) -> Unit = {},
    val onRestoreBookCover: () -> Unit = {},
    val onVersionBadgeTap: () -> Unit
)
