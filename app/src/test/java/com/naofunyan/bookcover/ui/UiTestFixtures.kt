package com.naofunyan.bookcover.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.createBitmap
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.hardware.DeviceProfile
import com.naofunyan.bookcover.pipeline.RenderedScreensaverResult
import com.naofunyan.bookcover.preferences.CanvasOrientation
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.MarginColor
import com.naofunyan.bookcover.preferences.ProgressFormat
import com.naofunyan.bookcover.preferences.ProgressOverlayPosition
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.SideButtonAction
import com.naofunyan.bookcover.preferences.SyncHistoryRecord
import com.naofunyan.bookcover.preferences.TypographicStyle
import com.naofunyan.bookcover.storage.SafGrantedFolder
import com.naofunyan.bookcover.ui.screens.BookCoverCallbacks
import com.naofunyan.bookcover.ui.screens.BookCoverUiState
import com.naofunyan.bookcover.updates.UpdateCheckState

internal object UiTestFixtures {

    fun sampleProfile(
        model: String = "GoColor7",
        panelWidth: Int = 1264,
        panelHeight: Int = 1680,
        densityDpi: Int = 300,
        isColorEink: Boolean = true
    ): DeviceProfile = DeviceProfile(
        manufacturer = "ONYX",
        model = model,
        device = model,
        sdkInt = 33,
        androidRelease = "13",
        panelWidth = panelWidth,
        panelHeight = panelHeight,
        aspectRatio = "3:4",
        formFactorLabel = "7.0\" E-Ink",
        cpuLabel = "Qualcomm Snapdragon 662",
        ramLabel = "4 GB RAM",
        densityDpi = densityDpi,
        densityBucket = "xxhdpi",
        isColorEink = isColorEink
    )

    fun sampleBook(
        title: String = "Dune",
        authors: String = "Frank Herbert",
        progress: ReadingProgress? = ReadingProgress(currentPage = 192, totalPages = 300, percentage = 64)
    ): ActiveBook = ActiveBook(
        uuid = "book-uuid-1",
        title = title,
        authors = authors,
        nativeAbsolutePath = "/storage/emulated/0/Books/Dune.epub",
        lastAccessMillis = 1_700_000_000_000L,
        extension = "epub",
        querySyntaxUsed = "Test",
        readingProgress = progress
    )

    fun samplePreviewBitmap(width: Int = 180, height: Int = 240): Bitmap =
        createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(220, 220, 220))
        }

    fun sampleRenderedResult(
        bitmap: Bitmap = samplePreviewBitmap(),
        sourceFormat: String = "EPUB",
        isFallback: Boolean = false,
        sidecarCoverPath: String = "",
        accessDeniedPath: String? = null,
        coverPageIndex: Int = 0,
        totalCoverPages: Int = 1,
        autoDefaultCoverPageIndex: Int = 0,
        isSmartFrontCoverDefault: Boolean = false
    ): RenderedScreensaverResult =
        RenderedScreensaverResult(
            fullBitmap = bitmap,
            previewBitmap = bitmap,
            sourceFormat = sourceFormat,
            strategyDescription = "OPF cover-image",
            originalWidth = bitmap.width,
            originalHeight = bitmap.height,
            extractedAuthor = "Frank Herbert",
            isFallback = isFallback,
            cacheKey = "cache-key-1",
            sourcePreviewBitmap = bitmap,
            accessDeniedPath = accessDeniedPath,
            sidecarCoverPath = sidecarCoverPath,
            coverPageIndex = coverPageIndex,
            totalCoverPages = totalCoverPages,
            autoDefaultCoverPageIndex = autoDefaultCoverPageIndex,
            isSmartFrontCoverDefault = isSmartFrontCoverDefault
        )

    fun sampleUiState(
        isAppEnabled: Boolean = true,
        profile: DeviceProfile = sampleProfile(),
        hasPermission: Boolean = true,
        storageFlavor: String = "github",
        bookResult: BookQueryResult? = BookQueryResult.Success(sampleBook()),
        renderConfig: RenderConfig = RenderConfig(),
        renderedResult: RenderedScreensaverResult? = null,
        syncHistory: SyncHistoryRecord = SyncHistoryRecord(),
        fileExists: Boolean = true,
        fileSizeBytes: Long = 245_760L,
        isInSync: Boolean = false,
        isSyncing: Boolean = false,
        isNotOwnerConflict: Boolean = false,
        isAutoSyncEnabled: Boolean = false,
        isBatteryOptimizedWhitelisted: Boolean = true,
        hasOpenedBooxFreeze: Boolean = false,
        isBooxFreezeConfirmed: Boolean = false,
        isNaviBallSyncEnabled: Boolean = false,
        isQuickTileAdded: Boolean = false,
        sideButtonAction: SideButtonAction = SideButtonAction.SCROLL_PAGE,
        grantedBookFolders: List<SafGrantedFolder> = emptyList(),
        selectedLanguageCode: String = "EN",
        appUiScale: Float = 1.0f,
        rotationDegrees: Int = 0,
        updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
        isCrashReportingSupported: Boolean = true,
        isCrashReportingEnabled: Boolean = true,
        hideReadingBannerInPrivacyMode: Boolean = false,
        forceFallbackPreview: Boolean = false,
        isActiveBookCoverless: Boolean = false,
        activeBookCoverPageIndex: Int? = null,
        isActiveBookForceFallback: Boolean = false
    ): BookCoverUiState = BookCoverUiState(
        isAppEnabled = isAppEnabled,
        profile = profile,
        hasPermission = hasPermission,
        permissionSummary = if (hasPermission) "Granted" else "Missing",
        storageFlavor = storageFlavor,
        bookResult = bookResult,
        isRefreshing = false,
        renderConfig = renderConfig,
        forceFallbackPreview = forceFallbackPreview,
        isActiveBookCoverless = isActiveBookCoverless,
        renderedResult = renderedResult,
        isRenderingPreview = false,
        cropOffsetX = 0.5f,
        cropOffsetY = 0.5f,
        rotationDegrees = rotationDegrees,
        customWallpaperThumbnail = null,
        customWallpaperDimensions = null,
        customWallpaperSizeKb = 0L,
        syncHistory = syncHistory,
        fileExists = fileExists,
        fileSizeBytes = fileSizeBytes,
        isInSync = isInSync,
        isSyncing = isSyncing,
        isNotOwnerConflict = isNotOwnerConflict,
        isAutoSyncEnabled = isAutoSyncEnabled,
        isBatteryOptimizedWhitelisted = isBatteryOptimizedWhitelisted,
        hasOpenedBooxFreeze = hasOpenedBooxFreeze,
        isBooxFreezeConfirmed = isBooxFreezeConfirmed,
        isNaviBallSyncEnabled = isNaviBallSyncEnabled,
        isQuickTileAdded = isQuickTileAdded,
        sideButtonAction = sideButtonAction,
        grantedBookFolders = grantedBookFolders,
        selectedLanguageCode = selectedLanguageCode,
        appUiScale = appUiScale,
        updateCheckState = updateCheckState,
        isCrashReportingSupported = isCrashReportingSupported,
        isCrashReportingEnabled = isCrashReportingEnabled,
        hideReadingBannerInPrivacyMode = hideReadingBannerInPrivacyMode,
        activeBookCoverPageIndex = activeBookCoverPageIndex,
        isActiveBookForceFallback = isActiveBookForceFallback
    )

    fun noopCallbacks(
        onRequestStoragePermission: () -> Unit = {},
        onRotateCover: (Int) -> Unit = {},
        onScaleModeChange: (ScaleMode, Boolean) -> Unit = { _, _ -> },
        onMarginColorChange: (MarginColor, Boolean) -> Unit = { _, _ -> },
        onCanvasOrientationChange: (CanvasOrientation, Boolean) -> Unit = { _, _ -> },
        onToggleEinkEnhancement: (Boolean) -> Unit = {},
        onFallbackModeChange: (FallbackMode) -> Unit = {},
        onTypographicStyleChange: (TypographicStyle) -> Unit = {},
        onToggleProgressOverlay: (Boolean) -> Unit = {},
        onProgressStyleChange: (ProgressOverlayStyle) -> Unit = {},
        onProgressFormatChange: (ProgressFormat) -> Unit = {},
        onProgressPositionChange: (ProgressOverlayStyle, ProgressOverlayPosition) -> Unit = { _, _ -> },
        onSyncNow: () -> Unit = {},
        onClearConflictingCover: () -> Unit = {},
        onToggleAutoSync: (Boolean) -> Unit = {},
        onOpenBooxAppManagement: () -> Unit = {},
        onConfirmBooxFreezeExcluded: () -> Unit = {},
        onToggleNaviBallSync: (Boolean) -> Unit = {},
        onSideButtonActionChange: (SideButtonAction) -> Unit = {},
        onRemoveSafFolder: (Uri) -> Unit = {},
        onSelectLanguage: (String) -> Unit = {},
        onAppUiScaleChange: (Float) -> Unit = {},
        onOpenUpdateModal: () -> Unit = {},
        onToggleCrashReporting: (Boolean) -> Unit = {},
        onCoverPageChange: (Int) -> Unit = {},
        onResetCoverPage: () -> Unit = {},
        onToggleForceFallbackForBook: (Boolean) -> Unit = {},
        onRestoreBookCover: () -> Unit = {}
    ): BookCoverCallbacks = BookCoverCallbacks(
        onToggleAppEnabled = {},
        onRefresh = {},
        onRequestStoragePermission = onRequestStoragePermission,
        onToggleFallbackPreview = {},
        onCropOffsetChange = { _, _ -> },
        onCropOffsetCommit = { _, _ -> },
        onRotateCover = onRotateCover,
        onScaleModeChange = onScaleModeChange,
        onMarginColorChange = onMarginColorChange,
        onCanvasOrientationChange = onCanvasOrientationChange,
        onToggleEinkEnhancement = onToggleEinkEnhancement,
        onFallbackModeChange = onFallbackModeChange,
        onTypographicStyleChange = onTypographicStyleChange,
        onToggleProgressOverlay = onToggleProgressOverlay,
        onProgressStyleChange = onProgressStyleChange,
        onProgressFormatChange = onProgressFormatChange,
        onProgressPositionChange = onProgressPositionChange,
        onPickWallpaper = {},
        onRemoveWallpaper = {},
        onSyncNow = onSyncNow,
        onClearConflictingCover = onClearConflictingCover,
        onToggleAutoSync = onToggleAutoSync,
        onAddQuickTile = {},
        onOpenBooxScreensaverSettings = {},
        onOpenBatteryWhitelist = {},
        onOpenBooxAppManagement = onOpenBooxAppManagement,
        onConfirmBooxFreezeExcluded = onConfirmBooxFreezeExcluded,
        onToggleNaviBallSync = onToggleNaviBallSync,
        onOpenNaviBallSettings = {},
        onSideButtonActionChange = onSideButtonActionChange,
        onOpenOnboarding = {},
        onRemoveSafFolder = onRemoveSafFolder,
        onSelectLanguage = onSelectLanguage,
        onAppUiScaleChange = onAppUiScaleChange,
        onCheckUpdate = {},
        onOpenUpdateModal = onOpenUpdateModal,
        onOpenReleaseUrl = {},
        onToggleCrashReporting = onToggleCrashReporting,
        onCoverPageChange = onCoverPageChange,
        onResetCoverPage = onResetCoverPage,
        onToggleForceFallbackForBook = onToggleForceFallbackForBook,
        onRestoreBookCover = onRestoreBookCover,
        onVersionBadgeTap = {}
    )
}
