package com.booxcover.app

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
import com.booxcover.app.data.BookQueryResult
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.extractor.BitmapDecodeUtils
import com.booxcover.app.hardware.DeviceProfileResolver
import com.booxcover.app.localization.AppLocalization
import com.booxcover.app.pipeline.InitialCoverResult
import com.booxcover.app.pipeline.RenderedScreensaverResult
import com.booxcover.app.pipeline.ScreensaverPipeline
import com.booxcover.app.pipeline.ScreensaverSyncOutcome
import com.booxcover.app.preferences.FallbackMode
import com.booxcover.app.preferences.ScaleMode
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.renderer.EinkCanvasRenderer
import com.booxcover.app.service.AutoSyncControllerFactory
import com.booxcover.app.service.BooxOptimizationLauncher
import com.booxcover.app.storage.SafStorageAccessor
import com.booxcover.app.storage.StorageAccessor
import com.booxcover.app.telemetry.CrashReporter
import com.booxcover.app.ui.components.BooxCoverBottomBar
import com.booxcover.app.ui.components.BooxCoverTab
import com.booxcover.app.ui.components.BooxCoverTopBar
import com.booxcover.app.ui.screens.BooxCoverCallbacks
import com.booxcover.app.ui.screens.BooxCoverUiState
import com.booxcover.app.ui.screens.CoverScreen
import com.booxcover.app.ui.screens.FullscreenPreviewOverlay
import com.booxcover.app.ui.screens.OnboardingScreen
import com.booxcover.app.ui.screens.SettingsScreen
import com.booxcover.app.ui.screens.WallpaperSignalState
import com.booxcover.app.ui.theme.EinkWhite
import com.booxcover.app.updates.GithubUpdateChecker
import com.booxcover.app.updates.UpdateCheckState
import com.booxcover.app.writer.BooxScreensaverLauncher
import com.booxcover.app.writer.ScreensaverFileStatus
import com.booxcover.app.writer.ScreensaverWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileInputStream

@Composable
fun BooxCoverApp(
    storageAccessor: StorageAccessor,
    neoReaderRepository: NeoReaderRepository,
    refreshSignal: Int,
    openSettingsDirectly: Boolean,
    appUiScale: Float,
    onAppUiScaleChanged: (Float) -> Unit,
    onSettingsRouteConsumed: () -> Unit,
    onAppEnabledChanged: (Boolean) -> Unit,
    onRequestGithubPermissions: () -> Unit,
    onOpenLegacyUi: () -> Unit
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

    var selectedTab by rememberSaveable { mutableStateOf(if (openSettingsDirectly) BooxCoverTab.SETTINGS else BooxCoverTab.COVER) }
    var showOnboarding by rememberSaveable {
        mutableStateOf(!openSettingsDirectly && !syncPrefs.hasCompletedOnboarding)
    }
    var openedOnboardingFromSettings by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openSettingsDirectly) {
        if (openSettingsDirectly) {
            showOnboarding = false
            selectedTab = BooxCoverTab.SETTINGS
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
    var cachedFallbackKey by remember { mutableStateOf<String?>(null) }
    var cachedFallbackResult by remember { mutableStateOf<RenderedScreensaverResult?>(null) }
    val currentWallpaperModified = remember(renderConfig.hasCustomWallpaper, renderConfig.customWallpaperRevision) {
        syncPrefs.getCustomWallpaperLastModified()
    }

    val currentUuid = (bookResult as? BookQueryResult.Success)?.book?.uuid
    val isCustomWallpaperPreview = forceFallbackPreview && renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER
    val isCustomWallpaperActive = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
        (forceFallbackPreview || renderedResult?.isFallback == true)

    val initialDefaultCrop = remember { syncPrefs.getDefaultCropOffset() }
    var cropOffsetX by remember { mutableFloatStateOf(initialDefaultCrop.first) }
    var cropOffsetY by remember { mutableFloatStateOf(initialDefaultCrop.second) }
    var savedBookCropOffset by remember { mutableStateOf(initialDefaultCrop) }
    var savedWallpaperCropOffset by remember { mutableStateOf(syncPrefs.getWallpaperCropOffset()) }
    var lastRenderedSourceKey by remember { mutableStateOf<String?>(null) }
    var previewRequestId by remember { mutableIntStateOf(0) }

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
    var lastSyncOutcome by remember { mutableStateOf<ScreensaverSyncOutcome?>(null) }

    var isAppEnabled by remember { mutableStateOf(syncPrefs.isAppEnabled) }
    var isAutoSyncEnabled by remember { mutableStateOf(syncPrefs.isAutoSyncEnabled) }
    var isBatteryOptimizedWhitelisted by remember {
        mutableStateOf(BooxOptimizationLauncher.isIgnoringBatteryOptimizations(baseContext))
    }
    var isNaviBallSyncEnabled by remember {
        mutableStateOf(syncPrefs.isNaviBallQuickSyncEnabled)
    }
    var isQuickTileAdded by remember { mutableStateOf(syncPrefs.isQuickTileAdded) }
    var isCrashReportingEnabled by remember { mutableStateOf(syncPrefs.isCrashReportingEnabled) }
    var updateCheckState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
    var starterThumbnail by remember { mutableStateOf<Bitmap?>(null) }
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

    LaunchedEffect(showOnboarding, fileStatus.exists, fileStatus.fileSizeBytes, starterCoverReady, starterSyncedFromBook) {
        starterThumbnail = if (showOnboarding && (fileStatus.exists || starterCoverReady)) {
            withContext(Dispatchers.IO) {
                screensaverWriter.loadThumbnailBitmap(sampleSize = 8)
            }
        } else {
            null
        }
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

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasPermission = storageAccessor.hasStoragePermission()
        permissionSummary = storageAccessor.getPermissionSummary()
        grantedBookFolders = (storageAccessor as? SafStorageAccessor)?.getGrantedFolders().orEmpty()
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                baseContext.contentResolver.takePersistableUriPermission(treeUri, flags)
                (storageAccessor as? SafStorageAccessor)?.addTreeUri(treeUri)
                hasPermission = storageAccessor.hasStoragePermission()
                permissionSummary = storageAccessor.getPermissionSummary()
                grantedBookFolders = (storageAccessor as? SafStorageAccessor)?.getGrantedFolders().orEmpty()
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
            autoSyncController.start()
            isAutoSyncEnabled = true
            val msg = localizedContext.getString(
                if (isAppEnabled) R.string.toast_autosync_enabled else R.string.toast_autosync_enabled_paused
            )
            Toast.makeText(localizedContext, msg, Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(
                localizedContext,
                localizedContext.getString(R.string.toast_notification_perm_required),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    var activeToggleToast by remember { mutableStateOf<Toast?>(null) }
    val showToggleToast: (String) -> Unit = { message ->
        activeToggleToast?.cancel()
        activeToggleToast = Toast.makeText(localizedContext, message, Toast.LENGTH_SHORT).also {
            it.show()
        }
    }

    val onToggleAppEnabled: (Boolean) -> Unit = { enable ->
        syncPrefs.isAppEnabled = enable
        isAppEnabled = enable
        if (enable) {
            if (isAutoSyncEnabled && autoSyncController.isSupported && !autoSyncController.isRunning) {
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
                autoSyncController.start()
                isAutoSyncEnabled = true
                val msg = localizedContext.getString(
                    if (isAppEnabled) R.string.toast_autosync_enabled else R.string.toast_autosync_enabled_paused
                )
                showToggleToast(msg)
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
            isSyncing = true
            coroutineScope.launch {
                try {
                    val activeIllustration = if (cachedIllustrationKey?.startsWith("${book.uuid}|") == true) {
                        cachedIllustrationResult
                    } else {
                        null
                    }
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
                    if (isCoverlessCustomWallpaper) {
                        syncPrefs.setWallpaperCropOffset(syncCropX, syncCropY)
                        savedWallpaperCropOffset = syncCropX to syncCropY
                    } else if (!isCustomWallpaperPreview) {
                        syncPrefs.setCropOffset(book.uuid, syncCropX, syncCropY, updateDefault = true)
                        savedBookCropOffset = syncCropX to syncCropY
                    }
                    val outcome = screensaverPipeline.syncActiveBook(
                        storageAccessor = storageAccessor,
                        book = book,
                        config = renderConfig,
                        profile = profile,
                        skipIfAlreadyInSync = false,
                        cropOffsetX = syncCropX,
                        cropOffsetY = syncCropY,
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
                            val effectiveScaleMode = renderConfig.effectiveScaleMode(outcome.renderedMetadata.isFallback)
                            val placement = EinkCanvasRenderer.computeDestinationRect(
                                srcWidth = outcome.renderedMetadata.originalWidth,
                                srcHeight = outcome.renderedMetadata.originalHeight,
                                dstWidth = profile.panelWidth,
                                dstHeight = profile.panelHeight,
                                scaleMode = effectiveScaleMode
                            )
                            val slackX = kotlin.math.abs(profile.panelWidth - placement.width)
                            val slackY = kotlin.math.abs(profile.panelHeight - placement.height)
                            val isVerticalAxis = slackY >= slackX
                            val activeVal = if (isVerticalAxis) syncCropY else syncCropX
                            val modeLabel = localizedContext.getString(
                                if (effectiveScaleMode == ScaleMode.FIT_CENTER) {
                                    R.string.sync_toast_mode_fit
                                } else {
                                    R.string.sync_toast_mode_fill
                                }
                            )
                            val alignName = if (slackX < 2f && slackY < 2f) {
                                modeLabel
                            } else {
                                val posLabel = localizedContext.getString(
                                    when {
                                        activeVal <= 0.05f -> if (isVerticalAxis) R.string.sync_toast_pos_top else R.string.sync_toast_pos_left
                                        activeVal >= 0.95f -> if (isVerticalAxis) R.string.sync_toast_pos_bottom else R.string.sync_toast_pos_right
                                        else -> R.string.sync_toast_pos_center
                                    }
                                )
                                localizedContext.getString(R.string.sync_toast_mode_pos_format, modeLabel, posLabel)
                            }
                            Toast.makeText(
                                localizedContext,
                                localizedContext.getString(R.string.toast_screensaver_saved, alignName),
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
        hasPermission = storageAccessor.hasStoragePermission()
        permissionSummary = storageAccessor.getPermissionSummary()
        grantedBookFolders = (storageAccessor as? SafStorageAccessor)?.getGrantedFolders().orEmpty()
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
        isNaviBallSyncEnabled = syncPrefs.isNaviBallQuickSyncEnabled
        isQuickTileAdded = syncPrefs.isQuickTileAdded
        isCrashReportingEnabled = syncPrefs.isCrashReportingEnabled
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
                    if ((lastSyncOutcome as? ScreensaverSyncOutcome.Error)?.isNotOwnerError == true) {
                        lastSyncOutcome = null
                    }
                }
                bookResult = if (currentHasPermission) {
                    neoReaderRepository.queryActiveBook()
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
        if (hasPermission && bookResult !is BookQueryResult.Success) {
            bookResult = neoReaderRepository.queryActiveBook()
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
                        is InitialCoverResult.AlreadyExists -> {
                            starterCoverReady = true
                            starterSyncedFromBook = false
                            if ((lastSyncOutcome as? ScreensaverSyncOutcome.Error)?.isNotOwnerError == true) {
                                lastSyncOutcome = null
                            }
                        }
                        is InitialCoverResult.GeneratedFromBook -> {
                            starterCoverReady = true
                            starterSyncedFromBook = true
                            if ((lastSyncOutcome as? ScreensaverSyncOutcome.Error)?.isNotOwnerError == true) {
                                lastSyncOutcome = null
                            }
                        }
                        is InitialCoverResult.GeneratedStarter -> {
                            starterCoverReady = true
                            starterSyncedFromBook = false
                            if ((lastSyncOutcome as? ScreensaverSyncOutcome.Error)?.isNotOwnerError == true) {
                                lastSyncOutcome = null
                            }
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
            // On cold launch or while refreshData() is already querying NeoReader, avoid firing a duplicate query
            val queried = if (isInitialLaunch || isRefreshing) {
                bookResult
            } else {
                neoReaderRepository.queryActiveBook().also { bookResult = it }
            }
            val book = (queried as? BookQueryResult.Success)?.book
            if (showOnboarding && book != null && !isCreatingStarterCover) {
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
            }
            if (showOnboarding && book != null && !isCreatingStarterCover) {
                isCreatingStarterCover = true
                starterCoverAttempted = true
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
                } finally {
                    isCreatingStarterCover = false
                }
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
        fileStatus.exists
    ) {
        if (showOnboarding &&
            hasPermission &&
            bookResult != null &&
            !isRefreshing &&
            !fileStatus.exists &&
            !starterCoverReady &&
            !isCreatingStarterCover &&
            !starterCoverAttempted
        ) {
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
    }

    LaunchedEffect(
        bookResult,
        renderConfig.scaleMode,
        renderConfig.marginColor,
        renderConfig.fallbackScaleMode,
        renderConfig.fallbackMarginColor,
        renderConfig.fallbackMode,
        renderConfig.hasCustomWallpaper,
        renderConfig.customWallpaperRevision,
        forceFallbackPreview,
        selectedLanguageCode,
        hasPermission,
        profile.panelWidth,
        profile.panelHeight
    ) {
        val requestId = ++previewRequestId
        val book = (bookResult as? BookQueryResult.Success)?.book
        if (book == null || !hasPermission) {
            lastRenderedSourceKey = null
            renderedResult = null
            cachedIllustrationKey = null
            cachedIllustrationResult = null
            cachedFallbackKey = null
            cachedFallbackResult = null
            isRenderingPreview = false
            return@LaunchedEffect
        }

        val isShowingCustomWallpaper = renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER &&
            (forceFallbackPreview || renderedResult?.isFallback == true)
        val sourceKey = "${book.uuid}|$forceFallbackPreview|$isShowingCustomWallpaper|${renderConfig.fallbackMode}|${renderConfig.hasCustomWallpaper}|${renderConfig.customWallpaperRevision}"
        val isNewSource = sourceKey != lastRenderedSourceKey

        val illustrationKey = "${book.uuid}|${book.nativeAbsolutePath}|${book.lastAccessMillis}|${renderConfig.scaleMode}|${renderConfig.marginColor}|${renderConfig.fallbackMode}|${renderConfig.fallbackScaleMode}|${renderConfig.fallbackMarginColor}|${renderConfig.hasCustomWallpaper}|${renderConfig.customWallpaperRevision}|$selectedLanguageCode|${profile.panelWidth}x${profile.panelHeight}"
        val fallbackKey = "${book.uuid}|${book.title}|${book.lastAccessMillis}|${renderConfig.fallbackMode}|${renderConfig.fallbackScaleMode}|${renderConfig.fallbackMarginColor}|${renderConfig.hasCustomWallpaper}|${renderConfig.customWallpaperRevision}|$selectedLanguageCode|${profile.panelWidth}x${profile.panelHeight}"

        if (!forceFallbackPreview && cachedIllustrationKey == illustrationKey && cachedIllustrationResult != null) {
            val cached = cachedIllustrationResult!!
            if (isNewSource) {
                val useWallpaperCrop = cached.isFallback &&
                    renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER
                val (savedX, savedY) = if (useWallpaperCrop) {
                    syncPrefs.getWallpaperCropOffset().also { savedWallpaperCropOffset = it }
                } else {
                    syncPrefs.getCropOffset(book.uuid).also { savedBookCropOffset = it }
                }
                cropOffsetX = savedX
                cropOffsetY = savedY
            }
            lastRenderedSourceKey = sourceKey
            renderedResult = cached
            isRenderingPreview = false
            return@LaunchedEffect
        }
        if (forceFallbackPreview && cachedFallbackKey == fallbackKey && cachedFallbackResult != null) {
            if (isNewSource) {
                val (savedX, savedY) = if (isCustomWallpaperPreview) {
                    syncPrefs.getWallpaperCropOffset().also { savedWallpaperCropOffset = it }
                } else {
                    syncPrefs.getCropOffset(book.uuid).also { savedBookCropOffset = it }
                }
                cropOffsetX = savedX
                cropOffsetY = savedY
            }
            lastRenderedSourceKey = sourceKey
            renderedResult = cachedFallbackResult
            isRenderingPreview = false
            return@LaunchedEffect
        }

        isRenderingPreview = true
        try {
            val result = screensaverPipeline.renderForPreview(
                storageAccessor = storageAccessor,
                book = book,
                config = renderConfig,
                profile = profile,
                forceFallback = forceFallbackPreview,
                cropOffsetX = if (isNewSource) null else cropOffsetX,
                cropOffsetY = if (isNewSource) null else cropOffsetY
            )
            // Update crop offset and rendered image together in the same frame so the
            // old image never visibly shifts before the new image appears.
            if (isNewSource) {
                cropOffsetX = result.cropOffsetX
                cropOffsetY = result.cropOffsetY
                if (result.isFallback && renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER) {
                    savedWallpaperCropOffset = result.cropOffsetX to result.cropOffsetY
                } else if (!forceFallbackPreview) {
                    savedBookCropOffset = result.cropOffsetX to result.cropOffsetY
                }
            }
            lastRenderedSourceKey = sourceKey
            renderedResult = result
            if (forceFallbackPreview) {
                cachedFallbackKey = fallbackKey
                cachedFallbackResult = result
            } else {
                cachedIllustrationKey = illustrationKey
                cachedIllustrationResult = result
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

    val activeBook = (bookResult as? BookQueryResult.Success)?.book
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
        renderConfig,
        currentWallpaperModified,
        profile.panelWidth,
        profile.panelHeight,
        activeProgressSignature,
        isCoverlessCustomWallpaperSync,
        isCustomWallpaperActive,
        isCustomWallpaperPreview,
        cropOffsetX,
        cropOffsetY,
        savedBookCropOffset,
        savedWallpaperCropOffset
    ) {
        if (syncMetaResult != null && activeBook != null) {
            val (targetCropX, targetCropY) = when {
                isCoverlessCustomWallpaperSync -> {
                    if (isCustomWallpaperActive) cropOffsetX to cropOffsetY else savedWallpaperCropOffset
                }
                isCustomWallpaperPreview -> savedBookCropOffset
                else -> cropOffsetX to cropOffsetY
            }
            ScreensaverPipeline.computeCacheKey(
                uuid = activeBook.uuid,
                filePath = activeBook.nativeAbsolutePath,
                fileLastModified = syncMetaResult.sourceFileLastModified,
                fileSize = syncMetaResult.sourceFileSize,
                scaleMode = renderConfig.scaleMode,
                marginColor = renderConfig.marginColor,
                fallbackMode = renderConfig.fallbackMode,
                customWallpaperModified = currentWallpaperModified,
                panelWidth = profile.panelWidth,
                panelHeight = profile.panelHeight,
                forceFallback = false,
                cropOffsetX = targetCropX.coerceIn(0f, 1f),
                cropOffsetY = targetCropY.coerceIn(0f, 1f),
                fallbackScaleMode = renderConfig.fallbackScaleMode,
                fallbackMarginColor = renderConfig.fallbackMarginColor,
                progressSignature = activeProgressSignature,
                customWallpaperRevision = renderConfig.customWallpaperRevision
            )
        } else {
            null
        }
    }
    val computedIsInSync = targetSyncedCacheKey != null &&
        targetSyncedCacheKey == syncHistory.lastSyncedCacheKey &&
        fileStatus.exists &&
        fileStatus.fileSizeBytes > 0L

    val uiState = BooxCoverUiState(
        isAppEnabled = isAppEnabled,
        profile = profile,
        hasPermission = hasPermission,
        permissionSummary = permissionSummary,
        storageFlavor = storageAccessor.flavorName,
        bookResult = bookResult,
        isRefreshing = isRefreshing,
        renderConfig = renderConfig,
        forceFallbackPreview = forceFallbackPreview,
        renderedResult = renderedResult,
        isRenderingPreview = isRenderingPreview,
        cropOffsetX = cropOffsetX,
        cropOffsetY = cropOffsetY,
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
        isAutoSyncSupported = autoSyncController.isSupported,
        isAutoSyncEnabled = isAutoSyncEnabled,
        isBatteryOptimizedWhitelisted = isBatteryOptimizedWhitelisted,
        isNaviBallSyncEnabled = isNaviBallSyncEnabled,
        isQuickTileAdded = isQuickTileAdded,
        grantedBookFolders = grantedBookFolders,
        selectedLanguageCode = selectedLanguageCode,
        appUiScale = appUiScale,
        updateCheckState = updateCheckState,
        isCrashReportingSupported = CrashReporter.isSupported,
        isCrashReportingEnabled = isCrashReportingEnabled
    )

    val callbacks = BooxCoverCallbacks(
        onRefresh = {
            cachedIllustrationKey = null
            cachedFallbackKey = null
            screensaverPipeline.clearPreviewCache()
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
            val currentRendered = renderedResult
            val book = (bookResult as? BookQueryResult.Success)?.book
            if (currentRendered != null && book != null) {
                val updated = currentRendered.copy(
                    cropOffsetX = clampedX,
                    cropOffsetY = clampedY,
                    cacheKey = ScreensaverPipeline.computeCacheKey(
                        uuid = book.uuid,
                        filePath = book.nativeAbsolutePath,
                        fileLastModified = currentRendered.sourceFileLastModified,
                        fileSize = currentRendered.sourceFileSize,
                        scaleMode = renderConfig.scaleMode,
                        marginColor = renderConfig.marginColor,
                        fallbackMode = renderConfig.fallbackMode,
                        customWallpaperModified = currentWallpaperModified,
                        panelWidth = profile.panelWidth,
                        panelHeight = profile.panelHeight,
                        forceFallback = forceFallbackPreview,
                        cropOffsetX = clampedX,
                        cropOffsetY = clampedY,
                        fallbackScaleMode = renderConfig.fallbackScaleMode,
                        fallbackMarginColor = renderConfig.fallbackMarginColor,
                        progressSignature = ScreensaverPipeline.computeProgressSignature(
                            book.readingProgress,
                            renderConfig
                        ),
                        customWallpaperRevision = renderConfig.customWallpaperRevision
                    )
                )
                renderedResult = updated
                if (forceFallbackPreview) {
                    cachedFallbackResult = updated
                } else {
                    cachedIllustrationResult = updated
                }
            }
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
        onFallbackModeChange = { mode ->
            syncPrefs.setFallbackMode(mode)
            renderConfig = syncPrefs.loadConfig()
            if (!forceFallbackPreview && mode == FallbackMode.CUSTOM_WALLPAPER && !renderConfig.hasCustomWallpaper) {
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
            if (showOnboarding) {
                openedBooxWallpaperPending = true
            }
            BooxScreensaverLauncher.openScreensaverSettings(localizedContext)
        },
        onOpenBatteryWhitelist = {
            BooxOptimizationLauncher.openBatteryOptimizationSettings(localizedContext)
        },
        onOpenBooxAppManagement = {
            if (!showOnboarding) {
                syncPrefs.resumeSettingsOnLaunch = true
            }
            if (!BooxOptimizationLauncher.openBooxAppManagement(localizedContext)) {
                syncPrefs.resumeSettingsOnLaunch = false
                Toast.makeText(
                    localizedContext,
                    localizedContext.getString(R.string.toast_boox_app_mgmt_fallback),
                    Toast.LENGTH_LONG
                ).show()
            }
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
            showOnboarding = true
        },
        onRemoveSafFolder = { uri ->
            (storageAccessor as? SafStorageAccessor)?.removeTreeUri(uri)
            hasPermission = storageAccessor.hasStoragePermission()
            permissionSummary = storageAccessor.getPermissionSummary()
            grantedBookFolders = (storageAccessor as? SafStorageAccessor)?.getGrantedFolders().orEmpty()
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
                updateCheckState = UpdateCheckState.Checking
                coroutineScope.launch {
                    val result = GithubUpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME, localizedContext)
                    updateCheckState = result
                    when (result) {
                        is UpdateCheckState.UpToDate -> {
                            Toast.makeText(
                                localizedContext,
                                localizedContext.getString(R.string.toast_update_up_to_date, result.currentVersion),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        is UpdateCheckState.UpdateAvailable -> {
                            Toast.makeText(
                                localizedContext,
                                localizedContext.getString(R.string.toast_update_available, result.latestTag),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        is UpdateCheckState.Error -> {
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
        onVersionBadgeTap = {
            val now = System.currentTimeMillis()
            if (now - lastDevTapMillis > 2500L) {
                devTapCount = 0
            }
            lastDevTapMillis = now
            devTapCount++
            if (devTapCount in 3..4) {
                val remaining = 5 - devTapCount
                Toast.makeText(
                    localizedContext,
                    localizedContext.resources.getQuantityString(
                        R.plurals.toast_legacy_ui_tap_remaining,
                        remaining,
                        remaining
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            } else if (devTapCount >= 5) {
                devTapCount = 0
                onOpenLegacyUi()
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
                showOnboarding = false
            }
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
                onFinishOnboarding = closeOnboarding,
                onSkipOnboarding = closeOnboarding,
                allowBackToCaller = openedOnboardingFromSettings
            )
        } else {
            var showFullscreenPreview by rememberSaveable { mutableStateOf(false) }

            Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    containerColor = EinkWhite,
                    topBar = {
                        BooxCoverTopBar(
                            isAppEnabled = isAppEnabled,
                            onToggleAppEnabled = { onToggleAppEnabled(!isAppEnabled) }
                        )
                    },
                    bottomBar = {
                        BooxCoverBottomBar(
                            selectedTab = selectedTab,
                            onTabSelected = { tab ->
                                if (tab != BooxCoverTab.COVER) {
                                    showFullscreenPreview = false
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
                            BooxCoverTab.COVER -> CoverScreen(
                                state = uiState,
                                callbacks = callbacks,
                                onOpenFullscreen = { showFullscreenPreview = true }
                            )
                            BooxCoverTab.SETTINGS -> SettingsScreen(
                                state = uiState,
                                callbacks = callbacks
                            )
                        }
                    }
                }

                if (showFullscreenPreview && renderedResult != null && selectedTab == BooxCoverTab.COVER) {
                    FullscreenPreviewOverlay(
                        state = uiState,
                        callbacks = callbacks,
                        onDismiss = { showFullscreenPreview = false }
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
