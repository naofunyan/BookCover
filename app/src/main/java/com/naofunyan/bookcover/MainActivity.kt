package com.naofunyan.bookcover

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.lifecycleScope
import com.naofunyan.bookcover.data.NeoReaderRepository
import com.naofunyan.bookcover.hardware.DeviceProfileResolver
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.service.BooxOptimizationLauncher
import com.naofunyan.bookcover.service.ExternalSyncRateLimiter
import com.naofunyan.bookcover.service.QuickSyncTileService
import com.naofunyan.bookcover.service.SyncTrampolineActivity
import com.naofunyan.bookcover.storage.StorageAccessor
import com.naofunyan.bookcover.storage.StorageAccessorFactory
import com.naofunyan.bookcover.telemetry.BatterySessionMonitor
import com.naofunyan.bookcover.ui.theme.EinkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val ACTION_OPEN_SETTINGS = "com.naofunyan.bookcover.action.OPEN_SETTINGS"
        internal val naviBallRateLimiter = ExternalSyncRateLimiter(minIntervalMs = 2_000L)
    }

    internal enum class LaunchRoute { QUICK_SYNC, SETTINGS, NORMAL }

    private lateinit var storageAccessor: StorageAccessor
    private lateinit var neoReaderRepository: NeoReaderRepository

    private val refreshTrigger = mutableIntStateOf(0)
    internal val refreshSignalForTest: Int
        get() = refreshTrigger.intValue
    private var hasCompletedInitialResume = false
    private val openSettingsDirectly = mutableStateOf(false)
    private var sideButtonHandler: ((isUp: Boolean) -> Boolean)? = null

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
        applyDeviceOrientationPolicy()
        updateRecentsExclusion(SyncPreferences(this).isAppEnabled)

        setContent {
            var appUiScale by remember { mutableFloatStateOf(SyncPreferences(this).appUiScale) }
            EinkTheme(userUiScale = appUiScale) {
                BookCoverApp(
                    storageAccessor = storageAccessor,
                    neoReaderRepository = neoReaderRepository,
                    refreshSignal = refreshTrigger.intValue,
                    openSettingsDirectly = openSettingsDirectly.value,
                    appUiScale = appUiScale,
                    onAppUiScaleChanged = { newScale ->
                        appUiScale = newScale
                    },
                    onSettingsRouteConsumed = { openSettingsDirectly.value = false },
                    onAppEnabledChanged = { enabled ->
                        updateRecentsExclusion(enabled)
                    },
                    onRequestGithubPermissions = {
                        BooxOptimizationLauncher.openAllFilesAccessSettings(this)
                    },
                    onOpenLegacyUi = {
                        DebugDiagnosticsLauncher.launch(this)
                    },
                    onRegisterSideButtonHandler = { handler ->
                        sideButtonHandler = handler
                    }
                )
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val isUp = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_PAGE_UP -> true
            KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> false
            else -> null
        }
        val handler = sideButtonHandler
        if (isUp != null && handler != null) {
            return if ((event?.repeatCount ?: 0) == 0) handler(isUp) else true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        val isSideButton = keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            keyCode == KeyEvent.KEYCODE_PAGE_UP ||
            keyCode == KeyEvent.KEYCODE_PAGE_DOWN
        if (isSideButton && sideButtonHandler != null) {
            return true
        }
        return super.onKeyUp(keyCode, event)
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
            action == Intent.ACTION_APPLICATION_PREFERENCES
    }

    internal fun resolveLaunchRoute(intent: Intent?): LaunchRoute {
        if (intent == null) return LaunchRoute.NORMAL
        if (isSettingsIntent(intent)) return LaunchRoute.SETTINGS
        // Boox NaviBall "Open App" starts MainActivity directly with no action, no data, and no category,
        // whereas the App Drawer sends ACTION_MAIN + CATEGORY_LAUNCHER.
        val isFromQsTile = runCatching {
            intent.getBooleanExtra(QuickSyncTileService.EXTRA_FROM_QS_TILE, false)
        }.getOrDefault(false)
        val isNaviBallLaunch =
            intent.action == null &&
                intent.data == null &&
                intent.categories.isNullOrEmpty() &&
                !isFromQsTile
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

    @SuppressLint("SourceLockedOrientationActivity")
    internal fun applyDeviceOrientationPolicy() {
        val desiredOrientation = if (DeviceProfileResolver.supportsLandscapeLayout(this)) {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
        }
        if (requestedOrientation != desiredOrientation) {
            runCatching { requestedOrientation = desiredOrientation }
        }
    }

    private fun updateRecentsExclusion(excludeFromRecents: Boolean) {
        val am = getSystemService(ACTIVITY_SERVICE) as? ActivityManager ?: return
        am.appTasks.forEach { task ->
            task.setExcludeFromRecents(excludeFromRecents)
        }
    }

    private fun launchHeadlessNaviBallSyncAndFinish() {
        updateRecentsExclusion(true)
        val prefs = SyncPreferences(this)
        if (prefs.isAppEnabled && prefs.isPrivacyModeEnabled) {
            val localized = AppLocalization.localizedContext(this)
            Toast.makeText(
                localized,
                localized.getString(R.string.toast_privacy_mode_on),
                Toast.LENGTH_SHORT
            ).show()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            finish()
            return
        }
        if (naviBallRateLimiter.tryAcquire()) {
            val syncIntent = Intent(this, SyncTrampolineActivity::class.java).apply {
                putExtra(SyncTrampolineActivity.EXTRA_TRIGGER_SOURCE, "NaviBall")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(syncIntent)
        }
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        finish()
    }

    override fun onResume() {
        super.onResume()
        val appCtx = applicationContext
        lifecycleScope.launch(Dispatchers.IO) {
            BatterySessionMonitor.syncPowerState(appCtx, includeProcessSample = false)
        }
        val prefs = SyncPreferences(this)
        if (prefs.resumeSettingsOnLaunch) {
            prefs.resumeSettingsOnLaunch = false
        }
        updateRecentsExclusion(prefs.isAppEnabled)
        if (hasCompletedInitialResume) {
            refreshTrigger.intValue++
        } else {
            hasCompletedInitialResume = true
        }
    }
}
