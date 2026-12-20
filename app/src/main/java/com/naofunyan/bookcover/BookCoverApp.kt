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
import com.naofunyan.bookcover.extractor.BitmapDecodeUtils
import com.naofunyan.bookcover.hardware.DeviceProfileResolver
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.pipeline.InitialCoverResult
import com.naofunyan.bookcover.pipeline.RenderedScreensaverResult
import com.naofunyan.bookcover.pipeline.ScreensaverPipeline
import com.naofunyan.bookcover.pipeline.ScreensaverSyncOutcome
import com.naofunyan.bookcover.preferences.FallbackMode
import com.naofunyan.bookcover.preferences.SideButtonAction
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.renderer.EinkCanvasRenderer
import com.naofunyan.bookcover.service.AutoSyncControllerFactory
import com.naofunyan.bookcover.service.BooxOptimizationLauncher
import com.naofunyan.bookcover.service.ForegroundReaderDetectorFactory
import com.naofunyan.bookcover.storage.SafStorageAccessor
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.telemetry.CrashReporter
import com.naofunyan.bookcover.ui.components.BookCoverBottomBar
import com.naofunyan.bookcover.ui.components.BookCoverTab
import com.naofunyan.bookcover.ui.components.BookCoverTopBar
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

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
    val currentWallpaperModified = remember(renderConfig.hasCustomWallpaper, renderConfig.customWallpaperRevision) {
        syncPrefs.getCustomWallpaperLastModified()
    }

    val currentUuid = (bookResult as? BookQueryResult.Success)?.book?.uuid
    val isCustomWallpaperPreview = forceFallbackPreview && renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER
    val isCustomWallpaperActive = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
        (forceFallbackPreview || renderedResult?.isFallback == true)

    var savedBookCropOffset by remember { mutableStateOf(syncPrefs.getDefaultCropOffset()) }
    var cropOffsetX by remember { mutableFloatStateOf(savedBookCropOffset.first) }
    var cropOffsetY by remember { mutableFloatStateOf(savedBookCropOffset.second) }
    var savedWallpaperCropOffset by remember { mutableStateOf(syncPrefs.getWallpaperCropOffset()) }
    var rotationDegrees by remember { mutableIntStateOf(0) }
    var savedBookRotation by remember { mutableIntStateOf(0) }
    var savedWallpaperRotation by remember { mutableIntStateOf(syncPrefs.getWallpaperRotationDegrees()) }
    var lastRenderedSourceKey by remember { mutableStateOf<String?>(null) }
    var previewRequestId by remember { mutableIntStateOf(0) }
    var previewReloadNonce by remember { mutableIntStateOf(0) }
    val activeBook = (bookResult as? BookQueryResult.Success)?.book
    val activeIllustratedSourceKey = activeBook?.let {
        "${it.uuid}|${it.nativeAbsolutePath}|${it.coverImagePath.orEmpty()}|${it.lastAccessMillis}|${profile.panelWidth}x${profile.panelHeight}|$previewReloadNonce"
    }
    val isActiveBookCoverless = activeIllustratedSourceKey != null &&
        knownCoverlessSourceKey == activeIllustratedSourceKey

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
    var proactiveSettingsSyncJob by remember { mutableStateOf<Job?>(null) }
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
    var sideButtonAction by remember { mutableStateOf(syncPrefs.sideButtonAction) }
    var sideButtonScrollEvent by remember { mutableStateOf<SideButtonScrollEvent?>(null) }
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
        if (treeUri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                baseContext.contentResolver.takePersistableUriPermission(treeUri, flags)
                (storageAccessor as? SafStorageAccessor)?.addTreeUri(treeUri)
                refreshPermissionState()
                if (pendingSafFolderSourceId != null) {
                    pendingSafFolderSourceId = null
                    autoSyncController.syncReaderSourcesChanged()
                }
                coroutineScope.launch {
                    readerSourceStatuses = activeBookResolver.inspectAllSources(storageAccessor)
                    bookResult = if (storageAccessor.hasStoragePermission()) {
                        activeBookResolver.resolveActiveBook(storageAccessor)
                    } else {
                        null
                    }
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
        isAppEnabled = enable
        if (enable) {
            if (isAutoSyncEnabled && !autoSyncController.isRunning) {
                autoSyncController.start()
            }
            showToggleToast(localizedContext.getString(R.string.toast_app_enabled))
        } else {
            autoSyncController.pause()
            showToggleToast(localizedContext.getString(R.string.toast_app_disabled))
        }
        onAppEnabledChanged(enable)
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
        val book = (bookResult as? BookQueryResult.Success)?.book
        if (isAppEnabled && book != null && hasPermission && !isSyncing) {
            proactiveSettingsSyncJob?.cancel()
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
                        (activeIllustration?.isFallback == true ||
                            (!forceFallbackPreview && renderedResult?.isFallback == true))
                    val (syncCropX, syncCropY) = when {
                        isCoverlessCustomWallpaper -> {
                            if (isCustomWallpaperActive) {
                                cropOffsetX to cropOffsetY
                            } else {
                                syncPrefs.getWallpaperCropOffset()
                            }
                        }
                        isCustomWallpaperPreview -> syncPrefs.getCropOffset(book.uuid)
                        else -> cropOffsetX to cropOffsetY
                    }
                    val syncRotation = when {
                        isCoverlessCustomWallpaper -> {
                            if (isCustomWallpaperActive) {
                                rotationDegrees
                            } else {
                                syncPrefs.getWallpaperRotationDegrees()
                            }
                        }
                        isCustomWallpaperPreview -> syncPrefs.getRotationDegrees(book.uuid)
                        else -> rotationDegrees
                    }
                    if (isCoverlessCustomWallpaper) {
                        syncPrefs.setWallpaperCropOffset(syncCropX, syncCropY)
                        savedWallpaperCropOffset = syncCropX to syncCropY
                        syncPrefs.setWallpaperRotationDegrees(syncRotation)
                        savedWallpaperRotation = syncRotation
                    } else if (!isCustomWallpaperPreview) {
                        syncPrefs.setCropOffset(book.uuid, syncCropX, syncCropY, updateDefault = true)
                        savedBookCropOffset = syncCropX to syncCropY
                        syncPrefs.setRotationDegrees(book.uuid, syncRotation)
                        savedBookRotation = syncRotation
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
                            renderConfig
                        )
                    )
                    when (outcome) {
                        is ScreensaverSyncOutcome.Success -> {
                            starterCoverIsNotOwner = false
                            starterCoverError = null
                            if (syncHistory.lastSyncedSidecarPath.orEmpty() != prevSidecarPath ||
                                syncHistory.lastSyncedSidecarLastModified != prevSidecarMtime ||
                                syncHistory.lastSyncedSidecarSize != prevSidecarSize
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

    var activeRefreshJob by remember { mutableStateOf<Job?>(null) }

    val refreshData: () -> Unit = {
        activeRefreshJob?.cancel()
        isRefreshing = true
        refreshPermissionState()
        selectedLanguageCode = syncPrefs.selectedLanguageCode
        renderConfig = syncPrefs.loadConfig()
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
                val (resolvedProfile, inspectedFile, hasConflict) = withContext(Dispatchers.IO) {
                    Triple(
                        DeviceProfileResolver.resolve(baseContext),
                        screensaverWriter.inspectExistingScreensaverFile(),
                        screensaverWriter.hasPlayOwnershipConflict()
                    )
                }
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
                readerSourceStatuses = activeBookResolver.inspectAllSources(storageAccessor)
                bookResult = if (currentHasPermission) {
                    activeBookResolver.resolveActiveBook(storageAccessor)
                } else {
                    null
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

    var lastHandledLanguageCode by remember { mutableStateOf(selectedLanguageCode) }
    LaunchedEffect(selectedLanguageCode) {
        if (selectedLanguageCode == lastHandledLanguageCode) return@LaunchedEffect
        lastHandledLanguageCode = selectedLanguageCode
        permissionSummary = storageAccessor.getPermissionSummary()
        grantedBookFolders = (storageAccessor as? SafStorageAccessor)?.getGrantedFolders().orEmpty()
        profile = withContext(Dispatchers.IO) { DeviceProfileResolver.resolve(baseContext) }
        readerSourceStatuses = activeBookResolver.inspectAllSources(storageAccessor)
        if (hasPermission && bookResult !is BookQueryResult.Success) {
            bookResult = activeBookResolver.resolveActiveBook(storageAccessor)
        }
    }

    val runInitialCoverCreation: () -> Unit = {
        if (!isCreatingStarterCover) {
            isCreatingStarterCover = true
            starterCoverAttempted = true
            starterCoverError = null
            starterCoverIsNotOwner = false
            coroutineScope.launch {
                try {
                    val activeBookForStarter = if (hasPermission) {
                        (bookResult as? BookQueryResult.Success)?.book
                    } else {
                        null
                    }
                    when (
                        val res = screensaverPipeline.ensureInitialScreensaverFile(
                            storageAccessor = storageAccessor,
                            book = activeBookForStarter,
                            config = renderConfig,
                            profile = profile
                        )
                    ) {
                        InitialCoverResult.AlreadyExists,
                        InitialCoverResult.GeneratedStarter -> {
                            starterCoverReady = true
                            starterSyncedFromBook = false
                            clearNotOwnerErrorIfNeeded()
                        }
                        is InitialCoverResult.GeneratedFromBook -> {
                            starterCoverReady = true
                            starterSyncedFromBook = true
                            clearNotOwnerErrorIfNeeded()
                        }
                        is InitialCoverResult.Error -> {
                            starterCoverError = res.reason
                            starterCoverIsNotOwner = res.isNotOwnerError
                        }
                    }
                    fileStatus = withContext(Dispatchers.IO) {
                        screensaverWriter.inspectExistingScreensaverFile()
                    }
                    syncHistory = syncPrefs.loadSyncHistory()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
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
                        runInitialCoverCreation()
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
        if (book != null) {
            val existingFile = withContext(Dispatchers.IO) {
                screensaverWriter.inspectExistingScreensaverFile()
            }
            val existingHistory = syncPrefs.loadSyncHistory()
            fileStatus = existingFile
            syncHistory = existingHistory
            if (!shouldCreateInitialOnboardingCover(
                    showOnboarding = showOnboarding,
                    hasActiveBook = true,
                    activeBookUuid = book.uuid,
                    isCreatingStarterCover = isCreatingStarterCover,
                    starterCoverReady = starterCoverReady,
                    fileExists = existingFile.exists,
                    fileSizeBytes = existingFile.fileSizeBytes,
                    lastSyncedBookUuid = existingHistory.lastSyncedBookUuid,
                    lastSyncedTimestamp = existingHistory.lastSyncedTimestampMillis
                )
            ) {
                starterCoverReady = true
                starterCoverAttempted = true
                return@LaunchedEffect
            }
            isCreatingStarterCover = true
            starterCoverAttempted = true
            coroutineScope.launch {
                try {
                    when (
                        val outcome = screensaverPipeline.syncActiveBook(
                            storageAccessor = storageAccessor,
                            book = book,
                            config = renderConfig,
                            profile = profile,
                            skipIfAlreadyInSync = true,
                            triggerSource = "Onboarding Initial"
                        )
                    ) {
                        is ScreensaverSyncOutcome.Success -> {
                            starterCoverReady = true
                            starterSyncedFromBook = true
                            clearNotOwnerErrorIfNeeded()
                        }
                        is ScreensaverSyncOutcome.Error -> {
                            starterCoverError = outcome.reason
                            starterCoverIsNotOwner = outcome.isNotOwnerError
                        }
                    }
                    fileStatus = withContext(Dispatchers.IO) {
                        screensaverWriter.inspectExistingScreensaverFile()
                    }
                    syncHistory = syncPrefs.loadSyncHistory()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    starterCoverError = e.message ?: localizedContext.getString(R.string.starter_error_create_failed)
                } finally {
                    isCreatingStarterCover = false
                }
            }
        } else if (!fileStatus.exists && !starterCoverReady) {
            runInitialCoverCreation()
        }
    }

    LaunchedEffect(currentUuid, refreshSignal) {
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
    }

    LaunchedEffect(
        bookResult,
        renderConfig.scaleMode,
        renderConfig.marginColor,
        renderConfig.canvasOrientation,
        renderConfig.fallbackScaleMode,
        renderConfig.fallbackMarginColor,
        renderConfig.fallbackCanvasOrientation,
        renderConfig.fallbackMode,
        renderConfig.hasCustomWallpaper,
        renderConfig.customWallpaperRevision,
        renderConfig.einkEnhancementEnabled,
        forceFallbackPreview,
        selectedLanguageCode,
        hasPermission,
        grantedBookFolders,
        profile.panelWidth,
        profile.panelHeight,
        profile.isColorEink,
        previewReloadNonce
    ) {
        val requestId = ++previewRequestId
        val book = (bookResult as? BookQueryResult.Success)?.book
        if (book == null || !hasPermission) {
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

        val illustratedSourceKey = "${book.uuid}|${book.nativeAbsolutePath}|${book.coverImagePath.orEmpty()}|${book.lastAccessMillis}|${profile.panelWidth}x${profile.panelHeight}|$previewReloadNonce"
        val isKnownCoverless = knownCoverlessSourceKey == illustratedSourceKey
        if (cachedFallbackBookKey != illustratedSourceKey) {
            cachedFallbackResults.clear()
            activeFallbackCacheKey = null
            cachedFallbackBookKey = illustratedSourceKey
        }
        val isShowingCustomWallpaper = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
            (forceFallbackPreview || isKnownCoverless || renderedResult?.isFallback == true)
        val sourceKey = "${book.uuid}|$forceFallbackPreview|$isShowingCustomWallpaper|${renderConfig.fallbackMode}|${renderConfig.hasCustomWallpaper}|${renderConfig.customWallpaperRevision}"
        val isNewSource = sourceKey != lastRenderedSourceKey

        val coverlessIllustrationKey = "$illustratedSourceKey|${renderConfig.fallbackMode}|${renderConfig.fallbackMarginColor}|${renderConfig.fallbackCanvasOrientation}|${renderConfig.hasCustomWallpaper}|${renderConfig.customWallpaperRevision}|$selectedLanguageCode"
        val effectiveKnownAuthor = if (isKnownCoverless) {
            knownCoverlessAuthor
        } else {
            cachedIllustrationResult
                ?.takeIf { cachedIllustrationKey?.startsWith("${book.uuid}|") == true }
                ?.extractedAuthor
        }
        val buildFallbackCacheKey: (String?) -> String = { author ->
            if (renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER && renderConfig.hasCustomWallpaper) {
                "$illustratedSourceKey|CUSTOM_WALLPAPER|${renderConfig.customWallpaperRevision}"
            } else {
                "$illustratedSourceKey|TYPOGRAPHIC|${book.title}|${author.orEmpty()}|${renderConfig.effectiveTypographicMarginColor()}|${renderConfig.fallbackCanvasOrientation}|$selectedLanguageCode"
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
                knownFallbackAuthor = if (shouldForceFallback) effectiveKnownAuthor else null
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
                    knownCoverlessSourceKey = illustratedSourceKey
                    knownCoverlessAuthor = result.extractedAuthor
                    val resolvedKey = buildFallbackCacheKey(result.extractedAuthor)
                    putFallbackCache(resolvedKey, result)
                    activeFallbackCacheKey = resolvedKey
                    cachedIllustrationKey = coverlessIllustrationKey
                    cachedIllustrationResult = result
                } else {
                    if (knownCoverlessSourceKey == illustratedSourceKey) {
                        knownCoverlessSourceKey = null
                        knownCoverlessAuthor = null
                    }
                    activeFallbackCacheKey = null
                    cachedIllustrationKey = illustratedSourceKey
                    cachedIllustrationResult = result
                }
            } else {
                if (knownCoverlessSourceKey == illustratedSourceKey) {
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
            if (previewRequestId == requestId) {
                isRenderingPreview = false
            }
        }
    }

    val activeProgressSignature = activeBook?.let {
        ScreensaverPipeline.computeProgressSignature(it.readingProgress, renderConfig)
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
        (activeBookIllustrationResult?.isFallback == true ||
            (!forceFallbackPreview && renderedResult?.isFallback == true))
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
        isCustomWallpaperActive,
        isCustomWallpaperPreview,
        cropOffsetX,
        cropOffsetY,
        savedBookCropOffset,
        savedWallpaperCropOffset,
        rotationDegrees,
        savedBookRotation,
        savedWallpaperRotation
    ) {
        if (syncMetaResult != null && activeBook != null) {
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
                sidecarSize = syncMetaResult.sidecarFileSize
            )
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
        isSyncing = isSyncing,
        isNotOwnerConflict = (lastSyncOutcome as? ScreensaverSyncOutcome.Error)?.isNotOwnerError == true ||
                starterCoverIsNotOwner,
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
        isCrashReportingSupported = CrashReporter.isSupported,
        isCrashReportingEnabled = isCrashReportingEnabled,
        readerSourceStatuses = readerSourceStatuses,
        missingBookFolderPath = missingBookFolderPath,
        isUsageAccessSupported = foregroundDetector.isSupportedOnFlavor,
        isUsageAccessGranted = isUsageAccessGranted,
        isUsageAccessTieBreakerEnabled = isUsageAccessTieBreakerEnabled
    )

    val updateRenderedTransform: (Float, Float, Int) -> Unit = { nextCropX, nextCropY, nextRotation ->
        val currentRendered = renderedResult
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
                        renderConfig
                    ),
                    rotationDegrees = nextRotation,
                    sidecarCoverPath = currentRendered.sidecarCoverPath,
                    sidecarLastModified = currentRendered.sidecarFileLastModified,
                    sidecarSize = currentRendered.sidecarFileSize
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

    val callbacks = BookCoverCallbacks(
        onRefresh = {
            cachedIllustrationKey = null
            cachedIllustrationResult = null
            cachedFallbackResults.clear()
            cachedFallbackBookKey = null
            activeFallbackCacheKey = null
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
            if (isAppEnabled && isAutoSyncEnabled && activeBook != null && hasPermission && !isCustomWallpaperFallback) {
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
                                    updatedConfig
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
            if (!forceFallbackPreview &&
                !isActiveBookCoverless &&
                renderedResult?.isFallback != true &&
                mode == FallbackMode.CUSTOM_WALLPAPER &&
                !renderConfig.hasCustomWallpaper
            ) {
                forceFallbackPreview = true
            }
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
            starterCoverReady = fileStatus.exists
            starterSyncedFromBook = false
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
            if (storageAccessor.flavorName == "play") {
                pendingSafFolderSourceId = sourceId
                val initialUri = suggestedPath?.let { SafStorageAccessor.buildSuggestedInitialUri(it) }
                    ?: DocumentsContract.buildDocumentUri(
                        "com.android.externalstorage.documents",
                        "primary:Books"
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
                        runInitialCoverCreation()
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
                                sideButtonScrollEvent = SideButtonScrollEvent(
                                    id = sideButtonScrollSeq,
                                    direction = if (isUp) -1 else 1
                                )
                                true
                            }
                            SideButtonAction.SWITCH_TABS -> {
                                showFullscreenPreview = false
                                selectedTab = if (isUp) BookCoverTab.COVER else BookCoverTab.SETTINGS
                                true
                            }
                            SideButtonAction.ROTATE_COVER -> {
                                if (selectedTab == BookCoverTab.COVER && isCoverRotatable(uiState)) {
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

            Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    containerColor = EinkWhite,
                    topBar = {
                        BookCoverTopBar(
                            isAppEnabled = isAppEnabled,
                            onToggleAppEnabled = { onToggleAppEnabled(!isAppEnabled) },
                            hasAvailableUpdate = availableUpdate != null,
                            updateBadgeProgressPercent = downloadingProgress,
                            onOpenUpdateModal = { showUpdateModal = true }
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
                    ) {
                        when (selectedTab) {
                            BookCoverTab.COVER -> CoverScreen(
                                state = uiState,
                                callbacks = callbacks,
                                sideButtonScrollEvent = sideButtonScrollEvent,
                                onOpenFullscreen = { showFullscreenPreview = true }
                            )
                            BookCoverTab.SETTINGS -> SettingsScreen(
                                state = uiState,
                                callbacks = callbacks,
                                sideButtonScrollEvent = sideButtonScrollEvent,
                                openReadingAppsSignal = openReadingAppsSignal,
                                resetToRootSignal = settingsResetSignal
                            )
                        }
                    }
                }

                if (showFullscreenPreview &&
                    renderedResult != null &&
                    renderedResult?.accessDeniedPath == null &&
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
