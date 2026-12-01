package com.naofunyan.bookcover.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.graphics.createBitmap
import com.naofunyan.bookcover.data.ActiveBook
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.ReadingProgress
import com.naofunyan.bookcover.hardware.DeviceProfile
import com.naofunyan.bookcover.pipeline.RenderedScreensaverResult
import com.naofunyan.bookcover.preferences.ProgressOverlayStyle
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.ScaleMode
import com.naofunyan.bookcover.preferences.SyncHistoryRecord
import com.naofunyan.bookcover.ui.components.BookCoverBottomBar
import com.naofunyan.bookcover.ui.components.BookCoverTab
import com.naofunyan.bookcover.ui.components.BookCoverTopBar
import com.naofunyan.bookcover.ui.screens.BookCoverCallbacks
import com.naofunyan.bookcover.ui.screens.BookCoverUiState
import com.naofunyan.bookcover.ui.screens.CoverScreen
import com.naofunyan.bookcover.ui.screens.OnboardingScreen
import com.naofunyan.bookcover.ui.screens.SettingsScreen
import com.naofunyan.bookcover.ui.theme.EinkTheme
import com.naofunyan.bookcover.ui.theme.EinkWhite

/**
 * Multi-device Compose @Preview matrix covering all 6 Onyx Boox hardware form factors
 * (debug-only; excluded from Release APKs).
 *
 * Phone-form Palma (6.13" 1:2) is locked to Portrait only; tablet-form Boox readers
 * (6.0" Go 6 through 13.3" Tab X) preview both Portrait and Landscape.
 *
 * Open this file in Android Studio's Split / Design view to visually inspect all 11 Cover screens
 * side by side without needing physical hardware.
 */
@Preview(name = "1. Palma 6.13\" Portrait (Locked)", group = "Boox Cover", widthDp = 412, heightDp = 824, showBackground = true)
@Preview(name = "2a. Go 6 / Poke 5 6.0\" Portrait", group = "Boox Cover", widthDp = 536, heightDp = 724, showBackground = true)
@Preview(name = "2b. Go 6 / Poke 5 6.0\" Landscape", group = "Boox Cover", widthDp = 724, heightDp = 536, showBackground = true)
@Preview(name = "3a. Go Color 7 7.0\" Portrait", group = "Boox Cover", widthDp = 632, heightDp = 840, showBackground = true)
@Preview(name = "3b. Go Color 7 7.0\" Landscape", group = "Boox Cover", widthDp = 840, heightDp = 632, showBackground = true)
@Preview(name = "4a. Tab Mini C 7.8\" Portrait", group = "Boox Cover", widthDp = 702, heightDp = 936, showBackground = true)
@Preview(name = "4b. Tab Mini C 7.8\" Landscape", group = "Boox Cover", widthDp = 936, heightDp = 702, showBackground = true)
@Preview(name = "5a. Note Air 10.3\" Portrait", group = "Boox Cover", widthDp = 930, heightDp = 1240, showBackground = true)
@Preview(name = "5b. Note Air 10.3\" Landscape", group = "Boox Cover", widthDp = 1240, heightDp = 930, showBackground = true)
@Preview(name = "6a. Tab X 13.3\" Portrait", group = "Boox Cover", widthDp = 1200, heightDp = 1600, showBackground = true)
@Preview(name = "6b. Tab X 13.3\" Landscape", group = "Boox Cover", widthDp = 1600, heightDp = 1200, showBackground = true)
annotation class BooxHardwareMatrixPreviews

private fun previewArtworkBitmap(): Bitmap {
    val bmp = createBitmap(360, 540, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.rgb(232, 232, 232))
    val border = Paint().apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }
    canvas.drawRect(24f, 24f, 336f, 516f, border)
    val accent = Paint().apply {
        color = Color.rgb(64, 64, 64)
        style = Paint.Style.FILL
    }
    canvas.drawRect(60f, 90f, 300f, 270f, accent)
    return bmp
}

private fun previewUiState(
    bitmap: Bitmap,
    panelWidth: Int = 1264,
    panelHeight: Int = 1680
): BookCoverUiState {
    val book = ActiveBook(
        uuid = "preview-book-1",
        title = "The Faceless Mercenary Wants to Settle Down: Homestead at the Edge of the Galaxy Vol. 1",
        authors = "Ryuto",
        nativeAbsolutePath = "/storage/emulated/0/Books/sample.azw3",
        lastAccessMillis = 1_700_000_000_000L,
        extension = "azw3",
        querySyntaxUsed = "Preview",
        readingProgress = ReadingProgress(currentPage = 128, totalPages = 320, percentage = 40)
    )
    return BookCoverUiState(
        isAppEnabled = true,
        profile = DeviceProfile(
            manufacturer = "ONYX",
            model = "GoColor7",
            device = "GoColor7",
            sdkInt = 33,
            androidRelease = "13",
            panelWidth = panelWidth,
            panelHeight = panelHeight,
            aspectRatio = if (panelHeight >= panelWidth * 1.8f) "1:2" else "3:4",
            formFactorLabel = "7.0\" E-Ink",
            cpuLabel = "Qualcomm Snapdragon 662",
            ramLabel = "4 GB RAM",
            densityDpi = 300,
            densityBucket = "xhdpi",
            isColorEink = true
        ),
        hasPermission = true,
        permissionSummary = "All files access granted",
        storageFlavor = "github",
        bookResult = BookQueryResult.Success(book),
        isRefreshing = false,
        renderConfig = RenderConfig(
            scaleMode = ScaleMode.CENTER_CROP,
            showProgressOverlay = true,
            progressOverlayStyle = ProgressOverlayStyle.CORNER_PILL
        ),
        forceFallbackPreview = false,
        renderedResult = RenderedScreensaverResult(
            fullBitmap = bitmap,
            previewBitmap = bitmap,
            sourceFormat = "AZW3",
            strategyDescription = "EXTH CoverOffset (201)",
            originalWidth = bitmap.width,
            originalHeight = bitmap.height,
            extractedAuthor = "Ryuto",
            isFallback = false,
            cacheKey = "preview-key",
            sourcePreviewBitmap = bitmap
        ),
        isRenderingPreview = false,
        cropOffsetX = 0.5f,
        cropOffsetY = 0.0f,
        customWallpaperThumbnail = null,
        customWallpaperDimensions = null,
        customWallpaperSizeKb = 0L,
        syncHistory = SyncHistoryRecord(),
        fileExists = true,
        fileSizeBytes = 320_000L,
        isInSync = false,
        isSyncing = false,
        isNotOwnerConflict = false,
        isAutoSyncEnabled = true,
        isBatteryOptimizedWhitelisted = true,
        hasOpenedBooxFreeze = true,
        isBooxFreezeConfirmed = false
    )
}

private fun previewCallbacks(): BookCoverCallbacks = BookCoverCallbacks(
    onToggleAppEnabled = {},
    onRefresh = {},
    onRequestStoragePermission = {},
    onToggleFallbackPreview = {},
    onCropOffsetChange = { _, _ -> },
    onCropOffsetCommit = { _, _ -> },
    onScaleModeChange = { _, _ -> },
    onMarginColorChange = { _, _ -> },
    onFallbackModeChange = {},
    onToggleProgressOverlay = {},
    onProgressStyleChange = {},
    onProgressFormatChange = {},
    onPickWallpaper = {},
    onRemoveWallpaper = {},
    onSyncNow = {},
    onToggleAutoSync = {},
    onAddQuickTile = {},
    onOpenBooxScreensaverSettings = {},
    onOpenBatteryWhitelist = {},
    onVersionBadgeTap = {}
)

@BooxHardwareMatrixPreviews
@Composable
private fun CoverScreenHardwareMatrixPreview() {
    val config = LocalConfiguration.current
    val smallestDp = minOf(config.screenWidthDp, config.screenHeightDp)
    val art = remember { previewArtworkBitmap() }
    val state = remember(art, smallestDp) {
        val (panelW, panelH) = when {
            smallestDp < 480 -> 824 to 1648
            smallestDp < 600 -> 1072 to 1448
            else -> 1264 to 1680
        }
        previewUiState(
            bitmap = art,
            panelWidth = panelW,
            panelHeight = panelH
        )
    }
    val callbacks = remember { previewCallbacks() }

    EinkTheme {
        Scaffold(
            containerColor = EinkWhite,
            topBar = { BookCoverTopBar(isAppEnabled = true, onToggleAppEnabled = {}) },
            bottomBar = { BookCoverBottomBar(selectedTab = BookCoverTab.COVER, onTabSelected = {}) }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                CoverScreen(state = state, callbacks = callbacks)
            }
        }
    }
}

@Preview(name = "Onboarding Step 3 - Palma Portrait", group = "Boox Screens", widthDp = 412, heightDp = 824, showBackground = true)
@Preview(name = "Onboarding Step 3 - Go 7 Landscape", group = "Boox Screens", widthDp = 840, heightDp = 632, showBackground = true)
@Preview(name = "Onboarding Step 3 - Note Air Landscape", group = "Boox Screens", widthDp = 1240, heightDp = 930, showBackground = true)
@Composable
private fun OnboardingStep3HardwarePreview() {
    val art = remember { previewArtworkBitmap() }
    val state = remember(art) { previewUiState(art) }
    val callbacks = remember { previewCallbacks() }

    EinkTheme {
        OnboardingScreen(
            state = state,
            callbacks = callbacks,
            isInitialCoverReady = true,
            isGeneratingStarter = false,
            starterError = null,
            initialStageName = "SYNC",
            initialLinkConfirmed = true,
            onRetryGenerateStarter = {},
            onCloseOnboarding = {}
        )
    }
}

@Preview(name = "Settings - Palma Portrait", group = "Boox Screens", widthDp = 412, heightDp = 824, showBackground = true)
@Preview(name = "Settings - Go 7 Landscape", group = "Boox Screens", widthDp = 840, heightDp = 632, showBackground = true)
@Preview(name = "Settings - Tab X Landscape", group = "Boox Screens", widthDp = 1600, heightDp = 1200, showBackground = true)
@Composable
private fun SettingsHardwarePreview() {
    val art = remember { previewArtworkBitmap() }
    val state = remember(art) { previewUiState(art) }
    val callbacks = remember { previewCallbacks() }

    EinkTheme {
        Scaffold(
            containerColor = EinkWhite,
            topBar = { BookCoverTopBar(isAppEnabled = true, onToggleAppEnabled = {}) },
            bottomBar = { BookCoverBottomBar(selectedTab = BookCoverTab.SETTINGS, onTabSelected = {}) }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                SettingsScreen(state = state, callbacks = callbacks)
            }
        }
    }
}
