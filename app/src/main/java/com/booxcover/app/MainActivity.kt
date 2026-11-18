package com.booxcover.app

import android.Manifest
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toDrawable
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
import com.booxcover.app.service.QuickSyncTileService
import com.booxcover.app.service.SyncTrampolineActivity
import com.booxcover.app.storage.SafStorageAccessor
import com.booxcover.app.storage.StorageAccessor
import com.booxcover.app.storage.StorageAccessorFactory
import com.booxcover.app.telemetry.BatterySessionMonitor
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
import com.booxcover.app.ui.theme.EinkTheme
import com.booxcover.app.ui.theme.EinkWhite
import com.booxcover.app.updates.GithubUpdateChecker
import com.booxcover.app.updates.UpdateCheckState
import com.booxcover.app.writer.BooxScreensaverLauncher
import com.booxcover.app.writer.ScreensaverWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileInputStream

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_UI = "extra_open_ui"
        const val ACTION_OPEN_SETTINGS = "com.booxcover.app.action.OPEN_SETTINGS"
        private const val KEY_EXPOSED_TO_RECENTS = "exposed_to_recents"
    }

    private enum class LaunchRoute { QUICK_SYNC, SETTINGS, NORMAL }

    private lateinit var storageAccessor: StorageAccessor
    private lateinit var neoReaderRepository: NeoReaderRepository

    private val refreshTrigger = mutableIntStateOf(0)
    private val openSettingsDirectly = mutableStateOf(false)
    private var hasBeenExposedToRecents: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            when (resolveLaunchRoute(intent)) {
                LaunchRoute.QUICK_SYNC -> {
                    launchHeadlessNaviBallSyncAndFinish()
                    return
                }
                LaunchRoute.SETTINGS -> openSettingsDirectly.value = true
                LaunchRoute.NORMAL -> {
                    if (SyncPreferences(this).consumeResumeSettingsOnLaunch()) {
                        openSettingsDirectly.value = true
                    }
                }
            }
        }

        storageAccessor = StorageAccessorFactory.create(this)
        neoReaderRepository = NeoReaderRepository(this)
        enableOpaqueUiWindow()
        val initialAppEnabled = SyncPreferences(this).isAppEnabled
        hasBeenExposedToRecents =
            savedInstanceState?.getBoolean(KEY_EXPOSED_TO_RECENTS) == true || !initialAppEnabled
        updateRecentsExclusion(initialAppEnabled)

        setContent {
            var appUiScale by remember { mutableFloatStateOf(SyncPreferences(this).appUiScale) }
            EinkTheme(userUiScale = appUiScale) {
                BooxCoverApp(
                    storageAccessor = storageAccessor,
                    neoReaderRepository = neoReaderRepository,
                    refreshSignal = refreshTrigger.intValue,
                    openSettingsDirectly = openSettingsDirectly.value,
                    appUiScale = appUiScale,
                    onAppUiScaleChanged = { newScale ->
                        appUiScale = newScale
                    },
                    onSettingsRouteConsumed = { openSettingsDirectly.value = false },
                    onAppEnabledChanged = { enabled, isSettingsTab ->
                        updateRecentsExclusion(
                            excludeFromRecents = enabled,
                            recreateIfExposed = enabled,
                            openSettings = isSettingsTab
                        )
                    },
                    onRequestGithubPermissions = { requestGithubStoragePermission() },
                    onOpenLegacyUi = {
                        startActivity(Intent(this, LegacyUiActivity::class.java))
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        when (resolveLaunchRoute(intent)) {
            LaunchRoute.QUICK_SYNC -> launchHeadlessNaviBallSyncAndFinish()
            LaunchRoute.SETTINGS -> openSettingsDirectly.value = true
            LaunchRoute.NORMAL -> Unit
        }
    }

    private fun isSettingsIntent(intent: Intent?): Boolean {
        val action = intent?.action
        return action == ACTION_OPEN_SETTINGS ||
            action == TileService.ACTION_QS_TILE_PREFERENCES ||
            action == Intent.ACTION_APPLICATION_PREFERENCES ||
            intent?.getBooleanExtra(EXTRA_OPEN_UI, false) == true
    }

    private fun resolveLaunchRoute(intent: Intent?): LaunchRoute {
        if (isSettingsIntent(intent)) return LaunchRoute.SETTINGS
        // Boox NaviBall "Open App" starts MainActivity directly with no action and no category,
        // whereas the App Drawer sends ACTION_MAIN + CATEGORY_LAUNCHER.
        val isNaviBallLaunch =
            intent?.action == null &&
                intent?.categories.isNullOrEmpty() &&
                intent?.hasExtra(QuickSyncTileService.EXTRA_HIGHLIGHT_CARD) != true
        if (!isNaviBallLaunch) return LaunchRoute.NORMAL

        val prefs = SyncPreferences(this)
        return if (prefs.isNaviBallQuickSyncEnabled) LaunchRoute.QUICK_SYNC else LaunchRoute.NORMAL
    }

    private fun enableOpaqueUiWindow() {
        window.setBackgroundDrawable(Color.WHITE.toDrawable())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setTranslucent(false)
        }
    }

    private fun updateRecentsExclusion(
        excludeFromRecents: Boolean,
        recreateIfExposed: Boolean = false,
        openSettings: Boolean = false
    ) {
        val am = getSystemService(ACTIVITY_SERVICE) as? ActivityManager ?: return
        if (!excludeFromRecents) {
            hasBeenExposedToRecents = true
            am.appTasks.forEach { task ->
                task.setExcludeFromRecents(false)
            }
            return
        }
        am.appTasks.forEach { task ->
            task.setExcludeFromRecents(true)
        }
        // Once a task has been exposed to Recents (isExcluded = false), Android 13's
        // RecentTasks and OnyxRecentsActivity keep that taskId in the visible Recents list
        // even after setExcludeFromRecents(true). Synchronously removing the exposed task
        // and launching a fresh excluded task evicts it immediately upon toggling ON.
        if (recreateIfExposed && hasBeenExposedToRecents) {
            hasBeenExposedToRecents = false
            val restartIntent = Intent(this, MainActivity::class.java).apply {
                if (openSettings) {
                    action = ACTION_OPEN_SETTINGS
                } else {
                    action = Intent.ACTION_MAIN
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            }
            am.appTasks.forEach { task ->
                try {
                    task.finishAndRemoveTask()
                } catch (_: Exception) {}
            }
            startActivity(restartIntent)
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun launchHeadlessNaviBallSyncAndFinish() {
        updateRecentsExclusion(true)
        val syncIntent = Intent(this, SyncTrampolineActivity::class.java).apply {
            putExtra(SyncTrampolineActivity.EXTRA_TRIGGER_SOURCE, "NaviBall")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(syncIntent)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_EXPOSED_TO_RECENTS, hasBeenExposedToRecents)
    }

    override fun onResume() {
        super.onResume()
        BatterySessionMonitor.syncPowerState(this, includeProcessSample = false)
        val prefs = SyncPreferences(this)
        if (prefs.resumeSettingsOnLaunch) {
            prefs.resumeSettingsOnLaunch = false
        }
        updateRecentsExclusion(prefs.isAppEnabled)
        refreshTrigger.intValue++
    }

    private fun requestGithubStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    "package:$packageName".toUri()
                )
                startActivity(intent)
            } catch (_: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (e: Exception) {
                    val localized = AppLocalization.localizedContext(this)
                    Toast.makeText(
                        localized,
                        localized.getString(R.string.toast_cannot_open_settings, e.message.orEmpty()),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }
}

@Composable
fun BooxCoverApp(
    storageAccessor: StorageAccessor,
    neoReaderRepository: NeoReaderRepository,
    refreshSignal: Int,
    openSettingsDirectly: Boolean,
    appUiScale: Float,
    onAppUiScaleChanged: (Float) -> Unit,
    onSettingsRouteConsumed: () -> Unit,
    onAppEnabledChanged: (Boolean, Boolean) -> Unit,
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

    var profile by remember { mutableStateOf(DeviceProfileResolver.resolve(baseContext)) }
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
    var lastRenderedSourceKey by remember { mutableStateOf<Triple<String, Boolean, Long>?>(null) }

    var syncHistory by remember { mutableStateOf(syncPrefs.loadSyncHistory()) }
    var fileStatus by remember { mutableStateOf(screensaverWriter.inspectExistingScreensaverFile()) }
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

    LaunchedEffect(fileStatus.exists, fileStatus.fileSizeBytes, starterCoverReady, starterSyncedFromBook) {
        starterThumbnail = if (fileStatus.exists || starterCoverReady) {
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
        selectedLanguageCode = syncPrefs.selectedLanguageCode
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
            try {
                val saved = baseContext.contentResolver.openInputStream(imageUri)?.use { stream ->
                    syncPrefs.saveCustomWallpaper(stream)
                } ?: false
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
            } catch (e: Exception) {
                Toast.makeText(
                    localizedContext,
                    localizedContext.getString(R.string.toast_wallpaper_save_error, e.message.orEmpty()),
                    Toast.LENGTH_SHORT
                ).show()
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

    val onToggleAppEnabled: (Boolean) -> Unit = { enable ->
        syncPrefs.isAppEnabled = enable
        isAppEnabled = enable
        if (enable) {
            if (isAutoSyncEnabled && autoSyncController.isSupported && !autoSyncController.isRunning) {
                autoSyncController.start()
            }
            Toast.makeText(
                localizedContext,
                localizedContext.getString(R.string.toast_app_enabled),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            autoSyncController.pause()
            Toast.makeText(
                localizedContext,
                localizedContext.getString(R.string.toast_app_disabled),
                Toast.LENGTH_SHORT
            ).show()
        }
        onAppEnabledChanged(enable, selectedTab == BooxCoverTab.SETTINGS)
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
                Toast.makeText(localizedContext, msg, Toast.LENGTH_SHORT).show()
            }
        } else {
            autoSyncController.stop()
            isAutoSyncEnabled = false
            Toast.makeText(
                localizedContext,
                localizedContext.getString(R.string.toast_autosync_disabled),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val onSyncNow: () -> Unit = {
        val book = (bookResult as? BookQueryResult.Success)?.book
        if (isAppEnabled && book != null && hasPermission && !isSyncing) {
            isSyncing = true
            coroutineScope.launch {
                val (syncCropX, syncCropY) = if (isCustomWallpaperPreview) {
                    syncPrefs.getCropOffset(book.uuid)
                } else {
                    cropOffsetX to cropOffsetY
                }
                if (!isCustomWallpaperPreview) {
                    if (renderedResult?.isFallback == true &&
                        renderConfig.fallbackMode == FallbackMode.CUSTOM_WALLPAPER
                    ) {
                        syncPrefs.setWallpaperCropOffset(syncCropX, syncCropY)
                    } else {
                        syncPrefs.setCropOffset(book.uuid, syncCropX, syncCropY, updateDefault = true)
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
                    triggerSource = "Manual In-App"
                )
                lastSyncOutcome = outcome
                syncHistory = syncPrefs.loadSyncHistory()
                fileStatus = screensaverWriter.inspectExistingScreensaverFile()
                autoSyncController.updateLastProcessedUuid(
                    uuid = book.uuid,
                    progressSignature = ScreensaverPipeline.computeProgressSignature(
                        book.readingProgress,
                        renderConfig
                    )
                )
                isSyncing = false
                when (outcome) {
                    is ScreensaverSyncOutcome.Success -> {
                        val effectiveScaleMode = renderConfig.effectiveScaleMode(outcome.renderedResult.isFallback)
                        val placement = EinkCanvasRenderer.computeDestinationRect(
                            srcWidth = outcome.renderedResult.originalWidth,
                            srcHeight = outcome.renderedResult.originalHeight,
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
            }
        }
    }

    val refreshData: () -> Unit = {
        isRefreshing = true
        profile = DeviceProfileResolver.resolve(baseContext)
        hasPermission = storageAccessor.hasStoragePermission()
        permissionSummary = storageAccessor.getPermissionSummary()
        grantedBookFolders = (storageAccessor as? SafStorageAccessor)?.getGrantedFolders().orEmpty()
        selectedLanguageCode = syncPrefs.selectedLanguageCode
        renderConfig = syncPrefs.loadConfig()
        syncHistory = syncPrefs.loadSyncHistory()
        fileStatus = screensaverWriter.inspectExistingScreensaverFile()
        coroutineScope.launch {
            val hasConflict = withContext(Dispatchers.IO) {
                screensaverWriter.hasPlayOwnershipConflict()
            }
            if (hasConflict) {
                starterCoverIsNotOwner = true
                starterCoverReady = false
                if (starterCoverError == null) {
                    starterCoverError = localizedContext.getString(R.string.error_cover_not_owner)
                }
            }
        }
        isAppEnabled = syncPrefs.isAppEnabled
        isAutoSyncEnabled = syncPrefs.isAutoSyncEnabled
        if (isAppEnabled && isAutoSyncEnabled && !autoSyncController.isRunning) {
            autoSyncController.start()
        } else if (!isAppEnabled && autoSyncController.isRunning) {
            autoSyncController.pause()
        }
        isBatteryOptimizedWhitelisted = BooxOptimizationLauncher.isIgnoringBatteryOptimizations(baseContext)
        isNaviBallSyncEnabled = syncPrefs.isNaviBallQuickSyncEnabled

        coroutineScope.launch {
            bookResult = if (hasPermission) {
                neoReaderRepository.queryActiveBook()
            } else {
                null
            }
            isRefreshing = false
        }
    }

    LaunchedEffect(refreshSignal) {
        refreshData()
        if (openedBooxWallpaperPending && wallpaperSignalState != WallpaperSignalState.DETECTED) {
            openedBooxWallpaperPending = false
            wallpaperSignalState = WallpaperSignalState.NOT_DETECTED
        }
    }

    LaunchedEffect(selectedLanguageCode) {
        permissionSummary = storageAccessor.getPermissionSummary()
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
                        }
                        is InitialCoverResult.GeneratedFromBook -> {
                            starterCoverReady = true
                            starterSyncedFromBook = true
                        }
                        is InitialCoverResult.GeneratedStarter -> {
                            starterCoverReady = true
                            starterSyncedFromBook = false
                        }
                        is InitialCoverResult.Error -> {
                            starterCoverError = res.reason
                            starterCoverIsNotOwner = res.isNotOwnerError
                        }
                    }
                    fileStatus = screensaverWriter.inspectExistingScreensaverFile()
                    syncHistory = syncPrefs.loadSyncHistory()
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
            val pickedName = runCatching {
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

            if (pickedName != null && !pickedName.equals("cover.png", ignoreCase = true)) {
                Toast.makeText(
                    localizedContext,
                    localizedContext.getString(R.string.toast_select_cover_png),
                    Toast.LENGTH_LONG
                ).show()
                return@rememberLauncherForActivityResult
            }

            coroutineScope.launch {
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
                    fileStatus = screensaverWriter.inspectExistingScreensaverFile()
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

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            if (starterCoverError != null) {
                starterCoverError = null
                starterCoverAttempted = false
            }
            val queried = neoReaderRepository.queryActiveBook()
            bookResult = queried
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
                    fileStatus = screensaverWriter.inspectExistingScreensaverFile()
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
        hasPermission
    ) {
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

        val sourceKey = Triple(book.uuid, isCustomWallpaperPreview, renderConfig.customWallpaperRevision)
        val isNewSource = sourceKey != lastRenderedSourceKey

        val illustrationKey = "${book.uuid}|${book.nativeAbsolutePath}|${book.lastAccessMillis}|${renderConfig.scaleMode}|${renderConfig.marginColor}|${profile.panelWidth}x${profile.panelHeight}"
        val fallbackKey = "${book.uuid}|${book.title}|${book.lastAccessMillis}|${renderConfig.fallbackMode}|${renderConfig.fallbackScaleMode}|${renderConfig.fallbackMarginColor}|${renderConfig.hasCustomWallpaper}|${renderConfig.customWallpaperRevision}|${profile.panelWidth}x${profile.panelHeight}"

        if (!forceFallbackPreview && cachedIllustrationKey == illustrationKey && cachedIllustrationResult != null) {
            if (isNewSource) {
                val (savedX, savedY) = syncPrefs.getCropOffset(book.uuid)
                cropOffsetX = savedX
                cropOffsetY = savedY
            }
            lastRenderedSourceKey = sourceKey
            renderedResult = cachedIllustrationResult
            isRenderingPreview = false
            return@LaunchedEffect
        }
        if (forceFallbackPreview && cachedFallbackKey == fallbackKey && cachedFallbackResult != null) {
            if (isNewSource) {
                val (savedX, savedY) = if (isCustomWallpaperPreview) {
                    syncPrefs.getWallpaperCropOffset()
                } else {
                    syncPrefs.getCropOffset(book.uuid)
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
        } catch (_: Exception) {
            lastRenderedSourceKey = null
            renderedResult = null
        } finally {
            isRenderingPreview = false
        }
    }

    val activeBook = (bookResult as? BookQueryResult.Success)?.book
    val activeProgressSignature = activeBook?.let {
        ScreensaverPipeline.computeProgressSignature(it.readingProgress, renderConfig)
    } ?: ""
    val targetSyncedCacheKey = if (renderedResult != null && activeBook != null) {
        val (targetCropX, targetCropY) = if (isCustomWallpaperPreview) {
            syncPrefs.getCropOffset(activeBook.uuid)
        } else {
            cropOffsetX to cropOffsetY
        }
        ScreensaverPipeline.computeCacheKey(
            uuid = activeBook.uuid,
            filePath = activeBook.nativeAbsolutePath,
            fileLastModified = renderedResult!!.sourceFileLastModified,
            fileSize = renderedResult!!.sourceFileSize,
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
            progressSignature = activeProgressSignature
        )
    } else {
        null
    }
    val computedIsInSync = targetSyncedCacheKey != null &&
        targetSyncedCacheKey == syncHistory.lastSyncedCacheKey &&
        fileStatus.exists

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
        updateCheckState = updateCheckState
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
            } else if (currentUuid != null) {
                syncPrefs.setCropOffset(currentUuid, clampedX, clampedY, updateDefault = true)
            } else {
                syncPrefs.setDefaultCropOffset(clampedX, clampedY)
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
                        )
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
                Toast.makeText(
                    localizedContext,
                    localizedContext.getString(R.string.toast_cannot_open_browser, e.message.orEmpty()),
                    Toast.LENGTH_SHORT
                ).show()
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
                onFinishOnboarding = {
                    syncPrefs.resetOnboardingProgress()
                    syncPrefs.hasCompletedOnboarding = true
                    openedOnboardingFromSettings = false
                    showOnboarding = false
                },
                onSkipOnboarding = {
                    syncPrefs.resetOnboardingProgress()
                    syncPrefs.hasCompletedOnboarding = true
                    openedOnboardingFromSettings = false
                    showOnboarding = false
                },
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
