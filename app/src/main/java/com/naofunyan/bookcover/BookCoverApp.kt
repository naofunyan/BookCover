package com.naofunyan.bookcover

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.naofunyan.bookcover.data.BookQueryResult
import com.naofunyan.bookcover.data.KoReaderPatchManager
import com.naofunyan.bookcover.data.KoReaderPatchResult
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.data.ReaderSourceRegistry
import com.naofunyan.bookcover.data.ReaderSourceStatus
import com.naofunyan.bookcover.data.ReadestSource
import com.naofunyan.bookcover.extractor.BitmapDecodeUtils
import com.naofunyan.bookcover.hardware.DeviceProfileResolver
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.pipeline.InitialCoverResult
import com.naofunyan.bookcover.pipeline.PreviousCoverRestoreOutcome
import com.naofunyan.bookcover.pipeline.PrivacySyncOutcome
import com.naofunyan.bookcover.pipeline.RenderedScreensaverResult
import com.naofunyan.bookcover.pipeline.ScreensaverPipeline
import com.naofunyan.bookcover.pipeline.ScreensaverSyncOutcome
import com.naofunyan.bookcover.pipeline.StartupCachedPreview
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.HiddenBookBehavior
import com.naofunyan.bookcover.preferences.PrivacyExclusionMatcher
import com.naofunyan.bookcover.preferences.RenderConfig
import com.naofunyan.bookcover.preferences.SideButtonAction
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.renderer.EinkCanvasRenderer
import com.naofunyan.bookcover.service.AutoSyncControllerFactory
import com.naofunyan.bookcover.service.BooxOptimizationLauncher
import com.naofunyan.bookcover.service.ExternalSyncStateSignal
import com.naofunyan.bookcover.service.ForegroundReaderTracker
import com.naofunyan.bookcover.service.ForegroundReaderDetectorFactory
import com.naofunyan.bookcover.storage.SafStorageAccessor
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.telemetry.CrashReporter
import com.naofunyan.bookcover.ui.components.BookCoverBottomBar
import com.naofunyan.bookcover.ui.components.BookCoverTab
import com.naofunyan.bookcover.ui.components.BookCoverTopBar
import com.naofunyan.bookcover.ui.components.KeepAliveTabSlot
import com.naofunyan.bookcover.ui.screens.BookCoverCallbacks
import com.naofunyan.bookcover.ui.screens.BookCoverUiState
import com.naofunyan.bookcover.ui.screens.CoverScreen
import com.naofunyan.bookcover.ui.screens.FullscreenPreviewOverlay
import com.naofunyan.bookcover.ui.screens.OnboardingScreen
import com.naofunyan.bookcover.ui.screens.OnboardingStage
import com.naofunyan.bookcover.ui.screens.SettingsScreen
import com.naofunyan.bookcover.ui.screens.SideButtonScrollEvent
import com.naofunyan.bookcover.ui.screens.UpdateReleaseModal
import com.naofunyan.bookcover.ui.screens.WallpaperSignalState
import com.naofunyan.bookcover.ui.screens.WelcomeScreen
import com.naofunyan.bookcover.ui.screens.isCoverRotatable
import com.naofunyan.bookcover.ui.screens.isRenderedResultStaleForPrivacy
import com.naofunyan.bookcover.ui.theme.EinkWhite
import com.naofunyan.bookcover.updates.AppUpdateInstallerFactory
import com.naofunyan.bookcover.updates.GithubUpdateChecker
import com.naofunyan.bookcover.updates.UpdateCheckState
import com.naofunyan.bookcover.updates.UpdateInstallState
import com.naofunyan.bookcover.writer.BooxScreensaverLauncher
import com.naofunyan.bookcover.writer.ScreensaverFileStatus
import com.naofunyan.bookcover.writer.ScreensaverWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun BookCoverApp(
    storageAccessor: StorageAccessor,
    neoReaderRepository: NeoReaderRepository,
    refreshSignal: Int,
    openSettingsDirectly: Boolean,
    appUiScale: Float,
    onAppUiScaleChanged: (Float) -> Unit,
    onSettingsRouteConsumed: () -> Unit,
    onAppEnabledChanged: (Boolean) -> Unit,
    onRequestGithubPermissions: () -> Unit,
    onOpenLegacyUi: () -> Unit,
    onRegisterSideButtonHandler: (((isUp: Boolean) -> Boolean)?) -> Unit = {}
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val coroutineScope = rememberCoroutineScope()
    val syncPrefs = remember { SyncPreferences(baseContext) }
    var selectedLanguageCode by remember { mutableStateOf(syncPrefs.selectedLanguageCode) }
    val effectiveLanguageCode = remember(selectedLanguageCode) {
        AppLocalization.resolveEffectiveLanguageCode(selectedLanguageCode)
    }
    val localizedContext = remember(baseContext, baseConfig, selectedLanguageCode) {
        AppLocalization.localizedContext(baseContext, selectedLanguageCode)
    }
    val localizedConfig = remember(baseConfig, selectedLanguageCode) {
        AppLocalization.buildLocalizedConfiguration(baseConfig, selectedLanguageCode)
    }
    val screensaverWriter = remember { ScreensaverWriter(baseContext) }
    val screensaverPipeline = remember {
        ScreensaverPipeline(
            context = baseContext,
            syncPreferences = syncPrefs,
            screensaverWriter = screensaverWriter
        )
    }
    val autoSyncController = remember { AutoSyncControllerFactory.create(baseContext) }

    var selectedTab by rememberSaveable { mutableStateOf(if (openSettingsDirectly) BookCoverTab.SETTINGS else BookCoverTab.COVER) }
    var showOnboarding by rememberSaveable {
        mutableStateOf(!openSettingsDirectly && !syncPrefs.hasCompletedOnboarding)
    }
    var showWelcomeScreen by rememberSaveable {
        mutableStateOf(
            !openSettingsDirectly &&
                !syncPrefs.hasCompletedOnboarding &&
                syncPrefs.onboardingStage == null &&
                !storageAccessor.hasStoragePermission()
        )
    }
    var openedOnboardingFromSettings by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openSettingsDirectly) {
        if (openSettingsDirectly) {
            showOnboarding = false
            showWelcomeScreen = false
            selectedTab = BookCoverTab.SETTINGS
            onSettingsRouteConsumed()
        }
    }
    var isCreatingStarterCover by remember { mutableStateOf(false) }
    var starterCoverAttempted by rememberSaveable { mutableStateOf(false) }
    var starterCoverReady by rememberSaveable { mutableStateOf(false) }
    var starterCoverError by rememberSaveable { mutableStateOf<String?>(null) }
    var starterCoverIsNotOwner by rememberSaveable { mutableStateOf(false) }
    var starterSyncedFromBook by rememberSaveable { mutableStateOf(false) }
    var devTapCount by remember { mutableIntStateOf(0) }
    var lastDevTapMillis by remember { mutableLongStateOf(0L) }

    var profile by remember { mutableStateOf(DeviceProfileResolver.resolveQuick(baseContext)) }
    var hasPermission by remember { mutableStateOf(storageAccessor.hasStoragePermission()) }
    var permissionSummary by remember { mutableStateOf(storageAccessor.getPermissionSummary()) }
    var grantedBookFolders by remember {
        mutableStateOf((storageAccessor as? SafStorageAccessor)?.getGrantedFolders().orEmpty())
    }
    var bookResult by remember { mutableStateOf<BookQueryResult?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }

    var renderConfig by remember { mutableStateOf(syncPrefs.loadConfig()) }
    var forceFallbackPreview by remember { mutableStateOf(false) }
    var renderedResult by remember { mutableStateOf<RenderedScreensaverResult?>(null) }
    var isRenderingPreview by remember { mutableStateOf(false) }
    var cachedIllustrationKey by remember { mutableStateOf<String?>(null) }
    var cachedIllustrationResult by remember { mutableStateOf<RenderedScreensaverResult?>(null) }
    val cachedFallbackResults = remember { LinkedHashMap<String, RenderedScreensaverResult>() }
    var cachedFallbackBookKey by remember { mutableStateOf<String?>(null) }
    var activeFallbackCacheKey by remember { mutableStateOf<String?>(null) }
    val cachedPrivacyResults = remember { LinkedHashMap<String, RenderedScreensaverResult>() }
    var activePrivacyCacheKey by remember { mutableStateOf<String?>(null) }
    var knownCoverlessSourceKey by remember { mutableStateOf<String?>(null) }
    var knownCoverlessAuthor by remember { mutableStateOf<String?>(null) }
    val putFallbackCache: (String, RenderedScreensaverResult) -> Unit = { key, value ->
        cachedFallbackResults.remove(key)
        cachedFallbackResults[key] = value
        while (cachedFallbackResults.size > 4) {
            val eldestKey = cachedFallbackResults.keys.firstOrNull() ?: break
            cachedFallbackResults.remove(eldestKey)
        }
    }
    val putPrivacyCache: (String, RenderedScreensaverResult) -> Unit = { key, value ->
        cachedPrivacyResults.remove(key)
        cachedPrivacyResults[key] = value
        while (cachedPrivacyResults.size > 2) {
            val eldestKey = cachedPrivacyResults.keys.firstOrNull() ?: break
            cachedPrivacyResults.remove(eldestKey)
        }
    }
    val currentWallpaperModified = remember(renderConfig.hasCustomWallpaper, renderConfig.customWallpaperRevision) {
        syncPrefs.getCustomWallpaperLastModified()
    }

    val currentBook = (bookResult as? BookQueryResult.Success)?.book
    val currentUuid = currentBook?.uuid
    val activeBookExclusion = remember(currentBook, renderConfig.privacyExclusions) {
        currentBook?.let { PrivacyExclusionMatcher.match(it, renderConfig.privacyExclusions) }
    }
    val effectivePrivacyCoverActive = renderConfig.privacyModeEnabled ||
        (activeBookExclusion != null &&
            renderConfig.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.PRIVACY_COVER)
    val effectiveKeepPreviousActive = !renderConfig.privacyModeEnabled &&
        activeBookExclusion != null &&
        renderConfig.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.KEEP_PREVIOUS_COVER
    val isCustomWallpaperPreview = forceFallbackPreview && renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER
    val isCustomWallpaperActive = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
        if (effectivePrivacyCoverActive) {
            renderConfig.hasCustomWallpaper
        } else {
            forceFallbackPreview || renderedResult?.isFallback == true
        }

    var savedBookCropOffset by remember { mutableStateOf(syncPrefs.getDefaultCropOffset()) }
    var cropOffsetX by remember { mutableFloatStateOf(savedBookCropOffset.first) }
    var cropOffsetY by remember { mutableFloatStateOf(savedBookCropOffset.second) }
    var savedWallpaperCropOffset by remember { mutableStateOf(syncPrefs.getWallpaperCropOffset()) }
    var rotationDegrees by remember { mutableIntStateOf(0) }
    var savedBookRotation by remember { mutableIntStateOf(0) }
    var savedWallpaperRotation by remember { mutableIntStateOf(syncPrefs.getWallpaperRotationDegrees()) }
    var activeBookCoverPageIndex by remember { mutableStateOf<Int?>(null) }
    var appliedCoverPageIndex by remember { mutableStateOf<Int?>(null) }
    var activeBookForceFallback by remember { mutableStateOf(false) }
    var coverPageDebounceJob by remember { mutableStateOf<Job?>(null) }
    var lastInitializedBookUuid by remember { mutableStateOf<String?>(null) }
    var lastRenderedSourceKey by remember { mutableStateOf<String?>(null) }
    val previewRequestId = remember { IntArray(1) }
    var previewReloadNonce by remember { mutableIntStateOf(0) }
    val activeBook = (bookResult as? BookQueryResult.Success)?.book
    val activeFallbackBookKey = activeBook?.let {
        "${it.uuid}|${it.nativeAbsolutePath}|${it.coverImagePath.orEmpty()}|${it.lastAccessMillis}|${profile.panelWidth}x${profile.panelHeight}|$previewReloadNonce"
    }
    val isActiveBookCoverless = activeFallbackBookKey != null &&
        knownCoverlessSourceKey == activeFallbackBookKey

    var syncHistory by remember { mutableStateOf(syncPrefs.loadSyncHistory()) }
    var fileStatus by remember {
        mutableStateOf(
            ScreensaverFileStatus(
                exists = false,
                absolutePath = "",
                fileSizeBytes = 0L,
                lastModifiedMillis = 0L
            )
        )
    }
    var isSyncing by remember { mutableStateOf(false) }
    var isPrivacySyncing by remember { mutableStateOf(false) }
    var proactiveSettingsSyncJob by remember { mutableStateOf<Job?>(null) }
    var privacySyncJob by remember { mutableStateOf<Job?>(null) }
    var privacySyncGeneration by remember { mutableIntStateOf(0) }
    var lastSyncOutcome by remember { mutableStateOf<ScreensaverSyncOutcome?>(null) }

    var isAppEnabled by remember { mutableStateOf(syncPrefs.isAppEnabled) }
    var isAutoSyncEnabled by remember { mutableStateOf(syncPrefs.isAutoSyncEnabled) }
    var isBatteryOptimizedWhitelisted by remember {
        mutableStateOf(BooxOptimizationLauncher.isIgnoringBatteryOptimizations(baseContext))
    }
    var hasOpenedBooxFreeze by remember {
        mutableStateOf(syncPrefs.hasOpenedBooxFreeze)
    }
    var isBooxFreezeConfirmed by remember {
        mutableStateOf(syncPrefs.isBooxFreezeConfirmed)
    }
    var isNaviBallSyncEnabled by remember {
        mutableStateOf(syncPrefs.isNaviBallQuickSyncEnabled)
    }
    var isQuickTileAdded by remember { mutableStateOf(syncPrefs.isQuickTileAdded) }
    var isPrivacyTileAdded by remember { mutableStateOf(syncPrefs.isPrivacyTileAdded) }
    var hideReadingBannerInPrivacyMode by remember { mutableStateOf(syncPrefs.hideReadingBannerInPrivacyMode) }
    var hiddenBooksSortOrder by remember { mutableStateOf(syncPrefs.hiddenBooksSortOrder) }
    var excludedFoldersSortOrder by remember { mutableStateOf(syncPrefs.excludedFoldersSortOrder) }
    var prunedHiddenBookTitles by remember { mutableStateOf<List<String>>(emptyList()) }
    var sideButtonAction by remember { mutableStateOf(syncPrefs.sideButtonAction) }
    var coverSideButtonScrollEvent by remember { mutableStateOf<SideButtonScrollEvent?>(null) }
    var settingsSideButtonScrollEvent by remember { mutableStateOf<SideButtonScrollEvent?>(null) }
    var sideButtonScrollSeq by remember { mutableLongStateOf(0L) }
    var isCrashReportingEnabled by remember { mutableStateOf(syncPrefs.isCrashReportingEnabled) }
    val updateInstaller = remember { AppUpdateInstallerFactory.create() }
    val updateInstallState by updateInstaller.state.collectAsState()
    var updateCheckState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
    var showUpdateModal by rememberSaveable { mutableStateOf(false) }
    var starterThumbnail by remember { mutableStateOf<Bitmap?>(null) }

    val foregroundDetector = remember { ForegroundReaderDetectorFactory.create(baseContext) }
    val activeBookResolver = remember(neoReaderRepository) {
        ReaderSourceRegistry.createResolver(
            context = baseContext,
            syncPreferences = syncPrefs,
            neoReaderRepository = neoReaderRepository,
            foregroundDetector = foregroundDetector
        )
    }
    var readerSourceStatuses by remember { mutableStateOf<List<ReaderSourceStatus>>(emptyList()) }
    var readerSourceStatusesNeedRefresh by remember { mutableStateOf(false) }
    var lastPreQueriedBooks by remember { mutableStateOf<Map<String, BookQueryResult>>(emptyMap()) }
    var activeSourceInspectJob by remember { mutableStateOf<Job?>(null) }
    var startupCachedPreview by remember { mutableStateOf<StartupCachedPreview?>(null) }
    var isUsageAccessGranted by remember { mutableStateOf(foregroundDetector.hasUsageAccessPermission()) }
    var isUsageAccessTieBreakerEnabled by remember {
        mutableStateOf(isUsageAccessGranted && syncPrefs.isUsageAccessTieBreakerEnabled)
    }
    var pendingUsageAccessAutoEnable by remember { mutableStateOf(false) }
    var openReadingAppsSignal by remember { mutableIntStateOf(0) }
    var settingsResetSignal by remember { mutableIntStateOf(0) }
    var pendingSafFolderSourceId by remember { mutableStateOf<String?>(null) }

    // Startup cleanup of stale update cache/sessions + hydrate any previously detected update
    LaunchedEffect(Unit) {
        if (storageAccessor.flavorName == "github") {
            withContext(Dispatchers.IO) {
                updateInstaller.cleanupStaleFilesAndSessions(baseContext)
            }
            val cached = syncPrefs.loadCachedUpdateRelease()
            if (cached != null) {
                if (cached.supportsInAppUpdate &&
                    GithubUpdateChecker.compareReleaseVersions(BuildConfig.VERSION_NAME, cached.tagName) < 0
                ) {
                    updateCheckState = UpdateCheckState.UpdateAvailable(cached)
                } else {
                    syncPrefs.clearCachedUpdateRelease()
                }
            }
        }
    }

    // Launch PackageInstaller's 1-tap system confirmation directly from foreground Activity
    LaunchedEffect(updateInstaller) {
        if (updateInstaller.isSupported) {
            updateInstaller.pendingConfirmIntent.collect { confirmIntent ->
                try {
                    baseContext.startActivity(confirmIntent)
                } catch (_: Exception) {
                    runCatching {
                        val fallback = Intent(confirmIntent).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        baseContext.startActivity(fallback)
                    }
                }
            }
        }
    }

    // Lightweight foreground-only auto-checker (GitHub flavor only, throttled to once per 24h)
    LaunchedEffect(showOnboarding, refreshSignal) {
        if (showOnboarding || storageAccessor.flavorName != "github") return@LaunchedEffect
        if (updateCheckState is UpdateCheckState.Checking) return@LaunchedEffect
        if (!syncPrefs.shouldAutoCheckForUpdates()) return@LaunchedEffect

        val cached = syncPrefs.loadCachedUpdateRelease()
        val response = GithubUpdateChecker.checkLatestReleaseWithCache(
            currentVersion = BuildConfig.VERSION_NAME,
            context = localizedContext,
            ifNoneMatchEtag = syncPrefs.lastUpdateCheckEtag,
            cachedRelease = cached
        )
        when (val result = response.state) {
            is UpdateCheckState.UpdateAvailable -> {
                syncPrefs.lastUpdateCheckMillis = System.currentTimeMillis()
                response.etag?.let { syncPrefs.lastUpdateCheckEtag = it }
                syncPrefs.saveCachedUpdateRelease(result.release)
                updateCheckState = result
            }
            is UpdateCheckState.UpToDate -> {
                syncPrefs.lastUpdateCheckMillis = System.currentTimeMillis()
                response.etag?.let { syncPrefs.lastUpdateCheckEtag = it }
                syncPrefs.clearCachedUpdateRelease()
                updateCheckState = result
            }
            is UpdateCheckState.Error -> {
                // Fail silently in the background when offline/rate-limited; keep any cached update intact.
            }
            else -> Unit
        }
    }

    // Auto-resume in-app download when returning from Android's "Allow from this source" toggle
    LaunchedEffect(refreshSignal, updateInstallState) {
        if (updateInstaller.isSupported &&
            updateInstallState is UpdateInstallState.NeedsInstallPermission &&
            updateInstaller.canRequestPackageInstalls(baseContext)
        ) {
            val available = (updateCheckState as? UpdateCheckState.UpdateAvailable)?.release
            if (available != null) {
                updateInstaller.startUpdate(baseContext, available, localizedContext)
            }
        }
    }
    var wallpaperSignalState by rememberSaveable { mutableStateOf(WallpaperSignalState.IDLE) }
    var openedBooxWallpaperPending by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(showOnboarding) {
        if (!showOnboarding) {
            onDispose {}
        } else {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    if (intent?.action == "onyx.action.WALLPAPER_CHANGED") {
                        wallpaperSignalState = WallpaperSignalState.DETECTED
                        openedBooxWallpaperPending = false
                    }
                }
            }
            ContextCompat.registerReceiver(
                baseContext,
                receiver,
                IntentFilter("onyx.action.WALLPAPER_CHANGED"),
                ContextCompat.RECEIVER_EXPORTED
            )
            onDispose {
                try {
                    baseContext.unregisterReceiver(receiver)
                } catch (_: Exception) {
                }
            }
        }
    }

    var starterThumbnailKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(
        showOnboarding,
        hasPermission,
        fileStatus.exists,
        fileStatus.absolutePath,
        fileStatus.fileSizeBytes,
        fileStatus.lastModifiedMillis,
        starterCoverReady,
        starterSyncedFromBook,
        refreshSignal
    ) {
        if (!showOnboarding || (!fileStatus.exists && !starterCoverReady)) {
            starterThumbnail = null
            starterThumbnailKey = null
            return@LaunchedEffect
        }
        val targetKey = "${fileStatus.absolutePath}|${fileStatus.fileSizeBytes}|${fileStatus.lastModifiedMillis}|$starterCoverReady|$starterSyncedFromBook"
        if (starterThumbnail != null && starterThumbnailKey == targetKey) {
            return@LaunchedEffect
        }
        val decoded = withContext(Dispatchers.IO) {
            screensaverWriter.loadThumbnailBitmap(sampleSize = 8)
        }
        starterThumbnail = decoded
        starterThumbnailKey = if (decoded != null) targetKey else null
    }

    var customWallpaperThumbnail by remember { mutableStateOf<Bitmap?>(null) }
    var customWallpaperDimensions by remember { mutableStateOf<String?>(null) }
    var customWallpaperSizeKb by remember { mutableLongStateOf(0L) }

    LaunchedEffect(renderConfig.hasCustomWallpaper, renderConfig.customWallpaperRevision, selectedLanguageCode) {
        if (renderConfig.hasCustomWallpaper) {
            withContext(Dispatchers.IO) {
                val file = syncPrefs.getWallpaperFile()
                if (file.exists() && file.length() > 0) {
                    customWallpaperSizeKb = (file.length() + 1023) / 1024
                    val decoded = BitmapDecodeUtils.decodeSampledBitmap(
                        openStream = { FileInputStream(file) },
                        reqWidth = 400,
                        reqHeight = 400
                    )
                    customWallpaperThumbnail = decoded?.bitmap
                    customWallpaperDimensions = decoded?.let {
                        localizedContext.getString(R.string.common_dimensions_px, it.originalWidth, it.originalHeight)
                    }
                } else {
                    customWallpaperThumbnail = null
                    customWallpaperDimensions = null
                    customWallpaperSizeKb = 0L
                }
            }
        } else {
            customWallpaperThumbnail = null
            customWallpaperDimensions = null
            customWallpaperSizeKb = 0L
        }
    }

    val refreshPermissionState: () -> Unit = {
        hasPermission = storageAccessor.hasStoragePermission()
        permissionSummary = storageAccessor.getPermissionSummary()
        grantedBookFolders = (storageAccessor as? SafStorageAccessor)?.getGrantedFolders().orEmpty()
    }

    var activeToggleToast by remember { mutableStateOf<Toast?>(null) }
    val showToggleToast: (String) -> Unit = { message ->
        activeToggleToast?.cancel()
        activeToggleToast = Toast.makeText(localizedContext, message, Toast.LENGTH_SHORT).also {
            it.show()
        }
    }

    val startAutoSyncWithToast: () -> Unit = {
        autoSyncController.start()
        isAutoSyncEnabled = true
        val msg = localizedContext.getString(
            if (isAppEnabled) R.string.toast_autosync_enabled else R.string.toast_autosync_enabled_paused
        )
        showToggleToast(msg)
    }

    val clearNotOwnerErrorIfNeeded: () -> Unit = {
        if ((lastSyncOutcome as? ScreensaverSyncOutcome.Error)?.isNotOwnerError == true) {
            lastSyncOutcome = null
        }
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissionState()
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        val targetSourceId = pendingSafFolderSourceId
        pendingSafFolderSourceId = null
        if (treeUri != null) {
            try {
                if (targetSourceId == ReaderSourceIds.READEST) {
                    val resolvedPath = SafStorageAccessor.resolveNativePathFromTreeUri(treeUri)
                    if (resolvedPath == null) {
                        Toast.makeText(
                            localizedContext,
                            localizedContext.getString(R.string.toast_readest_local_folder_only),
                            Toast.LENGTH_SHORT
                        ).show()
                        return@rememberLauncherForActivityResult
                    }
                    val normalized = ReadestSource.resolveRootDir(resolvedPath)
                    if (ReadestSource.shouldPersistCustomFolderSelection(
                            flavorName = storageAccessor.flavorName,
                            selectedFolderPath = normalized,
                            existingCustomFolderPath = syncPrefs.getReaderCustomFolderPath(ReaderSourceIds.READEST),
                            isDefaultFolderAlreadyGranted = storageAccessor.isPathCoveredByGrant(
                                ReadestSource.DEFAULT_DATA_FOLDER
                            )
                        )
                    ) {
                        syncPrefs.setReaderCustomFolderPath(
                            ReaderSourceIds.READEST,
                            normalized
                        )
                    }
                }
                if (storageAccessor.flavorName == "play") {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                    baseContext.contentResolver.takePersistableUriPermission(treeUri, flags)
                    (storageAccessor as? SafStorageAccessor)?.addTreeUri(treeUri)
                    refreshPermissionState()
                    if (showOnboarding && !starterSyncedFromBook) {
                        starterCoverAttempted = false
                        starterCoverReady = false
                        starterCoverError = null
                    }
                }
                if (targetSourceId != null) {
                    autoSyncController.syncReaderSourcesChanged()
                }
                coroutineScope.launch {
                    val resolution = if (storageAccessor.hasStoragePermission()) {
                        activeBookResolver.resolveActiveBookDetailed(storageAccessor)
                    } else {
                        null
                    }
                    bookResult = resolution?.result
                    val preQueried = resolution?.queriedBySourceId.orEmpty()
                    lastPreQueriedBooks = preQueried
                    readerSourceStatusesNeedRefresh = false
                    activeSourceInspectJob?.cancel()
                    readerSourceStatuses = activeBookResolver.inspectAllSources(storageAccessor, preQueried)
                }
            } catch (e: Exception) {
                Toast.makeText(
                    localizedContext,
                    localizedContext.getString(R.string.toast_saf_persist_failed, e.message.orEmpty()),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val wallpaperPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { imageUri ->
        if (imageUri != null) {
            coroutineScope.launch {
                try {
                    val saved = withContext(Dispatchers.IO) {
                        baseContext.contentResolver.openInputStream(imageUri)?.use { stream ->
                            syncPrefs.saveCustomWallpaper(stream)
                        } ?: false
                    }
                    if (saved) {
                        renderConfig = syncPrefs.loadConfig()
                        Toast.makeText(
                            localizedContext,
                            localizedContext.getString(R.string.toast_wallpaper_saved),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            localizedContext,
                            localizedContext.getString(R.string.toast_wallpaper_save_failed),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(
                        localizedContext,
                        localizedContext.getString(R.string.toast_wallpaper_save_error, e.message.orEmpty()),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startAutoSyncWithToast()
        } else {
            Toast.makeText(
                localizedContext,
                localizedContext.getString(R.string.toast_notification_perm_required),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val onToggleAppEnabled: (Boolean) -> Unit = { enable ->
        syncPrefs.isAppEnabled = enable
        ForegroundReaderTracker.syncState(baseContext)
        isAppEnabled = enable
        if (enable) {
            if (isAutoSyncEnabled && !autoSyncController.isRunning) {
                autoSyncController.start()
            }
            showToggleToast(localizedContext.getString(R.string.toast_app_enabled))
        } else {
            ++privacySyncGeneration
            privacySyncJob?.cancel()
            isPrivacySyncing = false
            autoSyncController.pause()
            showToggleToast(localizedContext.getString(R.string.toast_app_disabled))
        }
        BooxOptimizationLauncher.requestTileListeningStateRefresh(baseContext)
        onAppEnabledChanged(enable)
    }

    val computePrivacyPreviewCacheKey: (RenderConfig) -> String = { targetConfig ->
        val isWpPrivacy = targetConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
            targetConfig.hasCustomWallpaper
        if (isWpPrivacy) {
            "PRIVACY|CUSTOM_WALLPAPER|${targetConfig.customWallpaperRevision}|${profile.panelWidth}x${profile.panelHeight}"
        } else {
            "PRIVACY|STANDBY|${targetConfig.effectiveTypographicMarginColor()}|${targetConfig.fallbackCanvasOrientation}|${profile.panelWidth}x${profile.panelHeight}|$selectedLanguageCode"
        }
    }

    val buildTypographicFallbackCacheKey: (String, String, String?, RenderConfig, Boolean, String) -> String = { sourceKey, title, author, config, hasReadingProgress, langCode ->
        val hideFooter = EinkCanvasRenderer.shouldHideTypographicFooter(config, hasReadingProgress)
        val reserveTop = EinkCanvasRenderer.shouldReserveTopTypographicInset(config, hasReadingProgress)
        "$sourceKey|TYPOGRAPHIC|${config.typographicStyle}|$title|${author.orEmpty()}|${config.effectiveTypographicMarginColor()}|${config.fallbackCanvasOrientation}|$langCode|$hideFooter|$reserveTop"
    }

    val applyImmediatePrivacyPreviewTransition: (RenderConfig) -> Unit = { targetConfig ->
        val showPrivacyPreview = targetConfig.privacyModeEnabled ||
            (currentBook != null &&
                PrivacyExclusionMatcher.match(currentBook, targetConfig.privacyExclusions) != null &&
                targetConfig.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.PRIVACY_COVER)
        if (showPrivacyPreview) {
            val isWpPrivacy = targetConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
                targetConfig.hasCustomWallpaper
            val sourceKey = "PRIVACY|$isWpPrivacy|${targetConfig.fallbackMode}|${targetConfig.hasCustomWallpaper}|${targetConfig.customWallpaperRevision}"
            val privacyCacheKey = computePrivacyPreviewCacheKey(targetConfig)
            val cachedPrivacy = cachedPrivacyResults[privacyCacheKey]
            if (cachedPrivacy != null) {
                if (isWpPrivacy) {
                    val (wpX, wpY) = syncPrefs.getWallpaperCropOffset().also { savedWallpaperCropOffset = it }
                    val wpRot = syncPrefs.getWallpaperRotationDegrees().also { savedWallpaperRotation = it }
                    cropOffsetX = wpX
                    cropOffsetY = wpY
                    rotationDegrees = wpRot
                } else {
                    cropOffsetX = 0.5f
                    cropOffsetY = 0.5f
                    rotationDegrees = 0
                }
                lastRenderedSourceKey = sourceKey
                activePrivacyCacheKey = privacyCacheKey
                renderedResult = cachedPrivacy
                isRenderingPreview = false
            } else {
                isRenderingPreview = true
            }
        } else {
            val book = (bookResult as? BookQueryResult.Success)?.book
            if (book != null && hasPermission) {
                val fallbackBookKey = "${book.uuid}|${book.nativeAbsolutePath}|${book.coverImagePath.orEmpty()}|${book.lastAccessMillis}|${profile.panelWidth}x${profile.panelHeight}|$previewReloadNonce"
                val illustratedSourceKey = "$fallbackBookKey|pg=${appliedCoverPageIndex ?: -1}"
                val isKnownCoverless = knownCoverlessSourceKey == fallbackBookKey
                val isShowingCustomWallpaper = targetConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
                    (forceFallbackPreview || isKnownCoverless)
                val sourceKey = "${book.uuid}|$forceFallbackPreview|$isShowingCustomWallpaper|${targetConfig.fallbackMode}|${targetConfig.hasCustomWallpaper}|${targetConfig.customWallpaperRevision}"
                val effectiveKnownAuthor = if (isKnownCoverless) {
                    knownCoverlessAuthor
                } else {
                    cachedIllustrationResult
                        ?.takeIf { cachedIllustrationKey?.startsWith("${book.uuid}|") == true }
                        ?.extractedAuthor
                }
                val fallbackCacheKey = if (targetConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER && targetConfig.hasCustomWallpaper) {
                    "$fallbackBookKey|CUSTOM_WALLPAPER|${targetConfig.customWallpaperRevision}"
                } else {
                    buildTypographicFallbackCacheKey(
                        fallbackBookKey,
                        book.title,
                        effectiveKnownAuthor,
                        targetConfig,
                        book.readingProgress != null,
                        selectedLanguageCode
                    )
                }
                val cachedIllustration = cachedIllustrationResult
                val cachedFallback = cachedFallbackResults[fallbackCacheKey]
                when {
                    !forceFallbackPreview && !isKnownCoverless &&
                        cachedIllustration != null &&
                        cachedIllustration.accessDeniedPath == null &&
                        !cachedIllustration.isFallback &&
                        cachedIllustrationKey == illustratedSourceKey -> {
                        val (savedX, savedY) = syncPrefs.getCropOffset(book.uuid).also { savedBookCropOffset = it }
                        val savedRot = syncPrefs.getRotationDegrees(book.uuid).also { savedBookRotation = it }
                        cropOffsetX = savedX
                        cropOffsetY = savedY
                        rotationDegrees = savedRot
                        lastRenderedSourceKey = sourceKey
                        activeFallbackCacheKey = null
                        renderedResult = cachedIllustration
                        isRenderingPreview = false
                    }
                    (forceFallbackPreview || isKnownCoverless) && cachedFallback != null -> {
                        val useWallpaperCrop = cachedFallback.sourceFormat == "CUSTOM_WALLPAPER"
                        val (savedX, savedY) = if (useWallpaperCrop) {
                            syncPrefs.getWallpaperCropOffset().also { savedWallpaperCropOffset = it }
                        } else {
                            syncPrefs.getCropOffset(book.uuid).also { savedBookCropOffset = it }
                        }
                        val savedRot = if (useWallpaperCrop) {
                            syncPrefs.getWallpaperRotationDegrees().also { savedWallpaperRotation = it }
                        } else {
                            0
                        }
                        cropOffsetX = savedX
                        cropOffsetY = savedY
                        rotationDegrees = savedRot
                        lastRenderedSourceKey = sourceKey
                        activeFallbackCacheKey = fallbackCacheKey
                        renderedResult = cachedFallback
                        isRenderingPreview = false
                    }
                    else -> {
                        isRenderingPreview = true
                    }
                }
            }
        }
    }

    val syncAfterExclusionChange: (RenderConfig) -> Unit = { updatedConfig ->
        val book = (bookResult as? BookQueryResult.Success)?.book
        val exclusion = book?.let { PrivacyExclusionMatcher.match(it, updatedConfig.privacyExclusions) }
        val wantsPrivacyCover = !updatedConfig.privacyModeEnabled &&
            exclusion != null &&
            updatedConfig.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.PRIVACY_COVER &&
            (storageAccessor.flavorName == "play" || hasPermission)
        val shouldRestoreBook = !updatedConfig.privacyModeEnabled &&
            exclusion == null &&
            book != null &&
            hasPermission &&
            (syncHistory.lastSyncedBookUuid == ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID || isAutoSyncEnabled)
        val isDisplayingPrivacyOrExcludedBook =
            syncHistory.lastSyncedBookUuid == ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID ||
                (book != null && syncHistory.lastSyncedBookUuid == book.uuid)
        val shouldRestorePreviousCover = !updatedConfig.privacyModeEnabled &&
            exclusion != null &&
            updatedConfig.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.KEEP_PREVIOUS_COVER &&
            isDisplayingPrivacyOrExcludedBook &&
            (storageAccessor.flavorName == "play" || hasPermission)
        BooxOptimizationLauncher.requestTileListeningStateRefresh(baseContext)
        if (!isAppEnabled || updatedConfig.privacyModeEnabled) {
            // Respect global Power OFF and global Privacy Mode overrides.
        } else if (wantsPrivacyCover || shouldRestoreBook || shouldRestorePreviousCover) {
            val generation = ++privacySyncGeneration
            proactiveSettingsSyncJob?.cancel()
            privacySyncJob?.cancel()
            if (selectedTab == BookCoverTab.COVER) {
                isPrivacySyncing = true
            }
            privacySyncJob = coroutineScope.launch {
                try {
                    delay(450.milliseconds)
                    if (privacySyncGeneration != generation) return@launch
                    if (wantsPrivacyCover) {
                        when (
                            val outcome = screensaverPipeline.syncPrivacyCover(
                                config = updatedConfig,
                                profile = profile,
                                skipIfAlreadyInSync = false,
                                cropOffsetX = null,
                                cropOffsetY = null,
                                rotationDegrees = null,
                                triggerSource = "Settings Update"
                            )
                        ) {
                            is PrivacySyncOutcome.Success -> {
                                if (privacySyncGeneration != generation) return@launch
                                starterCoverIsNotOwner = false
                                starterCoverError = null
                                clearNotOwnerErrorIfNeeded()
                                syncHistory = syncPrefs.loadSyncHistory()
                                fileStatus = withContext(Dispatchers.IO) {
                                    screensaverWriter.inspectExistingScreensaverFile()
                                }
                                autoSyncController.updateLastProcessedUuid(
                                    uuid = ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                                    progressSignature = null
                                )
                            }
                            is PrivacySyncOutcome.Error -> {
                                if (privacySyncGeneration != generation) return@launch
                                if (outcome.isNotOwnerError) {
                                    starterCoverIsNotOwner = true
                                    starterCoverError = outcome.reason
                                }
                            }
                        }
                    } else if (shouldRestorePreviousCover) {
                        when (
                            val outcome = screensaverPipeline.restorePreviousBookCover(
                                config = updatedConfig,
                                currentBook = book,
                                triggerSource = "Settings Update"
                            )
                        ) {
                            is PreviousCoverRestoreOutcome.Success -> {
                                if (privacySyncGeneration != generation) return@launch
                                starterCoverIsNotOwner = false
                                starterCoverError = null
                                clearNotOwnerErrorIfNeeded()
                                syncHistory = syncPrefs.loadSyncHistory()
                                fileStatus = withContext(Dispatchers.IO) {
                                    screensaverWriter.inspectExistingScreensaverFile()
                                }
                                autoSyncController.updateLastProcessedUuid(
                                    uuid = outcome.snapshot.uuid,
                                    progressSignature = outcome.snapshot.progressSignature
                                )
                            }
                            is PreviousCoverRestoreOutcome.Error -> {
                                if (privacySyncGeneration != generation) return@launch
                                if (outcome.isNotOwnerError) {
                                    starterCoverIsNotOwner = true
                                    starterCoverError = outcome.reason
                                }
                            }
                            is PreviousCoverRestoreOutcome.Unavailable -> {
                                if (syncHistory.lastSyncedBookUuid == book.uuid) {
                                    when (
                                        val fallbackOutcome = screensaverPipeline.syncPrivacyCover(
                                            config = updatedConfig,
                                            profile = profile,
                                            skipIfAlreadyInSync = false,
                                            cropOffsetX = null,
                                            cropOffsetY = null,
                                            rotationDegrees = null,
                                            triggerSource = "Settings Update"
                                        )
                                    ) {
                                        is PrivacySyncOutcome.Success -> {
                                            if (privacySyncGeneration != generation) return@launch
                                            starterCoverIsNotOwner = false
                                            starterCoverError = null
                                            clearNotOwnerErrorIfNeeded()
                                            syncHistory = syncPrefs.loadSyncHistory()
                                            fileStatus = withContext(Dispatchers.IO) {
                                                screensaverWriter.inspectExistingScreensaverFile()
                                            }
                                            autoSyncController.updateLastProcessedUuid(
                                                uuid = ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                                                progressSignature = null
                                            )
                                        }
                                        is PrivacySyncOutcome.Error -> {
                                            if (privacySyncGeneration != generation) return@launch
                                            if (fallbackOutcome.isNotOwnerError) {
                                                starterCoverIsNotOwner = true
                                                starterCoverError = fallbackOutcome.reason
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val targetBook = requireNotNull(book)
                        val outcome = screensaverPipeline.syncActiveBook(
                            storageAccessor = storageAccessor,
                            book = targetBook,
                            config = updatedConfig,
                            profile = profile,
                            skipIfAlreadyInSync = false,
                            cropOffsetX = null,
                            cropOffsetY = null,
                            rotationDegrees = null,
                            triggerSource = "Settings Update"
                        )
                        if (privacySyncGeneration != generation) return@launch
                        lastSyncOutcome = outcome
                        syncHistory = syncPrefs.loadSyncHistory()
                        fileStatus = withContext(Dispatchers.IO) {
                            screensaverWriter.inspectExistingScreensaverFile()
                        }
                        if (outcome is ScreensaverSyncOutcome.Success) {
                            starterCoverIsNotOwner = false
                            starterCoverError = null
                            autoSyncController.updateLastProcessedUuid(
                                uuid = targetBook.uuid,
                                progressSignature = ScreensaverPipeline.computeProgressSignature(
                                    targetBook.readingProgress,
                                    updatedConfig,
                                    effectiveLanguageCode
                                )
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } finally {
                    if (privacySyncGeneration == generation) {
                        isPrivacySyncing = false
                    }
                }
            }
        } else {
            ++privacySyncGeneration
            privacySyncJob?.cancel()
            isPrivacySyncing = false
        }
    }

    val ignoredFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            val canonicalPath = docId?.let { PrivacyExclusionMatcher.treeDocIdToCanonicalPath(it) }
            if (canonicalPath == null) {
                showToggleToast(localizedContext.getString(R.string.toast_privacy_folder_unsupported))
            } else if (!syncPrefs.addIgnoredFolder(canonicalPath)) {
                showToggleToast(localizedContext.getString(R.string.toast_privacy_folder_exists))
            } else {
                val updatedConfig = syncPrefs.loadConfig()
                if (selectedTab == BookCoverTab.COVER) {
                    applyImmediatePrivacyPreviewTransition(updatedConfig)
                }
                renderConfig = updatedConfig
                showToggleToast(localizedContext.getString(R.string.toast_privacy_folder_added))
                syncAfterExclusionChange(updatedConfig)
            }
        }
    }

    val hiddenBookPickerLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenDocument() {
            override fun createIntent(context: Context, input: Array<String>): Intent {
                return super.createIntent(context, input).apply {
                    putExtra(
                        DocumentsContract.EXTRA_INITIAL_URI,
                        DocumentsContract.buildDocumentUri(
                            "com.android.externalstorage.documents",
                            "primary:Books"
                        )
                    )
                }
            }
        }
    ) { docUri ->
        if (docUri != null) {
            val docId = runCatching { DocumentsContract.getDocumentId(docUri) }.getOrNull()
            val canonicalPath = PrivacyExclusionMatcher.documentIdToCanonicalPath(docUri.authority, docId)
            if (canonicalPath == null) {
                showToggleToast(localizedContext.getString(R.string.toast_privacy_book_unsupported))
            } else {
                val activeBook = (bookResult as? BookQueryResult.Success)?.book
                val matchesActivePath = activeBook != null &&
                    PrivacyExclusionMatcher.normalizeCanonicalPath(activeBook.nativeAbsolutePath)
                        .equals(canonicalPath, ignoreCase = true)
                val fallbackTitle = PrivacyExclusionMatcher.extractBookTitleFromPath(canonicalPath)
                val resolvedUuid = if (matchesActivePath) activeBook.uuid else ""
                val resolvedTitle = if (matchesActivePath) {
                    activeBook.title.ifBlank { fallbackTitle }
                } else {
                    fallbackTitle
                }
                if (!syncPrefs.addHiddenBook(uuid = resolvedUuid, title = resolvedTitle, rawPath = canonicalPath)) {
                    showToggleToast(localizedContext.getString(R.string.toast_privacy_book_exists))
                } else {
                    val updatedConfig = syncPrefs.loadConfig()
                    if (selectedTab == BookCoverTab.COVER) {
                        applyImmediatePrivacyPreviewTransition(updatedConfig)
                    }
                    renderConfig = updatedConfig
                    showToggleToast(localizedContext.getString(R.string.toast_privacy_book_added))
                    syncAfterExclusionChange(updatedConfig)
                }
            }
        }
    }

    val onTogglePrivacyMode: (Boolean) -> Unit = { enabled ->
        if (!isAppEnabled) {
            showToggleToast(localizedContext.getString(R.string.toast_privacy_requires_app_on))
        } else if (enabled && storageAccessor.flavorName != "play" && !hasPermission) {
            showToggleToast(localizedContext.getString(R.string.toast_sync_permission_required))
        } else {
            val generation = ++privacySyncGeneration
            val currentBookForSync = (bookResult as? BookQueryResult.Success)?.book
            val exclusionForSync = currentBookForSync?.let {
                PrivacyExclusionMatcher.match(it, syncPrefs.loadPrivacyExclusions())
            }
            val shouldRestorePreviousOnOff = !enabled &&
                currentBookForSync != null &&
                exclusionForSync != null &&
                syncPrefs.loadPrivacyExclusions().hiddenBookBehavior == HiddenBookBehavior.KEEP_PREVIOUS_COVER &&
                syncHistory.lastSyncedBookUuid == ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID &&
                (storageAccessor.flavorName == "play" || hasPermission)
            val willSyncToDisk = enabled ||
                shouldRestorePreviousOnOff ||
                (currentBookForSync != null && hasPermission && exclusionForSync == null)
            proactiveSettingsSyncJob?.cancel()
            privacySyncJob?.cancel()
            isPrivacySyncing = willSyncToDisk
            syncPrefs.isPrivacyModeEnabled = enabled
            val updatedConfig = syncPrefs.loadConfig()
            applyImmediatePrivacyPreviewTransition(updatedConfig)
            renderConfig = updatedConfig
            privacySyncJob = coroutineScope.launch {
                try {
                    delay(250.milliseconds)
                    if (privacySyncGeneration != generation) return@launch
                    BooxOptimizationLauncher.requestTileListeningStateRefresh(baseContext)
                    if (enabled) {
                        when (
                            val outcome = screensaverPipeline.syncPrivacyCover(
                                config = updatedConfig,
                                profile = profile,
                                skipIfAlreadyInSync = false,
                                cropOffsetX = null,
                                cropOffsetY = null,
                                rotationDegrees = null,
                                triggerSource = "Manual In-App"
                            )
                        ) {
                            is PrivacySyncOutcome.Success -> {
                                if (privacySyncGeneration != generation) return@launch
                                starterCoverIsNotOwner = false
                                starterCoverError = null
                                clearNotOwnerErrorIfNeeded()
                                syncHistory = syncPrefs.loadSyncHistory()
                                fileStatus = withContext(Dispatchers.IO) {
                                    screensaverWriter.inspectExistingScreensaverFile()
                                }
                                autoSyncController.updateLastProcessedUuid(
                                    uuid = ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                                    progressSignature = null
                                )
                                showToggleToast(localizedContext.getString(R.string.toast_privacy_mode_on))
                            }
                            is PrivacySyncOutcome.Error -> {
                                if (privacySyncGeneration != generation) return@launch
                                syncPrefs.isPrivacyModeEnabled = false
                                val revertedConfig = syncPrefs.loadConfig()
                                applyImmediatePrivacyPreviewTransition(revertedConfig)
                                renderConfig = revertedConfig
                                BooxOptimizationLauncher.requestTileListeningStateRefresh(baseContext)
                                if (outcome.isNotOwnerError) {
                                    starterCoverIsNotOwner = true
                                    starterCoverError = outcome.reason
                                }
                                showToggleToast(
                                    localizedContext.getString(R.string.toast_save_failed, outcome.reason)
                                )
                            }
                        }
                    } else {
                        val book = (bookResult as? BookQueryResult.Success)?.book
                        val bookExclusion = book?.let {
                            PrivacyExclusionMatcher.match(it, updatedConfig.privacyExclusions)
                        }
                        if (book != null && bookExclusion != null) {
                            if (privacySyncGeneration != generation) return@launch
                            if (updatedConfig.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.KEEP_PREVIOUS_COVER) {
                                if (syncHistory.lastSyncedBookUuid == ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID &&
                                    (storageAccessor.flavorName == "play" || hasPermission)
                                ) {
                                    when (
                                        val outcome = screensaverPipeline.restorePreviousBookCover(
                                            config = updatedConfig,
                                            currentBook = book,
                                            triggerSource = "Manual In-App"
                                        )
                                    ) {
                                        is PreviousCoverRestoreOutcome.Success -> {
                                            if (privacySyncGeneration != generation) return@launch
                                            starterCoverIsNotOwner = false
                                            starterCoverError = null
                                            clearNotOwnerErrorIfNeeded()
                                            syncHistory = syncPrefs.loadSyncHistory()
                                            fileStatus = withContext(Dispatchers.IO) {
                                                screensaverWriter.inspectExistingScreensaverFile()
                                            }
                                            autoSyncController.updateLastProcessedUuid(
                                                uuid = outcome.snapshot.uuid,
                                                progressSignature = outcome.snapshot.progressSignature
                                            )
                                        }
                                        is PreviousCoverRestoreOutcome.Error -> {
                                            if (privacySyncGeneration != generation) return@launch
                                            if (outcome.isNotOwnerError) {
                                                starterCoverIsNotOwner = true
                                                starterCoverError = outcome.reason
                                            }
                                        }
                                        is PreviousCoverRestoreOutcome.Unavailable -> Unit
                                    }
                                }
                                showToggleToast(localizedContext.getString(R.string.toast_privacy_excluded_kept_previous))
                            } else {
                                showToggleToast(localizedContext.getString(R.string.toast_privacy_excluded_hidden))
                            }
                        } else if (book != null && hasPermission) {
                            val outcome = screensaverPipeline.syncActiveBook(
                                storageAccessor = storageAccessor,
                                book = book,
                                config = updatedConfig,
                                profile = profile,
                                skipIfAlreadyInSync = false,
                                cropOffsetX = null,
                                cropOffsetY = null,
                                rotationDegrees = null,
                                triggerSource = "Manual In-App"
                            )
                            if (privacySyncGeneration != generation) return@launch
                            lastSyncOutcome = outcome
                            syncHistory = syncPrefs.loadSyncHistory()
                            fileStatus = withContext(Dispatchers.IO) {
                                screensaverWriter.inspectExistingScreensaverFile()
                            }
                            when (outcome) {
                                is ScreensaverSyncOutcome.Success -> {
                                    starterCoverIsNotOwner = false
                                    starterCoverError = null
                                    autoSyncController.updateLastProcessedUuid(
                                        uuid = book.uuid,
                                        progressSignature = ScreensaverPipeline.computeProgressSignature(
                                            book.readingProgress,
                                            updatedConfig,
                                            effectiveLanguageCode
                                        )
                                    )
                                    showToggleToast(localizedContext.getString(R.string.toast_privacy_mode_off))
                                }
                                is ScreensaverSyncOutcome.Error -> {
                                    if (outcome.isNotOwnerError) {
                                        starterCoverIsNotOwner = true
                                        starterCoverError = outcome.reason
                                    }
                                    showToggleToast(
                                        localizedContext.getString(R.string.toast_save_failed, outcome.reason)
                                    )
                                }
                            }
                        } else {
                            if (privacySyncGeneration != generation) return@launch
                            showToggleToast(localizedContext.getString(R.string.toast_privacy_mode_off_waiting))
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } finally {
                    if (privacySyncGeneration == generation) {
                        isPrivacySyncing = false
                    }
                }
            }
        }
    }

    val onToggleAutoSync: (Boolean) -> Unit = { enable ->
        if (enable) {
            if (autoSyncController.requiresNotificationPermission &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(baseContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startAutoSyncWithToast()
            }
        } else {
            autoSyncController.stop()
            isAutoSyncEnabled = false
            showToggleToast(localizedContext.getString(R.string.toast_autosync_disabled))
        }
    }

    val onSyncNow: () -> Unit = {
        if (effectiveKeepPreviousActive) {
            showToggleToast(localizedContext.getString(R.string.toast_privacy_excluded_kept_previous))
        } else if (effectivePrivacyCoverActive) {
            val canSyncPrivacy = isAppEnabled &&
                (hasPermission || storageAccessor.flavorName == "play") &&
                !isSyncing && !isPrivacySyncing
            if (canSyncPrivacy) {
                ++privacySyncGeneration
                proactiveSettingsSyncJob?.cancel()
                privacySyncJob?.cancel()
                isPrivacySyncing = false
                isSyncing = true
                coroutineScope.launch {
                    try {
                        val useCustomWp = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
                            renderConfig.hasCustomWallpaper
                        val syncCropX: Float?
                        val syncCropY: Float?
                        val syncRotation: Int?
                        if (useCustomWp) {
                            val clampedX = cropOffsetX.coerceIn(0f, 1f)
                            val clampedY = cropOffsetY.coerceIn(0f, 1f)
                            val normRot = EinkCanvasRenderer.normalizeRotationDegrees(rotationDegrees)
                            syncPrefs.setWallpaperCropOffset(clampedX, clampedY)
                            savedWallpaperCropOffset = clampedX to clampedY
                            syncPrefs.setWallpaperRotationDegrees(normRot)
                            savedWallpaperRotation = normRot
                            syncCropX = clampedX
                            syncCropY = clampedY
                            syncRotation = normRot
                        } else {
                            syncCropX = null
                            syncCropY = null
                            syncRotation = null
                        }
                        when (
                            val outcome = screensaverPipeline.syncPrivacyCover(
                                config = renderConfig,
                                profile = profile,
                                skipIfAlreadyInSync = false,
                                cropOffsetX = syncCropX,
                                cropOffsetY = syncCropY,
                                rotationDegrees = syncRotation,
                                triggerSource = "Manual In-App"
                            )
                        ) {
                            is PrivacySyncOutcome.Success -> {
                                starterCoverIsNotOwner = false
                                starterCoverError = null
                                clearNotOwnerErrorIfNeeded()
                                syncHistory = syncPrefs.loadSyncHistory()
                                fileStatus = withContext(Dispatchers.IO) {
                                    screensaverWriter.inspectExistingScreensaverFile()
                                }
                                autoSyncController.updateLastProcessedUuid(
                                    uuid = ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                                    progressSignature = null
                                )
                                Toast.makeText(
                                    localizedContext,
                                    localizedContext.getString(R.string.toast_screensaver_saved),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            is PrivacySyncOutcome.Error -> {
                                if (outcome.isNotOwnerError) {
                                    starterCoverIsNotOwner = true
                                    starterCoverError = outcome.reason
                                }
                                Toast.makeText(
                                    localizedContext,
                                    localizedContext.getString(R.string.toast_save_failed, outcome.reason),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    } finally {
                        isSyncing = false
                    }
                }
            }
        } else {
            val book = (bookResult as? BookQueryResult.Success)?.book
            if (isAppEnabled && book != null && hasPermission && !isSyncing && !isPrivacySyncing) {
            ++privacySyncGeneration
            proactiveSettingsSyncJob?.cancel()
            privacySyncJob?.cancel()
            isPrivacySyncing = false
            isSyncing = true
            coroutineScope.launch {
                try {
                    val activeIllustration = if (cachedIllustrationKey?.startsWith("${book.uuid}|") == true) {
                        cachedIllustrationResult
                    } else {
                        null
                    }
                    val prevSidecarPath = activeIllustration?.sidecarCoverPath.orEmpty()
                    val prevSidecarMtime = activeIllustration?.sidecarFileLastModified ?: 0L
                    val prevSidecarSize = activeIllustration?.sidecarFileSize ?: 0L
                    val isCoverlessCustomWallpaper = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
                        renderConfig.hasCustomWallpaper &&
                        (activeIllustration?.isFallback == true ||
                            (!forceFallbackPreview && renderedResult?.isFallback == true))
                    val isEffectiveFallbackCustomWallpaper = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
                        renderConfig.hasCustomWallpaper &&
                        (activeBookForceFallback || isCoverlessCustomWallpaper)
                    val isForcedTypographicSync = activeBookForceFallback && !isEffectiveFallbackCustomWallpaper
                    val isTypographicFallbackPreviewOnly = !activeBookForceFallback &&
                        forceFallbackPreview &&
                        !isCustomWallpaperPreview &&
                        !isCoverlessCustomWallpaper

                    val syncCropX: Float?
                    val syncCropY: Float?
                    val syncRotation: Int?
                    when {
                        isEffectiveFallbackCustomWallpaper -> {
                            val (wpX, wpY) = if (isCustomWallpaperActive) {
                                cropOffsetX to cropOffsetY
                            } else {
                                syncPrefs.getWallpaperCropOffset()
                            }
                            val wpRot = if (isCustomWallpaperActive) {
                                rotationDegrees
                            } else {
                                syncPrefs.getWallpaperRotationDegrees()
                            }
                            syncPrefs.setWallpaperCropOffset(wpX, wpY)
                            savedWallpaperCropOffset = wpX to wpY
                            syncPrefs.setWallpaperRotationDegrees(wpRot)
                            savedWallpaperRotation = wpRot
                            syncCropX = wpX
                            syncCropY = wpY
                            syncRotation = wpRot
                        }
                        isForcedTypographicSync || isTypographicFallbackPreviewOnly -> {
                            // Do not overwrite saved Cover Art crop/rotation when syncing a typographic fallback.
                            syncCropX = null
                            syncCropY = null
                            syncRotation = null
                        }
                        isCustomWallpaperPreview -> {
                            val (bookX, bookY) = syncPrefs.getCropOffset(book.uuid)
                            syncCropX = bookX
                            syncCropY = bookY
                            syncRotation = syncPrefs.getRotationDegrees(book.uuid)
                        }
                        else -> {
                            syncPrefs.setCropOffset(book.uuid, cropOffsetX, cropOffsetY, updateDefault = true)
                            savedBookCropOffset = cropOffsetX to cropOffsetY
                            syncPrefs.setRotationDegrees(book.uuid, rotationDegrees)
                            savedBookRotation = rotationDegrees
                            syncCropX = cropOffsetX
                            syncCropY = cropOffsetY
                            syncRotation = rotationDegrees
                        }
                    }
                    val outcome = screensaverPipeline.syncActiveBook(
                        storageAccessor = storageAccessor,
                        book = book,
                        config = renderConfig,
                        profile = profile,
                        skipIfAlreadyInSync = false,
                        cropOffsetX = syncCropX,
                        cropOffsetY = syncCropY,
                        rotationDegrees = syncRotation,
                        triggerSource = "Manual In-App"
                    )
                    lastSyncOutcome = outcome
                    syncHistory = syncPrefs.loadSyncHistory()
                    fileStatus = withContext(Dispatchers.IO) {
                        screensaverWriter.inspectExistingScreensaverFile()
                    }
                    autoSyncController.updateLastProcessedUuid(
                        uuid = book.uuid,
                        progressSignature = ScreensaverPipeline.computeProgressSignature(
                            book.readingProgress,
                            renderConfig,
                            effectiveLanguageCode
                        )
                    )
                    when (outcome) {
                        is ScreensaverSyncOutcome.Success -> {
                            starterCoverIsNotOwner = false
                            starterCoverError = null
                            if (!activeBookForceFallback && (
                                syncHistory.lastSyncedSidecarPath.orEmpty() != prevSidecarPath ||
                                    syncHistory.lastSyncedSidecarLastModified != prevSidecarMtime ||
                                    syncHistory.lastSyncedSidecarSize != prevSidecarSize
                                )
                            ) {
                                cachedIllustrationKey = null
                                cachedIllustrationResult = null
                                knownCoverlessSourceKey = null
                                knownCoverlessAuthor = null
                                cachedFallbackResults.clear()
                                cachedFallbackBookKey = null
                                activeFallbackCacheKey = null
                                screensaverPipeline.clearPreviewCache()
                                previewReloadNonce++
                            }
                            Toast.makeText(
                                localizedContext,
                                localizedContext.getString(R.string.toast_screensaver_saved),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        is ScreensaverSyncOutcome.Error -> {
                            Toast.makeText(
                                localizedContext,
                                localizedContext.getString(R.string.toast_save_failed, outcome.reason),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                } finally {
                    isSyncing = false
                }
            }
        }
        }
    }

    var activeRefreshJob by remember { mutableStateOf<Job?>(null) }

    val scheduleInspectAllSources: (Map<String, BookQueryResult>) -> Unit = { preQueried ->
        activeSourceInspectJob?.cancel()
        readerSourceStatusesNeedRefresh = false
        val job = coroutineScope.launch(start = CoroutineStart.LAZY) {
            readerSourceStatuses = activeBookResolver.inspectAllSources(storageAccessor, preQueried)
        }
        activeSourceInspectJob = job
        job.start()
    }

    LaunchedEffect(Unit) {
        if (hasPermission &&
            !showOnboarding &&
            selectedTab == BookCoverTab.COVER &&
            !renderConfig.privacyModeEnabled &&
            bookResult == null &&
            renderedResult == null
        ) {
            val startup = screensaverPipeline.loadLastCachedPreviewForStartup(
                storageAccessor = storageAccessor,
                config = renderConfig,
                profile = profile
            )
            if (startup != null &&
                bookResult == null &&
                renderedResult == null &&
                !effectivePrivacyCoverActive &&
                hasPermission &&
                selectedTab == BookCoverTab.COVER &&
                !forceFallbackPreview
            ) {
                savedBookCropOffset = startup.renderedResult.cropOffsetX to startup.renderedResult.cropOffsetY
                cropOffsetX = startup.renderedResult.cropOffsetX
                cropOffsetY = startup.renderedResult.cropOffsetY
                savedBookRotation = startup.renderedResult.rotationDegrees
                rotationDegrees = startup.renderedResult.rotationDegrees
                renderedResult = startup.renderedResult
                startupCachedPreview = startup
            }
        }
    }

    LaunchedEffect(
        readerSourceStatusesNeedRefresh,
        isRefreshing,
        isRenderingPreview,
        selectedTab,
        showOnboarding
    ) {
        if (!readerSourceStatusesNeedRefresh) return@LaunchedEffect
        val needsImmediate = selectedTab == BookCoverTab.SETTINGS || showOnboarding
        val coverIdle = !isRefreshing && !isRenderingPreview
        if (needsImmediate || coverIdle) {
            scheduleInspectAllSources(lastPreQueriedBooks)
        }
    }

    val refreshData: () -> Unit = {
        activeRefreshJob?.cancel()
        isRefreshing = true
        refreshPermissionState()
        selectedLanguageCode = syncPrefs.selectedLanguageCode
        val refreshedConfig = syncPrefs.loadConfig()
        if (refreshedConfig.privacyModeEnabled != renderConfig.privacyModeEnabled) {
            applyImmediatePrivacyPreviewTransition(refreshedConfig)
        }
        renderConfig = refreshedConfig
        syncHistory = syncPrefs.loadSyncHistory()
        isAppEnabled = syncPrefs.isAppEnabled
        isAutoSyncEnabled = syncPrefs.isAutoSyncEnabled
        val canStartAutoSync = !autoSyncController.requiresNotificationPermission ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                baseContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        if (isAppEnabled && isAutoSyncEnabled && canStartAutoSync && !autoSyncController.isRunning) {
            autoSyncController.start()
        } else if (!isAppEnabled && autoSyncController.isRunning) {
            autoSyncController.pause()
        }
        isBatteryOptimizedWhitelisted = BooxOptimizationLauncher.isIgnoringBatteryOptimizations(baseContext)
        hasOpenedBooxFreeze = syncPrefs.hasOpenedBooxFreeze
        isBooxFreezeConfirmed = syncPrefs.isBooxFreezeConfirmed
        isNaviBallSyncEnabled = syncPrefs.isNaviBallQuickSyncEnabled
        isQuickTileAdded = syncPrefs.isQuickTileAdded
        isPrivacyTileAdded = syncPrefs.isPrivacyTileAdded
        isCrashReportingEnabled = syncPrefs.isCrashReportingEnabled
        val usageGranted = foregroundDetector.hasUsageAccessPermission()
        isUsageAccessGranted = usageGranted
        if (!usageGranted) {
            pendingUsageAccessAutoEnable = false
            if (syncPrefs.isUsageAccessTieBreakerEnabled) {
                syncPrefs.isUsageAccessTieBreakerEnabled = false
            }
            isUsageAccessTieBreakerEnabled = false
        } else {
            if (pendingUsageAccessAutoEnable) {
                pendingUsageAccessAutoEnable = false
                syncPrefs.isUsageAccessTieBreakerEnabled = true
            }
            isUsageAccessTieBreakerEnabled = syncPrefs.isUsageAccessTieBreakerEnabled
        }
        savedWallpaperCropOffset = syncPrefs.getWallpaperCropOffset()

        val currentHasPermission = hasPermission
        val refreshJob = coroutineScope.launch(start = CoroutineStart.LAZY) {
            try {
                val bookDeferred = async(Dispatchers.IO) {
                    if (currentHasPermission) {
                        activeBookResolver.resolveActiveBookDetailed(storageAccessor)
                    } else {
                        null
                    }
                }
                val deviceAndFileDeferred = async(Dispatchers.IO) {
                    Triple(
                        DeviceProfileResolver.resolve(baseContext),
                        screensaverWriter.inspectExistingScreensaverFile(),
                        screensaverWriter.hasPlayOwnershipConflict()
                    )
                }

                val resolution = bookDeferred.await()
                bookResult = resolution?.result

                val (resolvedProfile, inspectedFile, hasConflict) = deviceAndFileDeferred.await()
                profile = resolvedProfile
                fileStatus = inspectedFile
                if (hasConflict) {
                    starterCoverIsNotOwner = true
                    starterCoverReady = false
                    if (starterCoverError == null) {
                        starterCoverError = localizedContext.getString(R.string.error_cover_not_owner)
                    }
                } else {
                    if (starterCoverIsNotOwner) {
                        starterCoverIsNotOwner = false
                        starterCoverError = null
                    }
                    clearNotOwnerErrorIfNeeded()
                }

                val preQueried = resolution?.queriedBySourceId.orEmpty()
                lastPreQueriedBooks = preQueried
                readerSourceStatusesNeedRefresh = true
                if (selectedTab == BookCoverTab.SETTINGS ||
                    showOnboarding ||
                    resolution?.result !is BookQueryResult.Success
                ) {
                    scheduleInspectAllSources(preQueried)
                }
            } finally {
                if (activeRefreshJob === coroutineContext[Job]) {
                    isRefreshing = false
                }
            }
        }
        activeRefreshJob = refreshJob
        refreshJob.start()
    }

    LaunchedEffect(refreshSignal) {
        refreshData()
        if (openedBooxWallpaperPending && wallpaperSignalState != WallpaperSignalState.DETECTED) {
            openedBooxWallpaperPending = false
            wallpaperSignalState = WallpaperSignalState.NOT_DETECTED
        }
    }

    val externalSyncSignal by ExternalSyncStateSignal.events.collectAsState()
    var lastHandledExternalSignalSeq by remember { mutableLongStateOf(externalSyncSignal.seq) }
    LaunchedEffect(externalSyncSignal.seq) {
        if (externalSyncSignal.seq == lastHandledExternalSignalSeq) return@LaunchedEffect
        lastHandledExternalSignalSeq = externalSyncSignal.seq
        val updatedConfig = syncPrefs.loadConfig()
        val updatedHistory = syncPrefs.loadSyncHistory()
        val configChanged = updatedConfig != renderConfig
        if (configChanged) {
            proactiveSettingsSyncJob?.cancel()
            privacySyncJob?.cancel()
            applyImmediatePrivacyPreviewTransition(updatedConfig)
            renderConfig = updatedConfig
        }
        isPrivacySyncing = externalSyncSignal.isPrivacySyncing
        syncHistory = updatedHistory
        isAppEnabled = syncPrefs.isAppEnabled
        isPrivacyTileAdded = syncPrefs.isPrivacyTileAdded
        fileStatus = withContext(Dispatchers.IO) {
            screensaverWriter.inspectExistingScreensaverFile()
        }
    }

    var lastHandledLanguageCode by remember { mutableStateOf(selectedLanguageCode) }
    LaunchedEffect(selectedLanguageCode) {
        if (selectedLanguageCode == lastHandledLanguageCode) return@LaunchedEffect
        lastHandledLanguageCode = selectedLanguageCode
        permissionSummary = storageAccessor.getPermissionSummary()
        grantedBookFolders = (storageAccessor as? SafStorageAccessor)?.getGrantedFolders().orEmpty()
        profile = withContext(Dispatchers.IO) { DeviceProfileResolver.resolve(baseContext) }
        val preQueried = if (hasPermission && bookResult !is BookQueryResult.Success) {
            val resolution = activeBookResolver.resolveActiveBookDetailed(storageAccessor)
            bookResult = resolution.result
            resolution.queriedBySourceId
        } else {
            lastPreQueriedBooks
        }
        lastPreQueriedBooks = preQueried
        readerSourceStatusesNeedRefresh = false
        activeSourceInspectJob?.cancel()
        readerSourceStatuses = activeBookResolver.inspectAllSources(storageAccessor, preQueried)
    }

    val runInitialCoverCreation: (preferActiveBookOverExisting: Boolean) -> Unit = { preferActiveBookOverExisting ->
        if (!isCreatingStarterCover) {
            isCreatingStarterCover = true
            starterCoverAttempted = true
            starterCoverError = null
            starterCoverIsNotOwner = false
            val activeBookForStarter = if (hasPermission) {
                (bookResult as? BookQueryResult.Success)?.book
            } else {
                null
            }
            coroutineScope.launch {
                try {
                    val res = screensaverPipeline.ensureInitialScreensaverFile(
                        storageAccessor = storageAccessor,
                        book = activeBookForStarter,
                        config = renderConfig,
                        profile = profile,
                        preferActiveBookOverExisting = preferActiveBookOverExisting
                    )
                    val refreshedFile = withContext(Dispatchers.IO) {
                        screensaverWriter.inspectExistingScreensaverFile()
                    }
                    val refreshedHistory = syncPrefs.loadSyncHistory()
                    fileStatus = refreshedFile
                    syncHistory = refreshedHistory
                    val hasValidFile = refreshedFile.exists && refreshedFile.fileSizeBytes > 0L

                    when (res) {
                        InitialCoverResult.AlreadyExists -> {
                            starterCoverReady = hasValidFile
                            starterSyncedFromBook = hasValidFile &&
                                activeBookForStarter != null &&
                                refreshedHistory.lastSyncedTimestampMillis > 0L &&
                                refreshedHistory.lastSyncedBookUuid == activeBookForStarter.uuid
                            if (hasValidFile) {
                                clearNotOwnerErrorIfNeeded()
                            } else {
                                starterCoverError = localizedContext.getString(R.string.starter_error_create_failed)
                            }
                        }
                        InitialCoverResult.GeneratedStarter -> {
                            starterCoverReady = hasValidFile
                            starterSyncedFromBook = false
                            if (hasValidFile) {
                                clearNotOwnerErrorIfNeeded()
                            } else {
                                starterCoverError = localizedContext.getString(R.string.starter_error_create_failed)
                            }
                        }
                        is InitialCoverResult.GeneratedFromBook -> {
                            starterCoverReady = hasValidFile
                            starterSyncedFromBook = hasValidFile
                            if (hasValidFile) {
                                clearNotOwnerErrorIfNeeded()
                            } else {
                                starterCoverError = localizedContext.getString(R.string.starter_error_create_failed)
                            }
                        }
                        is InitialCoverResult.Error -> {
                            starterCoverReady = false
                            starterSyncedFromBook = false
                            starterCoverError = res.reason
                            starterCoverIsNotOwner = res.isNotOwnerError
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    starterCoverReady = false
                    starterSyncedFromBook = false
                    starterCoverError = e.message ?: localizedContext.getString(R.string.starter_error_create_failed)
                } finally {
                    isCreatingStarterCover = false
                }
            }
        }
    }

    val clearConflictingCoverLauncher = rememberLauncherForActivityResult(
        contract = object : ActivityResultContracts.OpenDocument() {
            override fun createIntent(context: Context, input: Array<String>): Intent {
                return super.createIntent(context, input).apply {
                    putExtra(
                        DocumentsContract.EXTRA_INITIAL_URI,
                        DocumentsContract.buildDocumentUri(
                            "com.android.externalstorage.documents",
                            "primary:Pictures"
                        )
                    )
                }
            }
        }
    ) { docUri ->
        if (docUri != null) {
            coroutineScope.launch {
                val pickedName = withContext(Dispatchers.IO) {
                    runCatching {
                        baseContext.contentResolver.query(
                            docUri,
                            arrayOf(OpenableColumns.DISPLAY_NAME),
                            null,
                            null,
                            null
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }
                    }.getOrNull()
                }

                if (pickedName != null && !pickedName.equals("cover.png", ignoreCase = true)) {
                    Toast.makeText(
                        localizedContext,
                        localizedContext.getString(R.string.toast_select_cover_png),
                        Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }

                val cleared = withContext(Dispatchers.IO) {
                    val deleted = runCatching {
                        DocumentsContract.deleteDocument(baseContext.contentResolver, docUri)
                    }.getOrDefault(false)
                    deleted || !screensaverWriter.hasPlayOwnershipConflict()
                }
                if (cleared) {
                    starterCoverIsNotOwner = false
                    starterCoverError = null
                    starterCoverAttempted = false
                    starterCoverReady = false
                    lastSyncOutcome = null
                    fileStatus = withContext(Dispatchers.IO) {
                        screensaverWriter.inspectExistingScreensaverFile()
                    }
                    if (showOnboarding) {
                        runInitialCoverCreation(true)
                    } else {
                        onSyncNow()
                    }
                } else {
                    Toast.makeText(
                        localizedContext,
                        localizedContext.getString(R.string.toast_could_not_remove_cover),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    var lastHandledPermission by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(hasPermission) {
        val isInitialLaunch = lastHandledPermission == null
        lastHandledPermission = hasPermission
        if (hasPermission) {
            if (starterCoverError != null) {
                starterCoverError = null
                starterCoverAttempted = false
            }
            // On cold launch or while refreshData() is already querying readers, avoid firing a duplicate query
            if (!isInitialLaunch && !isRefreshing && bookResult == null) {
                bookResult = activeBookResolver.resolveActiveBook(storageAccessor)
            }
        } else {
            bookResult = null
        }
    }

    LaunchedEffect(
        showOnboarding,
        hasPermission,
        bookResult,
        isRefreshing,
        fileStatus.exists,
        starterCoverIsNotOwner
    ) {
        if (!showOnboarding ||
            !hasPermission ||
            isRefreshing ||
            bookResult == null ||
            starterCoverIsNotOwner ||
            isCreatingStarterCover ||
            starterCoverAttempted
        ) {
            return@LaunchedEffect
        }
        val book = (bookResult as? BookQueryResult.Success)?.book
        val hasValidFile = fileStatus.exists && fileStatus.fileSizeBytes > 0L
        if (book != null) {
            if (!shouldCreateInitialOnboardingCover(
                    showOnboarding = showOnboarding,
                    hasActiveBook = true,
                    activeBookUuid = book.uuid,
                    isCreatingStarterCover = isCreatingStarterCover,
                    starterCoverReady = starterCoverReady,
                    fileExists = fileStatus.exists,
                    fileSizeBytes = fileStatus.fileSizeBytes,
                    lastSyncedBookUuid = syncHistory.lastSyncedBookUuid,
                    lastSyncedTimestamp = syncHistory.lastSyncedTimestampMillis
                )
            ) {
                if (hasValidFile) {
                    starterCoverReady = true
                    starterSyncedFromBook = syncHistory.lastSyncedTimestampMillis > 0L &&
                        syncHistory.lastSyncedBookUuid == book.uuid
                    starterCoverAttempted = true
                }
                return@LaunchedEffect
            }
            runInitialCoverCreation(true)
        } else if (!hasValidFile && !starterCoverReady) {
            runInitialCoverCreation(false)
        }
    }

    LaunchedEffect(currentUuid, refreshSignal) {
        val isBookChanged = currentUuid != lastInitializedBookUuid
        if (isBookChanged) {
            coverPageDebounceJob?.cancel()
            coverPageDebounceJob = null
            lastInitializedBookUuid = currentUuid
        }
        savedBookCropOffset = if (currentUuid != null) {
            syncPrefs.getCropOffset(currentUuid)
        } else {
            syncPrefs.getDefaultCropOffset()
        }
        savedWallpaperCropOffset = syncPrefs.getWallpaperCropOffset()
        savedBookRotation = if (currentUuid != null) {
            syncPrefs.getRotationDegrees(currentUuid)
        } else {
            0
        }
        savedWallpaperRotation = syncPrefs.getWallpaperRotationDegrees()
        val savedPage = currentUuid?.let { syncPrefs.getCoverPageIndex(it) }
        val savedForceFallback = currentBook != null &&
            currentBook.sourceId != ReaderSourceIds.READEST &&
            syncPrefs.isForceFallbackCover(currentBook.uuid)
        if (isBookChanged || coverPageDebounceJob?.isActive != true) {
            activeBookCoverPageIndex = savedPage
            appliedCoverPageIndex = savedPage
        }
        activeBookForceFallback = savedForceFallback
        if (isBookChanged && currentUuid != null) {
            forceFallbackPreview = savedForceFallback
            if (savedForceFallback) {
                startupCachedPreview = null
            }
        }
    }

    val hasActiveBookProgress = activeBook?.readingProgress != null
    val hideTypoFooter = EinkCanvasRenderer.shouldHideTypographicFooter(renderConfig, hasActiveBookProgress)
    val reserveTopTypoInset = EinkCanvasRenderer.shouldReserveTopTypographicInset(renderConfig, hasActiveBookProgress)

    LaunchedEffect(
        bookResult,
        renderConfig.scaleMode,
        renderConfig.marginColor,
        renderConfig.canvasOrientation,
        renderConfig.fallbackScaleMode,
        renderConfig.fallbackMarginColor,
        renderConfig.fallbackCanvasOrientation,
        renderConfig.fallbackMode,
        renderConfig.typographicStyle,
        renderConfig.hasCustomWallpaper,
        renderConfig.customWallpaperRevision,
        renderConfig.einkEnhancementEnabled,
        renderConfig.privacyModeEnabled,
        hideTypoFooter,
        reserveTopTypoInset,
        effectivePrivacyCoverActive,
        forceFallbackPreview,
        appliedCoverPageIndex,
        activeBookForceFallback,
        selectedLanguageCode,
        hasPermission,
        grantedBookFolders,
        profile.panelWidth,
        profile.panelHeight,
        profile.isColorEink,
        previewReloadNonce,
        selectedTab
    ) {
        if (selectedTab != BookCoverTab.COVER) return@LaunchedEffect
        val requestId = ++previewRequestId[0]
        if (effectivePrivacyCoverActive) {
            startupCachedPreview = null
            val isWpPrivacy = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
                renderConfig.hasCustomWallpaper
            val sourceKey = "PRIVACY|$isWpPrivacy|${renderConfig.fallbackMode}|${renderConfig.hasCustomWallpaper}|${renderConfig.customWallpaperRevision}"
            val isNewSource = sourceKey != lastRenderedSourceKey
            val privacyCacheKey = computePrivacyPreviewCacheKey(renderConfig)
            val cachedPrivacy = cachedPrivacyResults[privacyCacheKey]
            if (cachedPrivacy != null) {
                if (isNewSource) {
                    if (isWpPrivacy) {
                        val (wpX, wpY) = syncPrefs.getWallpaperCropOffset().also { savedWallpaperCropOffset = it }
                        val wpRot = syncPrefs.getWallpaperRotationDegrees().also { savedWallpaperRotation = it }
                        cropOffsetX = wpX
                        cropOffsetY = wpY
                        rotationDegrees = wpRot
                    } else {
                        cropOffsetX = 0.5f
                        cropOffsetY = 0.5f
                        rotationDegrees = 0
                    }
                }
                lastRenderedSourceKey = sourceKey
                activePrivacyCacheKey = privacyCacheKey
                renderedResult = cachedPrivacy
                isRenderingPreview = false
                return@LaunchedEffect
            }
            isRenderingPreview = true
            try {
                val result = screensaverPipeline.renderPrivacyForPreview(
                    config = renderConfig,
                    profile = profile,
                    cropOffsetX = if (isNewSource) null else cropOffsetX,
                    cropOffsetY = if (isNewSource) null else cropOffsetY,
                    rotationDegrees = if (isNewSource) null else rotationDegrees
                )
                if (isNewSource) {
                    cropOffsetX = result.cropOffsetX
                    cropOffsetY = result.cropOffsetY
                    rotationDegrees = result.rotationDegrees
                    if (result.sourceFormat == "CUSTOM_WALLPAPER") {
                        savedWallpaperCropOffset = result.cropOffsetX to result.cropOffsetY
                        savedWallpaperRotation = result.rotationDegrees
                    }
                }
                lastRenderedSourceKey = sourceKey
                renderedResult = result
                putPrivacyCache(privacyCacheKey, result)
                activePrivacyCacheKey = privacyCacheKey
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                lastRenderedSourceKey = null
                renderedResult = null
            } finally {
                if (previewRequestId[0] == requestId) {
                    isRenderingPreview = false
                }
            }
            return@LaunchedEffect
        }

        val book = (bookResult as? BookQueryResult.Success)?.book
        if (book == null || !hasPermission) {
            if (bookResult == null &&
                isRefreshing &&
                hasPermission &&
                !forceFallbackPreview &&
                startupCachedPreview != null
            ) {
                return@LaunchedEffect
            }
            startupCachedPreview = null
            lastRenderedSourceKey = null
            renderedResult = null
            cachedIllustrationKey = null
            cachedIllustrationResult = null
            cachedFallbackResults.clear()
            cachedFallbackBookKey = null
            activeFallbackCacheKey = null
            knownCoverlessSourceKey = null
            knownCoverlessAuthor = null
            isRenderingPreview = false
            return@LaunchedEffect
        }

        val fallbackBookKey = "${book.uuid}|${book.nativeAbsolutePath}|${book.coverImagePath.orEmpty()}|${book.lastAccessMillis}|${profile.panelWidth}x${profile.panelHeight}|$previewReloadNonce"
        val effectiveAppliedPage = appliedCoverPageIndex
        val illustratedSourceKey = "$fallbackBookKey|pg=${effectiveAppliedPage ?: -1}"
        val isKnownCoverless = knownCoverlessSourceKey == fallbackBookKey
        if (cachedFallbackBookKey != fallbackBookKey) {
            cachedFallbackResults.clear()
            activeFallbackCacheKey = null
            cachedFallbackBookKey = fallbackBookKey
        }
        val isShowingCustomWallpaper = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
            (forceFallbackPreview || isKnownCoverless)
        val sourceKey = "${book.uuid}|$forceFallbackPreview|$isShowingCustomWallpaper|${renderConfig.fallbackMode}|${renderConfig.hasCustomWallpaper}|${renderConfig.customWallpaperRevision}"
        val isNewSource = sourceKey != lastRenderedSourceKey

        val coverlessIllustrationKey = "$fallbackBookKey|${renderConfig.fallbackMode}|${renderConfig.typographicStyle}|${renderConfig.fallbackMarginColor}|${renderConfig.fallbackCanvasOrientation}|${renderConfig.hasCustomWallpaper}|${renderConfig.customWallpaperRevision}|$selectedLanguageCode|$hideTypoFooter|$reserveTopTypoInset"
        val effectiveKnownAuthor = if (isKnownCoverless) {
            knownCoverlessAuthor
        } else {
            cachedIllustrationResult
                ?.takeIf { cachedIllustrationKey?.startsWith("${book.uuid}|") == true }
                ?.extractedAuthor
        }
        val buildFallbackCacheKey: (String?) -> String = { author ->
            if (renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER && renderConfig.hasCustomWallpaper) {
                "$fallbackBookKey|CUSTOM_WALLPAPER|${renderConfig.customWallpaperRevision}"
            } else {
                buildTypographicFallbackCacheKey(
                    fallbackBookKey,
                    book.title,
                    author,
                    renderConfig,
                    book.readingProgress != null,
                    selectedLanguageCode
                )
            }
        }
        val fallbackCacheKey = buildFallbackCacheKey(effectiveKnownAuthor)

        if (forceFallbackPreview || isKnownCoverless) {
            val cachedFallback = cachedFallbackResults[fallbackCacheKey]
            if (cachedFallback != null) {
                if (isNewSource) {
                    val useWallpaperCrop = cachedFallback.sourceFormat == "CUSTOM_WALLPAPER"
                    val (savedX, savedY) = if (useWallpaperCrop) {
                        syncPrefs.getWallpaperCropOffset().also { savedWallpaperCropOffset = it }
                    } else {
                        syncPrefs.getCropOffset(book.uuid).also { savedBookCropOffset = it }
                    }
                    val savedRot = if (useWallpaperCrop) {
                        syncPrefs.getWallpaperRotationDegrees().also { savedWallpaperRotation = it }
                    } else {
                        0
                    }
                    cropOffsetX = savedX
                    cropOffsetY = savedY
                    rotationDegrees = savedRot
                }
                lastRenderedSourceKey = sourceKey
                activeFallbackCacheKey = fallbackCacheKey
                if (!forceFallbackPreview && cachedFallback.accessDeniedPath == null) {
                    cachedIllustrationKey = coverlessIllustrationKey
                    cachedIllustrationResult = cachedFallback
                }
                renderedResult = cachedFallback
                isRenderingPreview = false
                return@LaunchedEffect
            }
        } else {
            val cachedIllustration = cachedIllustrationResult
            if (cachedIllustration != null &&
                cachedIllustration.accessDeniedPath == null &&
                !cachedIllustration.isFallback &&
                cachedIllustrationKey == illustratedSourceKey
            ) {
                if (isNewSource) {
                    val (savedX, savedY) = syncPrefs.getCropOffset(book.uuid).also { savedBookCropOffset = it }
                    val savedRot = syncPrefs.getRotationDegrees(book.uuid).also { savedBookRotation = it }
                    cropOffsetX = savedX
                    cropOffsetY = savedY
                    rotationDegrees = savedRot
                }
                lastRenderedSourceKey = sourceKey
                activeFallbackCacheKey = null
                renderedResult = cachedIllustration
                isRenderingPreview = false
                return@LaunchedEffect
            }
        }

        val shouldForceFallback = forceFallbackPreview || isKnownCoverless
        val pendingStartup = startupCachedPreview
        if (pendingStartup != null) {
            startupCachedPreview = null
            if (!shouldForceFallback && !activeBookForceFallback) {
                val promoted = screensaverPipeline.promoteStartupPreviewIfValid(
                    storageAccessor = storageAccessor,
                    book = book,
                    config = renderConfig,
                    profile = profile,
                    startupPreview = pendingStartup,
                    cropOffsetX = if (isNewSource) null else cropOffsetX,
                    cropOffsetY = if (isNewSource) null else cropOffsetY,
                    rotationDegrees = if (isNewSource) null else rotationDegrees
                )
                if (promoted != null) {
                    if (isNewSource) {
                        cropOffsetX = promoted.cropOffsetX
                        cropOffsetY = promoted.cropOffsetY
                        rotationDegrees = promoted.rotationDegrees
                        savedBookCropOffset = promoted.cropOffsetX to promoted.cropOffsetY
                        savedBookRotation = promoted.rotationDegrees
                    }
                    lastRenderedSourceKey = sourceKey
                    activeFallbackCacheKey = null
                    cachedIllustrationKey = illustratedSourceKey
                    cachedIllustrationResult = promoted
                    renderedResult = promoted
                    isRenderingPreview = false
                    return@LaunchedEffect
                }
            }
        }
        isRenderingPreview = true
        try {
            val result = screensaverPipeline.renderForPreview(
                storageAccessor = storageAccessor,
                book = book,
                config = renderConfig,
                profile = profile,
                forceFallback = shouldForceFallback,
                cropOffsetX = if (isNewSource) null else cropOffsetX,
                cropOffsetY = if (isNewSource) null else cropOffsetY,
                rotationDegrees = if (isNewSource) null else rotationDegrees,
                knownFallbackAuthor = if (shouldForceFallback) effectiveKnownAuthor else null,
                coverPageIndex = if (shouldForceFallback) null else effectiveAppliedPage
            )
            // Update crop offset, rotation, and rendered image together in the same frame so the
            // old image never visibly shifts before the new image appears.
            if (isNewSource) {
                cropOffsetX = result.cropOffsetX
                cropOffsetY = result.cropOffsetY
                rotationDegrees = result.rotationDegrees
                if (result.isFallback && renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER) {
                    savedWallpaperCropOffset = result.cropOffsetX to result.cropOffsetY
                    savedWallpaperRotation = result.rotationDegrees
                } else if (!forceFallbackPreview) {
                    savedBookCropOffset = result.cropOffsetX to result.cropOffsetY
                    savedBookRotation = result.rotationDegrees
                }
            }
            lastRenderedSourceKey = sourceKey
            renderedResult = result
            if (shouldForceFallback) {
                val resolvedKey = buildFallbackCacheKey(effectiveKnownAuthor ?: result.extractedAuthor)
                putFallbackCache(resolvedKey, result)
                activeFallbackCacheKey = resolvedKey
                if (!forceFallbackPreview && result.accessDeniedPath == null) {
                    cachedIllustrationKey = coverlessIllustrationKey
                    cachedIllustrationResult = result
                }
            } else if (result.accessDeniedPath == null) {
                if (result.isFallback) {
                    knownCoverlessSourceKey = fallbackBookKey
                    knownCoverlessAuthor = result.extractedAuthor
                    val resolvedKey = buildFallbackCacheKey(result.extractedAuthor)
                    putFallbackCache(resolvedKey, result)
                    activeFallbackCacheKey = resolvedKey
                    cachedIllustrationKey = coverlessIllustrationKey
                    cachedIllustrationResult = result
                } else {
                    if (knownCoverlessSourceKey == fallbackBookKey) {
                        knownCoverlessSourceKey = null
                        knownCoverlessAuthor = null
                    }
                    activeFallbackCacheKey = null
                    var resolvedIllustrationKey = illustratedSourceKey
                    if (coverPageDebounceJob?.isActive != true &&
                        effectiveAppliedPage != null &&
                        result.coverPageIndex != effectiveAppliedPage
                    ) {
                        val settledPage = if (result.coverPageIndex == result.autoDefaultCoverPageIndex) {
                            null
                        } else {
                            result.coverPageIndex
                        }
                        syncPrefs.setCoverPageIndex(book.uuid, settledPage)
                        activeBookCoverPageIndex = settledPage
                        appliedCoverPageIndex = settledPage
                        resolvedIllustrationKey = "$fallbackBookKey|pg=${settledPage ?: -1}"
                    }
                    cachedIllustrationKey = resolvedIllustrationKey
                    cachedIllustrationResult = result
                }
            } else {
                if (knownCoverlessSourceKey == fallbackBookKey) {
                    knownCoverlessSourceKey = null
                    knownCoverlessAuthor = null
                }
                activeFallbackCacheKey = null
                cachedIllustrationKey = null
                cachedIllustrationResult = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            lastRenderedSourceKey = null
            renderedResult = null
        } finally {
            if (previewRequestId[0] == requestId) {
                isRenderingPreview = false
            }
        }
    }

    val activeProgressSignature = activeBook?.let {
        ScreensaverPipeline.computeProgressSignature(it.readingProgress, renderConfig, effectiveLanguageCode)
    } ?: ""
    val activeBookIllustrationResult = if (activeBook != null && cachedIllustrationKey?.startsWith("${activeBook.uuid}|") == true) {
        cachedIllustrationResult
    } else {
        null
    }
    val syncMetaResult = if (forceFallbackPreview) {
        activeBookIllustrationResult ?: renderedResult
    } else {
        renderedResult
    }
    val isCoverlessCustomWallpaperSync = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
        renderConfig.hasCustomWallpaper &&
        (activeBookIllustrationResult?.isFallback == true ||
            (!forceFallbackPreview && renderedResult?.isFallback == true))
    val isEffectiveFallbackCustomWallpaperSync = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
        renderConfig.hasCustomWallpaper &&
        (activeBookForceFallback || isCoverlessCustomWallpaperSync)
    val targetSyncedCacheKey = remember(
        activeBook,
        syncMetaResult?.sourceFileLastModified,
        syncMetaResult?.sourceFileSize,
        syncMetaResult?.sidecarCoverPath,
        syncMetaResult?.sidecarFileLastModified,
        syncMetaResult?.sidecarFileSize,
        renderConfig,
        currentWallpaperModified,
        profile.panelWidth,
        profile.panelHeight,
        profile.isColorEink,
        activeProgressSignature,
        isCoverlessCustomWallpaperSync,
        isEffectiveFallbackCustomWallpaperSync,
        activeBookForceFallback,
        activeBookCoverPageIndex,
        isCustomWallpaperActive,
        isCustomWallpaperPreview,
        activeBookExclusion,
        effectivePrivacyCoverActive,
        cropOffsetX,
        cropOffsetY,
        savedBookCropOffset,
        savedWallpaperCropOffset,
        rotationDegrees,
        savedBookRotation,
        savedWallpaperRotation,
        selectedLanguageCode
    ) {
        if (effectivePrivacyCoverActive) {
            val useWallpaperLive = renderedResult?.sourceFormat == "CUSTOM_WALLPAPER"
            ScreensaverPipeline.computePrivacyCacheKey(
                config = renderConfig,
                customWallpaperModified = currentWallpaperModified,
                profile = profile,
                cropOffsetX = if (useWallpaperLive) cropOffsetX else 0.5f,
                cropOffsetY = if (useWallpaperLive) cropOffsetY else 0.5f,
                rotationDegrees = if (useWallpaperLive) rotationDegrees else 0
            )
        } else if (syncMetaResult != null && activeBook != null) {
            if (activeBookForceFallback) {
                val (targetCropX, targetCropY) = if (isEffectiveFallbackCustomWallpaperSync) {
                    if (isCustomWallpaperActive) cropOffsetX to cropOffsetY else savedWallpaperCropOffset
                } else {
                    0.5f to 0.5f
                }
                val targetRotation = if (isEffectiveFallbackCustomWallpaperSync) {
                    if (isCustomWallpaperActive) rotationDegrees else savedWallpaperRotation
                } else {
                    0
                }
                ScreensaverPipeline.computeCacheKey(
                    book = activeBook,
                    fileLastModified = syncMetaResult.sourceFileLastModified,
                    fileSize = syncMetaResult.sourceFileSize,
                    config = renderConfig,
                    customWallpaperModified = currentWallpaperModified,
                    profile = profile,
                    forceFallback = true,
                    cropOffsetX = targetCropX.coerceIn(0f, 1f),
                    cropOffsetY = targetCropY.coerceIn(0f, 1f),
                    progressSignature = activeProgressSignature,
                    rotationDegrees = targetRotation,
                    sidecarCoverPath = "",
                    sidecarLastModified = 0L,
                    sidecarSize = 0L,
                    coverPageIndex = null
                )
            } else {
                val (targetCropX, targetCropY) = when {
                    isCoverlessCustomWallpaperSync -> {
                        if (isCustomWallpaperActive) cropOffsetX to cropOffsetY else savedWallpaperCropOffset
                    }
                    isCustomWallpaperPreview -> savedBookCropOffset
                    else -> cropOffsetX to cropOffsetY
                }
                val targetRotation = when {
                    isCoverlessCustomWallpaperSync -> {
                        if (isCustomWallpaperActive) rotationDegrees else savedWallpaperRotation
                    }
                    isCustomWallpaperPreview -> savedBookRotation
                    else -> rotationDegrees
                }
                ScreensaverPipeline.computeCacheKey(
                    book = activeBook,
                    fileLastModified = syncMetaResult.sourceFileLastModified,
                    fileSize = syncMetaResult.sourceFileSize,
                    config = renderConfig,
                    customWallpaperModified = currentWallpaperModified,
                    profile = profile,
                    forceFallback = false,
                    cropOffsetX = targetCropX.coerceIn(0f, 1f),
                    cropOffsetY = targetCropY.coerceIn(0f, 1f),
                    progressSignature = activeProgressSignature,
                    rotationDegrees = targetRotation,
                    sidecarCoverPath = syncMetaResult.sidecarCoverPath,
                    sidecarLastModified = syncMetaResult.sidecarFileLastModified,
                    sidecarSize = syncMetaResult.sidecarFileSize,
                    coverPageIndex = activeBookCoverPageIndex
                )
            }
        } else {
            null
        }
    }
    val computedIsInSync = targetSyncedCacheKey != null &&
        targetSyncedCacheKey == syncHistory.lastSyncedCacheKey &&
        fileStatus.exists &&
        fileStatus.fileSizeBytes > 0L

    val rawMissingPath = renderedResult?.accessDeniedPath
        ?: (lastSyncOutcome as? ScreensaverSyncOutcome.Error)?.takeIf { it.isPermissionError }?.missingPath
    val missingBookFolderPath = rawMissingPath
        ?.takeIf { !storageAccessor.isPathCoveredByGrant(it) }
        ?.let { path -> File(path).parent?.takeIf { it.isNotBlank() } ?: path }

    val uiState = BookCoverUiState(
        isAppEnabled = isAppEnabled,
        profile = profile,
        hasPermission = hasPermission,
        permissionSummary = permissionSummary,
        storageFlavor = storageAccessor.flavorName,
        bookResult = bookResult,
        isRefreshing = isRefreshing,
        renderConfig = renderConfig,
        forceFallbackPreview = forceFallbackPreview,
        isActiveBookCoverless = isActiveBookCoverless,
        renderedResult = renderedResult,
        isRenderingPreview = isRenderingPreview,
        cropOffsetX = cropOffsetX,
        cropOffsetY = cropOffsetY,
        rotationDegrees = rotationDegrees,
        customWallpaperThumbnail = customWallpaperThumbnail,
        customWallpaperDimensions = customWallpaperDimensions,
        customWallpaperSizeKb = customWallpaperSizeKb,
        syncHistory = syncHistory,
        fileExists = fileStatus.exists,
        fileSizeBytes = fileStatus.fileSizeBytes,
        isInSync = computedIsInSync,
        isSyncing = isSyncing || isPrivacySyncing,
        isNotOwnerConflict = (lastSyncOutcome as? ScreensaverSyncOutcome.Error)?.isNotOwnerError == true ||
                starterCoverIsNotOwner,
        isAutoSyncEnabled = isAutoSyncEnabled,
        isBatteryOptimizedWhitelisted = isBatteryOptimizedWhitelisted,
        hasOpenedBooxFreeze = hasOpenedBooxFreeze,
        isBooxFreezeConfirmed = isBooxFreezeConfirmed,
        isNaviBallSyncEnabled = isNaviBallSyncEnabled,
        isQuickTileAdded = isQuickTileAdded,
        isPrivacyTileAdded = isPrivacyTileAdded,
        sideButtonAction = sideButtonAction,
        grantedBookFolders = grantedBookFolders,
        selectedLanguageCode = selectedLanguageCode,
        appUiScale = appUiScale,
        updateCheckState = updateCheckState,
        isCrashReportingSupported = CrashReporter.isSupported,
        isCrashReportingEnabled = isCrashReportingEnabled,
        readerSourceStatuses = readerSourceStatuses,
        missingBookFolderPath = missingBookFolderPath,
        isUsageAccessSupported = foregroundDetector.isSupportedOnFlavor,
        isUsageAccessGranted = isUsageAccessGranted,
        isUsageAccessTieBreakerEnabled = isUsageAccessTieBreakerEnabled,
        activeBookExclusion = activeBookExclusion,
        hideReadingBannerInPrivacyMode = hideReadingBannerInPrivacyMode,
        prunedHiddenBookTitles = prunedHiddenBookTitles,
        hiddenBooksSortOrder = hiddenBooksSortOrder,
        excludedFoldersSortOrder = excludedFoldersSortOrder,
        activeBookCoverPageIndex = activeBookCoverPageIndex,
        isActiveBookForceFallback = activeBookForceFallback
    )

    val updateRenderedTransform: (Float, Float, Int) -> Unit = { nextCropX, nextCropY, nextRotation ->
        val currentRendered = renderedResult
        if (renderConfig.privacyModeEnabled && currentRendered != null) {
            val updated = currentRendered.copy(
                cropOffsetX = nextCropX,
                cropOffsetY = nextCropY,
                rotationDegrees = nextRotation,
                cacheKey = ScreensaverPipeline.computePrivacyCacheKey(
                    config = renderConfig,
                    customWallpaperModified = currentWallpaperModified,
                    profile = profile,
                    cropOffsetX = nextCropX,
                    cropOffsetY = nextCropY,
                    rotationDegrees = nextRotation
                )
            )
            renderedResult = updated
            activePrivacyCacheKey?.let { putPrivacyCache(it, updated) }
        } else {
            val book = (bookResult as? BookQueryResult.Success)?.book
            if (currentRendered != null && book != null) {
                val updated = currentRendered.copy(
                    cropOffsetX = nextCropX,
                    cropOffsetY = nextCropY,
                    rotationDegrees = nextRotation,
                    cacheKey = ScreensaverPipeline.computeCacheKey(
                        book = book,
                        fileLastModified = currentRendered.sourceFileLastModified,
                        fileSize = currentRendered.sourceFileSize,
                        config = renderConfig,
                        customWallpaperModified = currentWallpaperModified,
                        profile = profile,
                        forceFallback = forceFallbackPreview,
                        cropOffsetX = nextCropX,
                        cropOffsetY = nextCropY,
                        progressSignature = ScreensaverPipeline.computeProgressSignature(
                            book.readingProgress,
                            renderConfig,
                            effectiveLanguageCode
                        ),
                        rotationDegrees = nextRotation,
                        sidecarCoverPath = currentRendered.sidecarCoverPath,
                        sidecarLastModified = currentRendered.sidecarFileLastModified,
                        sidecarSize = currentRendered.sidecarFileSize,
                        coverPageIndex = if (forceFallbackPreview) null else appliedCoverPageIndex
                    )
                )
                renderedResult = updated
                if (forceFallbackPreview || isActiveBookCoverless) {
                    activeFallbackCacheKey?.let { putFallbackCache(it, updated) }
                }
                if (!forceFallbackPreview) {
                    cachedIllustrationResult = updated
                }
            }
        }
    }

    val syncActiveBookForOverrideChange: (Boolean, Boolean) -> Unit = { nextEnabled, switchToCoverArtOnEnableFalse ->
        val targetBook = (bookResult as? BookQueryResult.Success)?.book
        if (!isAppEnabled) {
            showToggleToast(localizedContext.getString(R.string.toast_book_fallback_requires_power))
        } else if (targetBook != null &&
            targetBook.sourceId != ReaderSourceIds.READEST &&
            !effectivePrivacyCoverActive &&
            !effectiveKeepPreviousActive &&
            hasPermission
        ) {
            val previousEnabled = activeBookForceFallback
            val previousPreview = forceFallbackPreview
            syncPrefs.setForceFallbackCover(targetBook.uuid, nextEnabled)
            activeBookForceFallback = nextEnabled
            if (!nextEnabled && switchToCoverArtOnEnableFalse) {
                forceFallbackPreview = false
            }
            val generation = ++privacySyncGeneration
            proactiveSettingsSyncJob?.cancel()
            privacySyncJob?.cancel()
            isPrivacySyncing = false
            isSyncing = true
            proactiveSettingsSyncJob = coroutineScope.launch {
                try {
                    val outcome = screensaverPipeline.syncActiveBook(
                        storageAccessor = storageAccessor,
                        book = targetBook,
                        config = renderConfig,
                        profile = profile,
                        skipIfAlreadyInSync = false,
                        cropOffsetX = null,
                        cropOffsetY = null,
                        rotationDegrees = null,
                        triggerSource = "Manual Cover Override"
                    )
                    if (privacySyncGeneration != generation) return@launch
                    when (outcome) {
                        is ScreensaverSyncOutcome.Success -> {
                            lastSyncOutcome = outcome
                            starterCoverIsNotOwner = false
                            starterCoverError = null
                            syncHistory = syncPrefs.loadSyncHistory()
                            fileStatus = withContext(Dispatchers.IO) {
                                screensaverWriter.inspectExistingScreensaverFile()
                            }
                            autoSyncController.updateLastProcessedUuid(
                                uuid = targetBook.uuid,
                                progressSignature = ScreensaverPipeline.computeProgressSignature(
                                    targetBook.readingProgress,
                                    renderConfig,
                                    effectiveLanguageCode
                                )
                            )
                            showToggleToast(
                                localizedContext.getString(
                                    if (nextEnabled) R.string.toast_book_fallback_on
                                    else R.string.toast_book_fallback_off
                                )
                            )
                        }
                        is ScreensaverSyncOutcome.Error -> {
                            syncPrefs.setForceFallbackCover(targetBook.uuid, previousEnabled)
                            if (currentUuid == targetBook.uuid) {
                                activeBookForceFallback = previousEnabled
                                forceFallbackPreview = previousPreview
                            }
                            lastSyncOutcome = outcome
                            if (outcome.isNotOwnerError) {
                                starterCoverIsNotOwner = true
                                starterCoverError = outcome.reason
                            }
                            showToggleToast(
                                localizedContext.getString(R.string.toast_save_failed, outcome.reason)
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (privacySyncGeneration == generation) {
                        syncPrefs.setForceFallbackCover(targetBook.uuid, previousEnabled)
                        if (currentUuid == targetBook.uuid) {
                            activeBookForceFallback = previousEnabled
                            forceFallbackPreview = previousPreview
                        }
                        showToggleToast(
                            localizedContext.getString(R.string.toast_save_failed, e.message.orEmpty())
                        )
                    }
                } finally {
                    if (privacySyncGeneration == generation) {
                        isSyncing = false
                    }
                }
            }
        }
    }

    val rawCallbacks = BookCoverCallbacks(
        onRefresh = {
            cachedIllustrationKey = null
            cachedIllustrationResult = null
            cachedFallbackResults.clear()
            cachedFallbackBookKey = null
            activeFallbackCacheKey = null
            cachedPrivacyResults.clear()
            activePrivacyCacheKey = null
            knownCoverlessSourceKey = null
            knownCoverlessAuthor = null
            screensaverPipeline.clearPreviewCache()
            previewReloadNonce++
            refreshData()
        },
        onRequestStoragePermission = {
            if (storageAccessor.flavorName == "play") {
                val initialBooksUri = DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:Books"
                )
                safTreeLauncher.launch(initialBooksUri)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                onRequestGithubPermissions()
            } else {
                legacyPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    )
                )
            }
        },
        onToggleFallbackPreview = { forceFallbackPreview = it },
        onCropOffsetChange = { x, y ->
            cropOffsetX = x
            cropOffsetY = y
        },
        onCropOffsetCommit = { x, y ->
            val clampedX = x.coerceIn(0f, 1f)
            val clampedY = y.coerceIn(0f, 1f)
            if (isCustomWallpaperActive) {
                syncPrefs.setWallpaperCropOffset(clampedX, clampedY)
                savedWallpaperCropOffset = clampedX to clampedY
            } else if (currentUuid != null) {
                syncPrefs.setCropOffset(currentUuid, clampedX, clampedY, updateDefault = true)
                savedBookCropOffset = clampedX to clampedY
            } else {
                syncPrefs.setDefaultCropOffset(clampedX, clampedY)
                savedBookCropOffset = clampedX to clampedY
            }
            updateRenderedTransform(clampedX, clampedY, rotationDegrees)
        },
        onRotateCover = { deltaDegrees ->
            val nextRotation = EinkCanvasRenderer.normalizeRotationDegrees(rotationDegrees + deltaDegrees)
            rotationDegrees = nextRotation
            if (isCustomWallpaperActive) {
                syncPrefs.setWallpaperRotationDegrees(nextRotation)
                savedWallpaperRotation = nextRotation
            } else if (currentUuid != null) {
                syncPrefs.setRotationDegrees(currentUuid, nextRotation)
                savedBookRotation = nextRotation
            }
            updateRenderedTransform(cropOffsetX.coerceIn(0f, 1f), cropOffsetY.coerceIn(0f, 1f), nextRotation)
        },
        onScaleModeChange = { mode, isFallback ->
            if (isFallback) {
                syncPrefs.setFallbackScaleMode(mode)
            } else {
                syncPrefs.setScaleMode(mode)
            }
            renderConfig = syncPrefs.loadConfig()
        },
        onMarginColorChange = { color, isFallback ->
            if (isFallback) {
                syncPrefs.setFallbackMarginColor(color)
            } else {
                syncPrefs.setMarginColor(color)
            }
            renderConfig = syncPrefs.loadConfig()
        },
        onCanvasOrientationChange = { orientation, isFallback ->
            if (isFallback) {
                syncPrefs.setFallbackCanvasOrientation(orientation)
            } else {
                syncPrefs.setCanvasOrientation(orientation)
            }
            renderConfig = syncPrefs.loadConfig()
        },
        onToggleEinkEnhancement = { enabled ->
            syncPrefs.isEinkEnhancementEnabled = enabled
            val updatedConfig = syncPrefs.loadConfig()
            renderConfig = updatedConfig
            val activeBook = (bookResult as? BookQueryResult.Success)?.book
            val isCustomWallpaperFallback = updatedConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
                renderedResult?.isFallback == true
            if (isAppEnabled &&
                isAutoSyncEnabled &&
                !updatedConfig.privacyModeEnabled &&
                !activeBookForceFallback &&
                activeBook != null &&
                PrivacyExclusionMatcher.match(activeBook, updatedConfig.privacyExclusions) == null &&
                hasPermission &&
                !isCustomWallpaperFallback
            ) {
                proactiveSettingsSyncJob?.cancel()
                proactiveSettingsSyncJob = coroutineScope.launch {
                    try {
                        val (syncCropX, syncCropY) = syncPrefs.getCropOffset(activeBook.uuid)
                        val syncRotation = syncPrefs.getRotationDegrees(activeBook.uuid)
                        val outcome = screensaverPipeline.syncActiveBook(
                            storageAccessor = storageAccessor,
                            book = activeBook,
                            config = updatedConfig,
                            profile = profile,
                            skipIfAlreadyInSync = false,
                            cropOffsetX = syncCropX,
                            cropOffsetY = syncCropY,
                            rotationDegrees = syncRotation,
                            triggerSource = "Settings Update"
                        )
                        if (outcome is ScreensaverSyncOutcome.Success) {
                            syncHistory = syncPrefs.loadSyncHistory()
                            fileStatus = withContext(Dispatchers.IO) {
                                screensaverWriter.inspectExistingScreensaverFile()
                            }
                            autoSyncController.updateLastProcessedUuid(
                                uuid = activeBook.uuid,
                                progressSignature = ScreensaverPipeline.computeProgressSignature(
                                    activeBook.readingProgress,
                                    updatedConfig,
                                    effectiveLanguageCode
                                )
                            )
                        }
                    } catch (_: CancellationException) {
                        // Superseded by a newer toggle
                    } catch (_: Exception) {
                        // Best-effort proactive sync; next sleep or manual sync will still catch up
                    }
                }
            }
        },
        onFallbackModeChange = { mode ->
            syncPrefs.setFallbackMode(mode)
            renderConfig = syncPrefs.loadConfig()
            if (!effectivePrivacyCoverActive &&
                !forceFallbackPreview &&
                !isActiveBookCoverless &&
                renderedResult?.isFallback != true &&
                mode == FallbackMode.CUSTOM_WALLPAPER &&
                !renderConfig.hasCustomWallpaper
            ) {
                forceFallbackPreview = true
            }
        },
        onTypographicStyleChange = { style ->
            syncPrefs.setTypographicStyle(style)
            renderConfig = syncPrefs.loadConfig()
        },
        onToggleProgressOverlay = { enabled ->
            syncPrefs.setShowProgressOverlay(enabled)
            renderConfig = syncPrefs.loadConfig()
        },
        onProgressStyleChange = { style ->
            syncPrefs.setProgressOverlayStyle(style)
            renderConfig = syncPrefs.loadConfig()
        },
        onProgressFormatChange = { format ->
            syncPrefs.setProgressFormat(format)
            renderConfig = syncPrefs.loadConfig()
        },
        onProgressPositionChange = { style, position ->
            syncPrefs.setProgressOverlayPosition(style, position)
            renderConfig = syncPrefs.loadConfig()
        },
        onPickWallpaper = { wallpaperPickerLauncher.launch(arrayOf("image/*")) },
        onRemoveWallpaper = {
            syncPrefs.removeCustomWallpaper()
            renderConfig = syncPrefs.loadConfig()
        },
        onSyncNow = onSyncNow,
        onClearConflictingCover = {
            clearConflictingCoverLauncher.launch(arrayOf("image/png", "image/*"))
        },
        onToggleAppEnabled = onToggleAppEnabled,
        onToggleAutoSync = onToggleAutoSync,
        onToggleCrashReporting = { enable ->
            syncPrefs.isCrashReportingEnabled = enable
            isCrashReportingEnabled = enable
            CrashReporter.syncEnabledState(baseContext, enable)
            autoSyncController.syncCrashReportingState(enable)
            showToggleToast(
                localizedContext.getString(
                    if (enable) R.string.toast_crash_reporting_enabled
                    else R.string.toast_crash_reporting_disabled
                )
            )
        },
        onAddQuickTile = {
            BooxOptimizationLauncher.requestAddQuickSettingsTile(localizedContext) { success, msg ->
                if (success) {
                    isQuickTileAdded = true
                    syncPrefs.isQuickTileAdded = true
                }
                Toast.makeText(localizedContext, msg, Toast.LENGTH_LONG).show()
            }
        },
        onAddPrivacyQuickTile = {
            BooxOptimizationLauncher.requestAddPrivacyQuickSettingsTile(localizedContext) { success, msg ->
                if (success) {
                    isPrivacyTileAdded = true
                    syncPrefs.isPrivacyTileAdded = true
                }
                Toast.makeText(localizedContext, msg, Toast.LENGTH_LONG).show()
            }
        },
        onTogglePrivacyMode = onTogglePrivacyMode,
        onToggleHideReadingBannerInPrivacyMode = { enabled ->
            syncPrefs.hideReadingBannerInPrivacyMode = enabled
            hideReadingBannerInPrivacyMode = enabled
        },
        onHiddenBookBehaviorChange = { behavior ->
            if (renderConfig.privacyExclusions.hiddenBookBehavior != behavior) {
                syncPrefs.setHiddenBookBehavior(behavior)
                val updatedConfig = syncPrefs.loadConfig()
                if (selectedTab == BookCoverTab.COVER) {
                    applyImmediatePrivacyPreviewTransition(updatedConfig)
                }
                renderConfig = updatedConfig
                syncAfterExclusionChange(updatedConfig)
            }
        },
        onToggleIgnoredFormat = { group ->
            val currentlyIgnored = group in renderConfig.privacyExclusions.ignoredFormats
            syncPrefs.setIgnoredFormatEnabled(group, !currentlyIgnored)
            val updatedConfig = syncPrefs.loadConfig()
            if (selectedTab == BookCoverTab.COVER) {
                applyImmediatePrivacyPreviewTransition(updatedConfig)
            }
            renderConfig = updatedConfig
            syncAfterExclusionChange(updatedConfig)
        },
        onPickIgnoredFolder = {
            val initialUri = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:Books"
            )
            ignoredFolderPickerLauncher.launch(initialUri)
        },
        onAddIgnoredFolder = { path ->
            if (!syncPrefs.addIgnoredFolder(path)) {
                showToggleToast(localizedContext.getString(R.string.toast_privacy_folder_exists))
            } else {
                val updatedConfig = syncPrefs.loadConfig()
                if (selectedTab == BookCoverTab.COVER) {
                    applyImmediatePrivacyPreviewTransition(updatedConfig)
                }
                renderConfig = updatedConfig
                showToggleToast(localizedContext.getString(R.string.toast_privacy_folder_added))
                syncAfterExclusionChange(updatedConfig)
            }
        },
        onRemoveIgnoredFolder = { path ->
            syncPrefs.removeIgnoredFolder(path)
            val updatedConfig = syncPrefs.loadConfig()
            if (selectedTab == BookCoverTab.COVER) {
                applyImmediatePrivacyPreviewTransition(updatedConfig)
            }
            renderConfig = updatedConfig
            syncAfterExclusionChange(updatedConfig)
        },
        onRemoveAllIgnoredFolders = {
            val removed = syncPrefs.clearIgnoredFolders()
            if (removed > 0) {
                val updatedConfig = syncPrefs.loadConfig()
                if (selectedTab == BookCoverTab.COVER) {
                    applyImmediatePrivacyPreviewTransition(updatedConfig)
                }
                renderConfig = updatedConfig
                syncAfterExclusionChange(updatedConfig)
            }
        },
        onExcludedFoldersSortOrderChange = { order ->
            syncPrefs.excludedFoldersSortOrder = order
            excludedFoldersSortOrder = order
        },
        onPickHiddenBook = {
            hiddenBookPickerLauncher.launch(arrayOf("*/*"))
        },
        onHideBook = { uuid, title, path ->
            syncPrefs.addHiddenBook(uuid = uuid, title = title, rawPath = path)
            val updatedConfig = syncPrefs.loadConfig()
            if (selectedTab == BookCoverTab.COVER) {
                applyImmediatePrivacyPreviewTransition(updatedConfig)
            }
            renderConfig = updatedConfig
            syncAfterExclusionChange(updatedConfig)
        },
        onUnhideBook = { uuid, path ->
            syncPrefs.removeHiddenBook(uuid = uuid, rawPath = path)
            val updatedConfig = syncPrefs.loadConfig()
            if (selectedTab == BookCoverTab.COVER) {
                applyImmediatePrivacyPreviewTransition(updatedConfig)
            }
            renderConfig = updatedConfig
            syncAfterExclusionChange(updatedConfig)
        },
        onUnhideAllBooks = {
            val removed = syncPrefs.clearHiddenBooks()
            if (removed > 0) {
                val updatedConfig = syncPrefs.loadConfig()
                if (selectedTab == BookCoverTab.COVER) {
                    applyImmediatePrivacyPreviewTransition(updatedConfig)
                }
                renderConfig = updatedConfig
                syncAfterExclusionChange(updatedConfig)
            }
        },
        onPruneMissingHiddenBooks = {
            coroutineScope.launch {
                val prunedTitles = withContext(Dispatchers.IO) {
                    val missingEntries = syncPrefs.loadPrivacyExclusions().hiddenBooks
                        .filter { it.normalizedPath.isNotBlank() && storageAccessor.isFileConfirmedMissing(it.normalizedPath) }
                    if (missingEntries.isEmpty()) {
                        emptyList()
                    } else {
                        val removedCount = syncPrefs.removeHiddenBooksByPaths(
                            missingEntries.map { it.normalizedPath }.toSet()
                        )
                        if (removedCount > 0) missingEntries.map { it.title }.distinct() else emptyList()
                    }
                }
                if (prunedTitles.isNotEmpty()) {
                    prunedHiddenBookTitles = prunedTitles
                    val updatedConfig = syncPrefs.loadConfig()
                    if (selectedTab == BookCoverTab.COVER) {
                        applyImmediatePrivacyPreviewTransition(updatedConfig)
                    }
                    renderConfig = updatedConfig
                    syncAfterExclusionChange(updatedConfig)
                }
            }
        },
        onDismissPrunedHiddenBooksNotice = {
            prunedHiddenBookTitles = emptyList()
        },
        onHiddenBooksSortOrderChange = { order ->
            syncPrefs.hiddenBooksSortOrder = order
            hiddenBooksSortOrder = order
        },
        onOpenBooxScreensaverSettings = {
            if (BooxScreensaverLauncher.openScreensaverSettings(localizedContext) && showOnboarding) {
                openedBooxWallpaperPending = true
            }
        },
        onOpenBatteryWhitelist = {
            BooxOptimizationLauncher.openBatteryOptimizationSettings(localizedContext)
        },
        onOpenBooxAppManagement = {
            if (!showOnboarding) {
                syncPrefs.resumeSettingsOnLaunch = true
            }
            if (BooxOptimizationLauncher.openBooxAppManagement(localizedContext)) {
                // Persist immediately (survives Boox killing the app on Freeze toggle),
                // but defer updating Compose state until refreshData() on return so the
                // confirmation buttons never flash while Onyx is still opening App Freeze.
                syncPrefs.hasOpenedBooxFreeze = true
            } else {
                syncPrefs.resumeSettingsOnLaunch = false
                Toast.makeText(
                    localizedContext,
                    localizedContext.getString(R.string.toast_boox_app_mgmt_fallback),
                    Toast.LENGTH_LONG
                ).show()
            }
        },
        onConfirmBooxFreezeExcluded = {
            syncPrefs.hasOpenedBooxFreeze = true
            syncPrefs.isBooxFreezeConfirmed = true
            hasOpenedBooxFreeze = true
            isBooxFreezeConfirmed = true
        },
        onToggleNaviBallSync = { enabled ->
            syncPrefs.isNaviBallQuickSyncEnabled = enabled
            isNaviBallSyncEnabled = enabled
            val msg = localizedContext.getString(
                if (enabled) R.string.toast_naviball_sync_on else R.string.toast_naviball_sync_off
            )
            Toast.makeText(localizedContext, msg, Toast.LENGTH_LONG).show()
        },
        onOpenNaviBallSettings = {
            if (!BooxOptimizationLauncher.openNaviBallSettings(localizedContext)) {
                Toast.makeText(
                    localizedContext,
                    localizedContext.getString(R.string.toast_naviball_settings_fallback),
                    Toast.LENGTH_LONG
                ).show()
            }
        },
        onSideButtonActionChange = { action ->
            syncPrefs.sideButtonAction = action
            sideButtonAction = action
        },
        onOpenOnboarding = {
            starterCoverAttempted = false
            starterCoverError = null
            starterCoverIsNotOwner = false
            lastSyncOutcome = null
            val hasValidFile = fileStatus.exists && fileStatus.fileSizeBytes > 0L
            starterCoverReady = hasValidFile
            starterSyncedFromBook = hasValidFile &&
                syncHistory.lastSyncedTimestampMillis > 0L &&
                (bookResult as? BookQueryResult.Success)?.book?.uuid == syncHistory.lastSyncedBookUuid
            wallpaperSignalState = WallpaperSignalState.IDLE
            openedBooxWallpaperPending = false
            syncPrefs.resetOnboardingProgress()
            openedOnboardingFromSettings = true
            showWelcomeScreen = true
            showOnboarding = true
        },
        onRemoveSafFolder = { uri ->
            (storageAccessor as? SafStorageAccessor)?.removeTreeUri(uri)
            refreshPermissionState()
            autoSyncController.syncReaderSourcesChanged()
            coroutineScope.launch {
                val resolution = if (storageAccessor.hasStoragePermission()) {
                    activeBookResolver.resolveActiveBookDetailed(storageAccessor)
                } else {
                    null
                }
                bookResult = resolution?.result
                val preQueried = resolution?.queriedBySourceId.orEmpty()
                lastPreQueriedBooks = preQueried
                readerSourceStatusesNeedRefresh = false
                activeSourceInspectJob?.cancel()
                readerSourceStatuses = activeBookResolver.inspectAllSources(storageAccessor, preQueried)
            }
        },
        onSelectLanguage = { code ->
            syncPrefs.selectedLanguageCode = code
            selectedLanguageCode = code
        },
        onAppUiScaleChange = { scale ->
            syncPrefs.appUiScale = scale
            onAppUiScaleChanged(syncPrefs.appUiScale)
        },
        onCheckUpdate = {
            if (storageAccessor.flavorName == "github" && updateCheckState !is UpdateCheckState.Checking) {
                val previousState = updateCheckState
                updateCheckState = UpdateCheckState.Checking
                coroutineScope.launch {
                    val cached = syncPrefs.loadCachedUpdateRelease()
                    val response = GithubUpdateChecker.checkLatestReleaseWithCache(
                        currentVersion = BuildConfig.VERSION_NAME,
                        context = localizedContext,
                        ifNoneMatchEtag = syncPrefs.lastUpdateCheckEtag,
                        cachedRelease = cached
                    )
                    val result = response.state
                    when (result) {
                        is UpdateCheckState.UpToDate -> {
                            syncPrefs.lastUpdateCheckMillis = System.currentTimeMillis()
                            response.etag?.let { syncPrefs.lastUpdateCheckEtag = it }
                            syncPrefs.clearCachedUpdateRelease()
                            updateCheckState = result
                            Toast.makeText(
                                localizedContext,
                                localizedContext.getString(R.string.toast_update_up_to_date, result.currentVersion),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        is UpdateCheckState.UpdateAvailable -> {
                            syncPrefs.lastUpdateCheckMillis = System.currentTimeMillis()
                            response.etag?.let { syncPrefs.lastUpdateCheckEtag = it }
                            syncPrefs.saveCachedUpdateRelease(result.release)
                            updateCheckState = result
                            showUpdateModal = true
                            Toast.makeText(
                                localizedContext,
                                localizedContext.getString(R.string.toast_update_available, result.latestTag),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        is UpdateCheckState.Error -> {
                            updateCheckState = if (previousState is UpdateCheckState.UpdateAvailable) {
                                previousState
                            } else {
                                result
                            }
                            Toast.makeText(
                                localizedContext,
                                localizedContext.getString(R.string.toast_update_check_failed, result.message),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        else -> Unit
                    }
                }
            }
        },
        onOpenUpdateModal = {
            if (storageAccessor.flavorName == "github" && updateCheckState is UpdateCheckState.UpdateAvailable) {
                showUpdateModal = true
            }
        },
        onOpenReleaseUrl = { releaseUrl ->
            try {
                val intent = Intent(Intent.ACTION_VIEW, releaseUrl.toUri()).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                baseContext.startActivity(intent)
            } catch (e: Exception) {
                val isMailto = releaseUrl.startsWith("mailto:", ignoreCase = true)
                val msg = if (isMailto) {
                    localizedContext.getString(R.string.toast_cannot_open_email)
                } else {
                    localizedContext.getString(R.string.toast_cannot_open_browser, e.message.orEmpty())
                }
                Toast.makeText(localizedContext, msg, Toast.LENGTH_SHORT).show()
            }
        },
        onOpenReadingApps = {
            settingsResetSignal = 0
            selectedTab = BookCoverTab.SETTINGS
            openReadingAppsSignal++
        },
        onToggleReaderSource = { sourceId, enabled ->
            syncPrefs.setReaderSourceEnabled(sourceId, enabled)
            if (sourceId == ReaderSourceIds.KOREADER) {
                coroutineScope.launch {
                    val customFolder = syncPrefs.getReaderCustomFolderPath(ReaderSourceIds.KOREADER)
                    val patchResult = withContext(Dispatchers.IO) {
                        if (enabled) {
                            KoReaderPatchManager.ensurePatchInstalled(storageAccessor, customFolder)
                        } else {
                            KoReaderPatchManager.removePatchIfInstalled(storageAccessor, customFolder)
                        }
                    }
                    if (enabled && patchResult == KoReaderPatchResult.INSTALLED) {
                        Toast.makeText(
                            localizedContext,
                            localizedContext.getString(R.string.toast_koreader_patch_installed),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    autoSyncController.syncReaderSourcesChanged()
                    refreshData()
                }
            } else {
                autoSyncController.syncReaderSourcesChanged()
                refreshData()
            }
        },
        onPickReaderFolder = { sourceId, suggestedPath ->
            if (storageAccessor.flavorName == "play" || sourceId == ReaderSourceIds.READEST) {
                pendingSafFolderSourceId = sourceId
                val initialUri = suggestedPath?.let { SafStorageAccessor.buildSuggestedInitialUri(it) }
                    ?: DocumentsContract.buildDocumentUri(
                        SafStorageAccessor.EXTERNAL_STORAGE_AUTHORITY,
                        if (sourceId == ReaderSourceIds.READEST) "primary:Pictures" else "primary:Books"
                    )
                safTreeLauncher.launch(initialUri)
            }
        },
        onClearReaderCustomFolder = { sourceId ->
            val previousCustomFolder = syncPrefs.getReaderCustomFolderPath(sourceId)
            syncPrefs.setReaderCustomFolderPath(sourceId, null)
            if (sourceId == ReaderSourceIds.KOREADER && !previousCustomFolder.isNullOrBlank()) {
                coroutineScope.launch {
                    withContext(Dispatchers.IO) {
                        KoReaderPatchManager.removePatchIfInstalled(storageAccessor, previousCustomFolder)
                        if (syncPrefs.isReaderSourceEnabled(ReaderSourceIds.KOREADER)) {
                            KoReaderPatchManager.ensurePatchInstalled(storageAccessor, null)
                        }
                    }
                    autoSyncController.syncReaderSourcesChanged()
                    refreshData()
                }
            } else {
                autoSyncController.syncReaderSourcesChanged()
                refreshData()
            }
        },
        onGrantMissingFolder = { folderPath ->
            if (storageAccessor.flavorName == "play") {
                val initialUri = SafStorageAccessor.buildSuggestedInitialUri(folderPath)
                    ?: DocumentsContract.buildDocumentUri(
                        "com.android.externalstorage.documents",
                        "primary:Books"
                    )
                safTreeLauncher.launch(initialUri)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                onRequestGithubPermissions()
            } else {
                legacyPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    )
                )
            }
        },
        onToggleUsageAccessTieBreaker = { enabled ->
            val usageGranted = foregroundDetector.hasUsageAccessPermission()
            val effectiveEnabled = enabled && usageGranted
            isUsageAccessGranted = usageGranted
            syncPrefs.isUsageAccessTieBreakerEnabled = effectiveEnabled
            isUsageAccessTieBreakerEnabled = effectiveEnabled
            refreshData()
        },
        onOpenUsageAccessSettings = {
            pendingUsageAccessAutoEnable = !foregroundDetector.hasUsageAccessPermission()
            BooxOptimizationLauncher.openUsageAccessSettings(localizedContext)
        },
        onSaveOwnerInfo = { text, position ->
            syncPrefs.setOwnerInfo(text, position)
            val updatedConfig = syncPrefs.loadConfig()
            renderConfig = updatedConfig
            val toastMsg = localizedContext.getString(
                if (updatedConfig.hasOwnerInfo) R.string.toast_owner_info_saved
                else R.string.toast_owner_info_cleared
            )
            if (!isAppEnabled) {
                showToggleToast(toastMsg)
                return@BookCoverCallbacks
            }
            proactiveSettingsSyncJob?.cancel()
            val generation = ++privacySyncGeneration
            privacySyncJob?.cancel()
            isPrivacySyncing = false

            val activeBook = (bookResult as? BookQueryResult.Success)?.book
            val updatedExclusion = activeBook?.let {
                PrivacyExclusionMatcher.match(it, updatedConfig.privacyExclusions)
            }
            val updatedPrivacyCoverActive = updatedConfig.privacyModeEnabled ||
                (updatedExclusion != null &&
                    updatedConfig.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.PRIVACY_COVER)
            val updatedKeepPreviousActive = !updatedConfig.privacyModeEnabled &&
                updatedExclusion != null &&
                updatedConfig.privacyExclusions.hiddenBookBehavior == HiddenBookBehavior.KEEP_PREVIOUS_COVER

            if (updatedPrivacyCoverActive && (hasPermission || storageAccessor.flavorName == "play")) {
                proactiveSettingsSyncJob = coroutineScope.launch {
                    try {
                        val useCustomWp = updatedConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
                            updatedConfig.hasCustomWallpaper
                        val (wpCropX, wpCropY) = if (useCustomWp) {
                            syncPrefs.getWallpaperCropOffset()
                        } else {
                            0.5f to 0.5f
                        }
                        val wpRot = if (useCustomWp) syncPrefs.getWallpaperRotationDegrees() else 0
                        val outcome = screensaverPipeline.syncPrivacyCover(
                            config = updatedConfig,
                            profile = profile,
                            skipIfAlreadyInSync = false,
                            cropOffsetX = wpCropX,
                            cropOffsetY = wpCropY,
                            rotationDegrees = wpRot,
                            triggerSource = "Settings Update"
                        )
                        if (privacySyncGeneration != generation) return@launch
                        when (outcome) {
                            is PrivacySyncOutcome.Success -> {
                                starterCoverIsNotOwner = false
                                starterCoverError = null
                                syncHistory = syncPrefs.loadSyncHistory()
                                fileStatus = withContext(Dispatchers.IO) {
                                    screensaverWriter.inspectExistingScreensaverFile()
                                }
                                if (isAutoSyncEnabled) {
                                    autoSyncController.updateLastProcessedUuid(
                                        uuid = ScreensaverPipeline.PRIVACY_MODE_SYNC_UUID,
                                        progressSignature = null
                                    )
                                }
                                showToggleToast(toastMsg)
                            }
                            is PrivacySyncOutcome.Error -> {
                                if (outcome.isNotOwnerError) {
                                    starterCoverIsNotOwner = true
                                    starterCoverError = outcome.reason
                                }
                                showToggleToast(
                                    localizedContext.getString(R.string.toast_save_failed, outcome.reason)
                                )
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        showToggleToast(toastMsg)
                    }
                }
            } else if (!updatedKeepPreviousActive && activeBook != null && hasPermission) {
                proactiveSettingsSyncJob = coroutineScope.launch {
                    try {
                        val isOwnerInfoWallpaperSync = updatedConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
                            updatedConfig.hasCustomWallpaper &&
                            (activeBookForceFallback || isCoverlessCustomWallpaperSync)
                        val ownerSyncCropX: Float?
                        val ownerSyncCropY: Float?
                        val ownerSyncRotation: Int?
                        if (isOwnerInfoWallpaperSync) {
                            val (wpX, wpY) = syncPrefs.getWallpaperCropOffset()
                            ownerSyncCropX = wpX
                            ownerSyncCropY = wpY
                            ownerSyncRotation = syncPrefs.getWallpaperRotationDegrees()
                        } else if (activeBookForceFallback) {
                            ownerSyncCropX = null
                            ownerSyncCropY = null
                            ownerSyncRotation = null
                        } else {
                            val (bX, bY) = syncPrefs.getCropOffset(activeBook.uuid)
                            ownerSyncCropX = bX
                            ownerSyncCropY = bY
                            ownerSyncRotation = syncPrefs.getRotationDegrees(activeBook.uuid)
                        }
                        val outcome = screensaverPipeline.syncActiveBook(
                            storageAccessor = storageAccessor,
                            book = activeBook,
                            config = updatedConfig,
                            profile = profile,
                            skipIfAlreadyInSync = false,
                            cropOffsetX = ownerSyncCropX,
                            cropOffsetY = ownerSyncCropY,
                            rotationDegrees = ownerSyncRotation,
                            triggerSource = "Settings Update"
                        )
                        if (privacySyncGeneration != generation) return@launch
                        lastSyncOutcome = outcome
                        syncHistory = syncPrefs.loadSyncHistory()
                        fileStatus = withContext(Dispatchers.IO) {
                            screensaverWriter.inspectExistingScreensaverFile()
                        }
                        when (outcome) {
                            is ScreensaverSyncOutcome.Success -> {
                                starterCoverIsNotOwner = false
                                starterCoverError = null
                                if (isAutoSyncEnabled) {
                                    autoSyncController.updateLastProcessedUuid(
                                        uuid = activeBook.uuid,
                                        progressSignature = ScreensaverPipeline.computeProgressSignature(
                                            activeBook.readingProgress,
                                            updatedConfig,
                                            effectiveLanguageCode
                                        )
                                    )
                                }
                                showToggleToast(toastMsg)
                            }
                            is ScreensaverSyncOutcome.Error -> {
                                if (outcome.isNotOwnerError) {
                                    starterCoverIsNotOwner = true
                                    starterCoverError = outcome.reason
                                }
                                showToggleToast(
                                    localizedContext.getString(R.string.toast_save_failed, outcome.reason)
                                )
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        showToggleToast(toastMsg)
                    }
                }
            } else {
                showToggleToast(toastMsg)
            }
        },
        onCoverPageChange = { requestedIndex ->
            val book = (bookResult as? BookQueryResult.Success)?.book
            if (book != null && book.sourceId != ReaderSourceIds.READEST) {
                val autoDefault = renderedResult?.autoDefaultCoverPageIndex ?: 0
                val next = if (requestedIndex == autoDefault) null else requestedIndex.coerceAtLeast(0)
                syncPrefs.setCoverPageIndex(book.uuid, next)
                activeBookCoverPageIndex = next
                coverPageDebounceJob?.cancel()
                coverPageDebounceJob = coroutineScope.launch {
                    delay(150.milliseconds)
                    if (currentUuid == book.uuid) {
                        appliedCoverPageIndex = next
                    }
                }
            }
        },
        onResetCoverPage = {
            val book = (bookResult as? BookQueryResult.Success)?.book
            if (book != null) {
                coverPageDebounceJob?.cancel()
                coverPageDebounceJob = null
                syncPrefs.setCoverPageIndex(book.uuid, null)
                activeBookCoverPageIndex = null
                appliedCoverPageIndex = null
            }
        },
        onToggleForceFallbackForBook = { enabled ->
            syncActiveBookForOverrideChange(enabled, false)
        },
        onRestoreBookCover = {
            syncActiveBookForOverrideChange(false, true)
        },
        onVersionBadgeTap = {
            if (DebugDiagnosticsLauncher.isAvailable) {
                val now = System.currentTimeMillis()
                if (now - lastDevTapMillis > 2500L) {
                    devTapCount = 0
                }
                lastDevTapMillis = now
                devTapCount++
                if (devTapCount >= 5) {
                    devTapCount = 0
                    onOpenLegacyUi()
                }
            }
        }
    )

    val latestCallbacks by rememberUpdatedState(rawCallbacks)
    val callbacks = remember {
        BookCoverCallbacks(
            onToggleAppEnabled = { latestCallbacks.onToggleAppEnabled(it) },
            onRefresh = { latestCallbacks.onRefresh() },
            onRequestStoragePermission = { latestCallbacks.onRequestStoragePermission() },
            onToggleFallbackPreview = { latestCallbacks.onToggleFallbackPreview(it) },
            onCropOffsetChange = { x, y -> latestCallbacks.onCropOffsetChange(x, y) },
            onCropOffsetCommit = { x, y -> latestCallbacks.onCropOffsetCommit(x, y) },
            onRotateCover = { latestCallbacks.onRotateCover(it) },
            onScaleModeChange = { mode, isFallback -> latestCallbacks.onScaleModeChange(mode, isFallback) },
            onMarginColorChange = { color, isFallback -> latestCallbacks.onMarginColorChange(color, isFallback) },
            onCanvasOrientationChange = { orientation, isFallback ->
                latestCallbacks.onCanvasOrientationChange(orientation, isFallback)
            },
            onToggleEinkEnhancement = { latestCallbacks.onToggleEinkEnhancement(it) },
            onFallbackModeChange = { latestCallbacks.onFallbackModeChange(it) },
            onTypographicStyleChange = { latestCallbacks.onTypographicStyleChange(it) },
            onToggleProgressOverlay = { latestCallbacks.onToggleProgressOverlay(it) },
            onProgressStyleChange = { latestCallbacks.onProgressStyleChange(it) },
            onProgressFormatChange = { latestCallbacks.onProgressFormatChange(it) },
            onProgressPositionChange = { style, pos -> latestCallbacks.onProgressPositionChange(style, pos) },
            onPickWallpaper = { latestCallbacks.onPickWallpaper() },
            onRemoveWallpaper = { latestCallbacks.onRemoveWallpaper() },
            onSyncNow = { latestCallbacks.onSyncNow() },
            onClearConflictingCover = { latestCallbacks.onClearConflictingCover() },
            onToggleAutoSync = { latestCallbacks.onToggleAutoSync(it) },
            onAddQuickTile = { latestCallbacks.onAddQuickTile() },
            onAddPrivacyQuickTile = { latestCallbacks.onAddPrivacyQuickTile() },
            onTogglePrivacyMode = { latestCallbacks.onTogglePrivacyMode(it) },
            onToggleHideReadingBannerInPrivacyMode = { latestCallbacks.onToggleHideReadingBannerInPrivacyMode(it) },
            onHiddenBookBehaviorChange = { latestCallbacks.onHiddenBookBehaviorChange(it) },
            onToggleIgnoredFormat = { latestCallbacks.onToggleIgnoredFormat(it) },
            onPickIgnoredFolder = { latestCallbacks.onPickIgnoredFolder() },
            onAddIgnoredFolder = { latestCallbacks.onAddIgnoredFolder(it) },
            onRemoveIgnoredFolder = { latestCallbacks.onRemoveIgnoredFolder(it) },
            onRemoveAllIgnoredFolders = { latestCallbacks.onRemoveAllIgnoredFolders() },
            onExcludedFoldersSortOrderChange = { latestCallbacks.onExcludedFoldersSortOrderChange(it) },
            onPickHiddenBook = { latestCallbacks.onPickHiddenBook() },
            onHideBook = { uuid, title, path -> latestCallbacks.onHideBook(uuid, title, path) },
            onUnhideBook = { uuid, path -> latestCallbacks.onUnhideBook(uuid, path) },
            onUnhideAllBooks = { latestCallbacks.onUnhideAllBooks() },
            onPruneMissingHiddenBooks = { latestCallbacks.onPruneMissingHiddenBooks() },
            onDismissPrunedHiddenBooksNotice = { latestCallbacks.onDismissPrunedHiddenBooksNotice() },
            onHiddenBooksSortOrderChange = { latestCallbacks.onHiddenBooksSortOrderChange(it) },
            onOpenBooxScreensaverSettings = { latestCallbacks.onOpenBooxScreensaverSettings() },
            onOpenBatteryWhitelist = { latestCallbacks.onOpenBatteryWhitelist() },
            onOpenBooxAppManagement = { latestCallbacks.onOpenBooxAppManagement() },
            onConfirmBooxFreezeExcluded = { latestCallbacks.onConfirmBooxFreezeExcluded() },
            onToggleNaviBallSync = { latestCallbacks.onToggleNaviBallSync(it) },
            onOpenNaviBallSettings = { latestCallbacks.onOpenNaviBallSettings() },
            onSideButtonActionChange = { latestCallbacks.onSideButtonActionChange(it) },
            onOpenOnboarding = { latestCallbacks.onOpenOnboarding() },
            onRemoveSafFolder = { latestCallbacks.onRemoveSafFolder(it) },
            onSelectLanguage = { latestCallbacks.onSelectLanguage(it) },
            onAppUiScaleChange = { latestCallbacks.onAppUiScaleChange(it) },
            onCheckUpdate = { latestCallbacks.onCheckUpdate() },
            onOpenUpdateModal = { latestCallbacks.onOpenUpdateModal() },
            onOpenReleaseUrl = { latestCallbacks.onOpenReleaseUrl(it) },
            onToggleCrashReporting = { latestCallbacks.onToggleCrashReporting(it) },
            onOpenReadingApps = { latestCallbacks.onOpenReadingApps() },
            onToggleReaderSource = { sourceId, enabled -> latestCallbacks.onToggleReaderSource(sourceId, enabled) },
            onPickReaderFolder = { sourceId, suggestedPath ->
                latestCallbacks.onPickReaderFolder(sourceId, suggestedPath)
            },
            onClearReaderCustomFolder = { latestCallbacks.onClearReaderCustomFolder(it) },
            onGrantMissingFolder = { latestCallbacks.onGrantMissingFolder(it) },
            onToggleUsageAccessTieBreaker = { latestCallbacks.onToggleUsageAccessTieBreaker(it) },
            onOpenUsageAccessSettings = { latestCallbacks.onOpenUsageAccessSettings() },
            onSaveOwnerInfo = { text, pos -> latestCallbacks.onSaveOwnerInfo(text, pos) },
            onCoverPageChange = { latestCallbacks.onCoverPageChange(it) },
            onResetCoverPage = { latestCallbacks.onResetCoverPage() },
            onToggleForceFallbackForBook = { latestCallbacks.onToggleForceFallbackForBook(it) },
            onRestoreBookCover = { latestCallbacks.onRestoreBookCover() },
            onVersionBadgeTap = { latestCallbacks.onVersionBadgeTap() }
        )
    }

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedConfig
    ) {
        if (showOnboarding) {
            val closeOnboarding: () -> Unit = {
                syncPrefs.resetOnboardingProgress()
                syncPrefs.hasCompletedOnboarding = true
                openedOnboardingFromSettings = false
                showWelcomeScreen = false
                showOnboarding = false
            }
            if (showWelcomeScreen) {
                WelcomeScreen(
                    state = uiState,
                    callbacks = callbacks,
                    onStartSetup = {
                        syncPrefs.saveOnboardingProgress(OnboardingStage.ACCESS.name, false)
                        showWelcomeScreen = false
                    },
                    onSkip = closeOnboarding,
                    allowBackToCaller = openedOnboardingFromSettings
                )
            } else {
                OnboardingScreen(
                    state = uiState,
                    callbacks = callbacks,
                    isInitialCoverReady = starterCoverReady,
                    isGeneratingStarter = isCreatingStarterCover,
                    starterError = starterCoverError,
                    starterSyncedFromBook = starterSyncedFromBook,
                    starterThumbnail = starterThumbnail,
                    wallpaperSignalState = wallpaperSignalState,
                    initialStageName = syncPrefs.onboardingStage,
                    initialLinkConfirmed = syncPrefs.onboardingLinkConfirmed,
                    onOnboardingProgressChanged = { stageName, linkConfirmed ->
                        syncPrefs.saveOnboardingProgress(stageName, linkConfirmed)
                    },
                    onRetryGenerateStarter = {
                        starterCoverAttempted = false
                        runInitialCoverCreation(true)
                    },
                    onCloseOnboarding = closeOnboarding,
                    allowBackToCaller = openedOnboardingFromSettings
                )
            }
        } else {
            var showFullscreenPreview by rememberSaveable { mutableStateOf(false) }

            DisposableEffect(
                profile.hasSideButtons,
                sideButtonAction,
                selectedTab,
                showFullscreenPreview,
                renderedResult,
                renderConfig.fallbackMode,
                renderConfig.privacyModeEnabled,
                activeBookForceFallback,
                forceFallbackPreview,
                callbacks
            ) {
                val shouldIntercept = profile.hasSideButtons &&
                    sideButtonAction != SideButtonAction.SYSTEM_VOLUME
                if (!shouldIntercept) {
                    onRegisterSideButtonHandler(null)
                } else {
                    onRegisterSideButtonHandler { isUp ->
                        when (sideButtonAction) {
                            SideButtonAction.SYSTEM_VOLUME -> false
                            SideButtonAction.SCROLL_PAGE -> {
                                sideButtonScrollSeq++
                                val event = SideButtonScrollEvent(
                                    id = sideButtonScrollSeq,
                                    direction = if (isUp) -1 else 1
                                )
                                when (selectedTab) {
                                    BookCoverTab.COVER -> coverSideButtonScrollEvent = event
                                    BookCoverTab.SETTINGS -> settingsSideButtonScrollEvent = event
                                }
                                true
                            }
                            SideButtonAction.SWITCH_TABS -> {
                                showFullscreenPreview = false
                                val nextTab = if (isUp) BookCoverTab.COVER else BookCoverTab.SETTINGS
                                if (nextTab == BookCoverTab.SETTINGS) {
                                    openReadingAppsSignal = 0
                                } else if (nextTab == BookCoverTab.COVER && selectedTab != BookCoverTab.COVER) {
                                    val shouldTransitionPreview = renderedResult == null ||
                                        isRenderedResultStaleForPrivacy(uiState) ||
                                        (!effectivePrivacyCoverActive &&
                                            (forceFallbackPreview || isActiveBookCoverless) != renderedResult?.isFallback)
                                    if (shouldTransitionPreview) {
                                        applyImmediatePrivacyPreviewTransition(renderConfig)
                                    }
                                }
                                selectedTab = nextTab
                                true
                            }
                            SideButtonAction.ROTATE_COVER -> {
                                if (selectedTab == BookCoverTab.COVER &&
                                    !uiState.isCoverArtLockedOut &&
                                    isCoverRotatable(uiState)
                                ) {
                                    callbacks.onRotateCover(if (isUp) -90 else 90)
                                }
                                true
                            }
                        }
                    }
                }
                onDispose {
                    onRegisterSideButtonHandler(null)
                }
            }

            val availableUpdate = (updateCheckState as? UpdateCheckState.UpdateAvailable)?.release
                ?.takeIf { storageAccessor.flavorName == "github" }
            val downloadingProgress = (updateInstallState as? UpdateInstallState.Downloading)
                ?.progressPercent
                ?.takeIf { it >= 0 }

            val currentOnToggleAppEnabled by rememberUpdatedState(onToggleAppEnabled)
            val currentIsAppEnabled by rememberUpdatedState(isAppEnabled)
            val currentOnTogglePrivacyMode by rememberUpdatedState(callbacks.onTogglePrivacyMode)
            val currentIsPrivacyModeEnabled by rememberUpdatedState(renderConfig.privacyModeEnabled)
            val stableOnTopBarToggleAppEnabled = remember {
                { currentOnToggleAppEnabled(!currentIsAppEnabled) }
            }
            val stableOnTopBarTogglePrivacyMode = remember {
                { currentOnTogglePrivacyMode(!currentIsPrivacyModeEnabled) }
            }
            val stableOnOpenUpdateModal = remember {
                { showUpdateModal = true }
            }
            val stableOnOpenFullscreen = remember {
                { showFullscreenPreview = true }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    containerColor = EinkWhite,
                    topBar = {
                        BookCoverTopBar(
                            isAppEnabled = isAppEnabled,
                            onToggleAppEnabled = stableOnTopBarToggleAppEnabled,
                            isPrivacyModeEnabled = renderConfig.privacyModeEnabled,
                            onTogglePrivacyMode = stableOnTopBarTogglePrivacyMode,
                            hasAvailableUpdate = availableUpdate != null,
                            updateBadgeProgressPercent = downloadingProgress,
                            onOpenUpdateModal = stableOnOpenUpdateModal
                        )
                    },
                    bottomBar = {
                        BookCoverBottomBar(
                            selectedTab = selectedTab,
                            onTabSelected = { tab ->
                                if (tab != BookCoverTab.COVER) {
                                    showFullscreenPreview = false
                                }
                                if (tab == BookCoverTab.SETTINGS) {
                                    openReadingAppsSignal = 0
                                    if (selectedTab == BookCoverTab.SETTINGS) {
                                        settingsResetSignal++
                                    }
                                } else if (tab == BookCoverTab.COVER && selectedTab != BookCoverTab.COVER) {
                                    val shouldTransitionPreview = renderedResult == null ||
                                        isRenderedResultStaleForPrivacy(uiState) ||
                                        (!effectivePrivacyCoverActive &&
                                            (forceFallbackPreview || isActiveBookCoverless) != renderedResult?.isFallback)
                                    if (shouldTransitionPreview) {
                                        applyImmediatePrivacyPreviewTransition(renderConfig)
                                    }
                                }
                                selectedTab = tab
                            }
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                    ) {
                        val mountedTabs = remember { BooleanArray(BookCoverTab.entries.size) }
                        mountedTabs[selectedTab.ordinal] = true

                        if (mountedTabs[BookCoverTab.COVER.ordinal]) {
                            KeepAliveTabSlot(isSelected = selectedTab == BookCoverTab.COVER) {
                                CoverScreen(
                                    state = uiState,
                                    callbacks = callbacks,
                                    sideButtonScrollEvent = coverSideButtonScrollEvent,
                                    onOpenFullscreen = stableOnOpenFullscreen
                                )
                            }
                        }
                        if (mountedTabs[BookCoverTab.SETTINGS.ordinal]) {
                            KeepAliveTabSlot(isSelected = selectedTab == BookCoverTab.SETTINGS) {
                                SettingsScreen(
                                    state = uiState,
                                    callbacks = callbacks,
                                    sideButtonScrollEvent = settingsSideButtonScrollEvent,
                                    openReadingAppsSignal = openReadingAppsSignal,
                                    resetToRootSignal = settingsResetSignal,
                                    isActive = selectedTab == BookCoverTab.SETTINGS
                                )
                            }
                        }
                    }
                }

                if (showFullscreenPreview &&
                    renderedResult != null &&
                    renderedResult?.accessDeniedPath == null &&
                    !uiState.isCoverArtLockedOut &&
                    selectedTab == BookCoverTab.COVER
                ) {
                    FullscreenPreviewOverlay(
                        state = uiState,
                        callbacks = callbacks,
                        onDismiss = { showFullscreenPreview = false }
                    )
                }

                if (showUpdateModal && availableUpdate != null) {
                    UpdateReleaseModal(
                        currentVersion = BuildConfig.VERSION_NAME,
                        release = availableUpdate,
                        installState = updateInstallState,
                        inAppInstallSupported = updateInstaller.isSupported,
                        onDownloadAndInstall = {
                            updateInstaller.startUpdate(baseContext, availableUpdate, localizedContext)
                        },
                        onGrantInstallPermission = {
                            if (!updateInstaller.openUnknownSourcesSettings(baseContext)) {
                                Toast.makeText(
                                    localizedContext,
                                    localizedContext.getString(R.string.update_perm_open_failed),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        onCancelInstall = {
                            updateInstaller.cancel()
                        },
                        onOpenGithubRelease = {
                            callbacks.onOpenReleaseUrl(availableUpdate.releaseUrl)
                        },
                        onDismiss = {
                            if (updateInstallState is UpdateInstallState.Error ||
                                updateInstallState is UpdateInstallState.NeedsInstallPermission
                            ) {
                                updateInstaller.reset()
                            }
                            showUpdateModal = false
                        }
                    )
                }
            }
        }
    }
}

/**
 * Decides whether onboarding's launch effect should run [ScreensaverPipeline.syncActiveBook]
 * for the initial cover. Skips re-generation when the starter cover is already ready or already
 * persisted on disk for the active book so OS config changes (such as `CONFIG_ASSETS_PATHS`
 * when setting the system wallpaper) never recreate `cover.png` on return.
 */
internal fun shouldCreateInitialOnboardingCover(
    showOnboarding: Boolean,
    hasActiveBook: Boolean,
    activeBookUuid: String?,
    isCreatingStarterCover: Boolean,
    starterCoverReady: Boolean,
    fileExists: Boolean,
    fileSizeBytes: Long,
    lastSyncedBookUuid: String?,
    lastSyncedTimestamp: Long
): Boolean {
    if (!showOnboarding || !hasActiveBook || isCreatingStarterCover) {
        return false
    }
    val hasValidFile = fileExists && fileSizeBytes > 0L
    if (starterCoverReady && hasValidFile) {
        return false
    }
    if (hasValidFile &&
        lastSyncedTimestamp > 0L &&
        !activeBookUuid.isNullOrBlank() &&
        lastSyncedBookUuid == activeBookUuid
    ) {
        return false
    }
    return true
}
