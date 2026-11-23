package com.booxcover.app

import android.app.ActivityManager
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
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
import com.booxcover.app.data.NeoReaderRepository
import com.booxcover.app.preferences.SyncPreferences
import com.booxcover.app.service.BooxOptimizationLauncher
import com.booxcover.app.service.QuickSyncTileService
import com.booxcover.app.service.SyncTrampolineActivity
import com.booxcover.app.storage.StorageAccessor
import com.booxcover.app.storage.StorageAccessorFactory
import com.booxcover.app.telemetry.BatterySessionMonitor
import com.booxcover.app.ui.theme.EinkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_UI = "extra_open_ui"
        const val ACTION_OPEN_SETTINGS = "com.booxcover.app.action.OPEN_SETTINGS"
    }

    internal enum class LaunchRoute { QUICK_SYNC, SETTINGS, NORMAL }

    private lateinit var storageAccessor: StorageAccessor
    private lateinit var neoReaderRepository: NeoReaderRepository

    private val refreshTrigger = mutableIntStateOf(0)
    private val openSettingsDirectly = mutableStateOf(false)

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
        updateRecentsExclusion(SyncPreferences(this).isAppEnabled)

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
                    onAppEnabledChanged = { enabled ->
                        updateRecentsExclusion(enabled)
                    },
                    onRequestGithubPermissions = {
                        BooxOptimizationLauncher.openAllFilesAccessSettings(this)
                    },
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

    internal fun resolveLaunchRoute(intent: Intent?): LaunchRoute {
        if (isSettingsIntent(intent)) return LaunchRoute.SETTINGS
        // Boox NaviBall "Open App" starts MainActivity directly with no action and no category,
        // whereas the App Drawer sends ACTION_MAIN + CATEGORY_LAUNCHER.
        val isNaviBallLaunch =
            intent?.action == null &&
                intent?.categories.isNullOrEmpty() &&
                intent?.getBooleanExtra(QuickSyncTileService.EXTRA_FROM_QS_TILE, false) != true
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

    private fun updateRecentsExclusion(excludeFromRecents: Boolean) {
        val am = getSystemService(ACTIVITY_SERVICE) as? ActivityManager ?: return
        am.appTasks.forEach { task ->
            task.setExcludeFromRecents(excludeFromRecents)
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
        refreshTrigger.intValue++
    }
}
