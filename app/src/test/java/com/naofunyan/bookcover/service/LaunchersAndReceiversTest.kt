package com.naofunyan.bookcover.service

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.service.quicksettings.TileService
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.MainActivity
import com.naofunyan.bookcover.data.ReaderSourceIds
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.writer.BooxScreensaverLauncher
import com.naofunyan.bookcover.writer.OnyxScreensaverNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LaunchersAndReceiversTest {

    private lateinit var app: Application
    private lateinit var context: Context
    private lateinit var prefs: SyncPreferences

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.getSharedPreferences(SyncPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        prefs = SyncPreferences(context)
        MainActivity.naviBallRateLimiter.reset()
        SyncTrampolineActivity.syncRateLimiter.reset()
        Shadows.shadowOf(app).broadcastIntents.clear()
        Shadows.shadowOf(app).clearNextStartedActivities()
    }

    @Test
    fun mainActivity_naviBallLaunchWithQuickSyncEnabled_routesToSyncTrampolineAndFinishes() {
        prefs.isNaviBallQuickSyncEnabled = true

        // Boox NaviBall starts MainActivity with action == null and no categories
        val naviBallIntent = Intent(context, MainActivity::class.java)
        val controller = Robolectric.buildActivity(MainActivity::class.java, naviBallIntent).create()
        try {
            val activity = controller.get()
            assertTrue("MainActivity must finish immediately after routing NaviBall quick-sync", activity.isFinishing)
            val started = Shadows.shadowOf(app).nextStartedActivity
            assertNotNull("Expected SyncTrampolineActivity to be launched", started)
            assertEquals(SyncTrampolineActivity::class.java.name, started.component?.className)
            assertEquals("NaviBall", started.getStringExtra(SyncTrampolineActivity.EXTRA_TRIGGER_SOURCE))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun mainActivity_normalLauncherAndSettingsIntents_resolveExpectedRoutesWithoutQuickSync() {
        prefs.isNaviBallQuickSyncEnabled = true
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()

        // 1. Standard App Drawer launch (ACTION_MAIN + CATEGORY_LAUNCHER) => NORMAL
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setClass(context, MainActivity::class.java)
        }
        assertEquals(MainActivity.LaunchRoute.NORMAL, activity.resolveLaunchRoute(launcherIntent))

        // 2. Quick Settings Tile preferences intent => SETTINGS
        val qsPrefsIntent = Intent(TileService.ACTION_QS_TILE_PREFERENCES).apply {
            setClass(context, MainActivity::class.java)
        }
        assertEquals(MainActivity.LaunchRoute.SETTINGS, activity.resolveLaunchRoute(qsPrefsIntent))

        // 3. Explicit ACTION_OPEN_SETTINGS intent => SETTINGS
        val openSettingsIntent = Intent(MainActivity.ACTION_OPEN_SETTINGS).apply {
            setClass(context, MainActivity::class.java)
        }
        assertEquals(MainActivity.LaunchRoute.SETTINGS, activity.resolveLaunchRoute(openSettingsIntent))

        // 4. Null action with EXTRA_FROM_QS_TILE=true must NOT hijack into NaviBall quick-sync
        val fromTileIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(QuickSyncTileService.EXTRA_FROM_QS_TILE, true)
        }
        assertEquals(MainActivity.LaunchRoute.NORMAL, activity.resolveLaunchRoute(fromTileIntent))
        assertNull(Shadows.shadowOf(app).nextStartedActivity)
    }

    @Test
    fun mainActivity_skipsInitialResumeRefreshIncrement_andRefreshesOnSubsequentResumes() {
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setClass(context, MainActivity::class.java)
        }
        val controller = Robolectric.buildActivity(MainActivity::class.java, launcherIntent)
            .create()
            .start()
            .resume()
        try {
            assertEquals(0, controller.get().refreshSignalForTest)
            controller.pause().resume()
            assertEquals(1, controller.get().refreshSignalForTest)
            controller.pause().resume()
            assertEquals(2, controller.get().refreshSignalForTest)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun mainActivity_naviBallLaunchWithQuickSyncDisabled_resolvesNormalUi() {
        prefs.isNaviBallQuickSyncEnabled = false
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val naviBallIntent = Intent(context, MainActivity::class.java)

        assertEquals(MainActivity.LaunchRoute.NORMAL, activity.resolveLaunchRoute(naviBallIntent))
        assertNull(Shadows.shadowOf(app).nextStartedActivity)
    }

    @Test
    fun mainActivity_rateLimitsNaviBallSpamAndRejectsCraftedDataIntents() {
        prefs.isNaviBallQuickSyncEnabled = true

        // Crafted intent carrying a data URI must NOT route into headless quick-sync
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val craftedIntent = Intent(context, MainActivity::class.java).apply {
            data = android.net.Uri.parse("file:///etc/passwd")
        }
        assertEquals(MainActivity.LaunchRoute.NORMAL, activity.resolveLaunchRoute(craftedIntent))

        // Rapid second NaviBall trigger within cooldown window is rate-limited
        val first = Robolectric.buildActivity(MainActivity::class.java, Intent(context, MainActivity::class.java)).create()
        try {
            assertNotNull(Shadows.shadowOf(app).nextStartedActivity)
        } finally {
            first.destroy()
        }
        val second = Robolectric.buildActivity(MainActivity::class.java, Intent(context, MainActivity::class.java)).create()
        try {
            assertTrue(second.get().isFinishing)
            assertNull("Second NaviBall launch within cooldown must be rate-limited", Shadows.shadowOf(app).nextStartedActivity)
        } finally {
            second.destroy()
        }

        // SyncTrampolineActivity trigger source allowlist
        assertEquals("NaviBall", SyncTrampolineActivity.sanitizeTriggerSource("NaviBall"))
        assertEquals("Quick Settings Tile", SyncTrampolineActivity.sanitizeTriggerSource("Quick Settings Tile"))
        assertEquals("Quick Settings Tile", SyncTrampolineActivity.sanitizeTriggerSource("UntrustedAppInjectedSource"))
        assertEquals("Quick Settings Tile", SyncTrampolineActivity.sanitizeTriggerSource(null))
    }

    @Test
    fun onyxScreensaverNotifier_registerTrue_sendsExactOnyxBroadcastContract() {
        val path = "/storage/emulated/0/Pictures/cover.png"
        OnyxScreensaverNotifier.notifyScreensaverUpdated(context, path, register = true)

        val broadcasts = Shadows.shadowOf(app).broadcastIntents
        val actions = broadcasts.map { it.action }
        assertEquals(
            listOf(
                "onyx.action.SCREENSAVER",
                "onyx.action.SCREENSAVER",
                "onyx_dream_refresh",
                "update_standby_pic"
            ),
            actions
        )

        val primary = broadcasts[0]
        assertEquals(16, primary.getIntExtra("type", -1))
        assertEquals(path, primary.getStringExtra("file"))
        assertFalse(primary.getBooleanExtra("show_result_hint", true))

        val legacy = broadcasts[1]
        assertEquals(0, legacy.getIntExtra("type", -1))
        assertEquals(path, legacy.getStringExtra("file"))
        assertFalse(legacy.getBooleanExtra("show_result_hint", true))
    }

    @Test
    fun onyxScreensaverNotifier_registerFalse_sendsOnlyDreamRefresh() {
        OnyxScreensaverNotifier.notifyScreensaverUpdated(
            context,
            "/storage/emulated/0/Pictures/cover.png",
            register = false
        )

        val broadcasts = Shadows.shadowOf(app).broadcastIntents
        assertEquals(listOf("onyx_dream_refresh"), broadcasts.map { it.action })
    }

    @Test
    fun booxScreensaverLauncher_prefersOnyxWallpaperActivityWhenInstalled() {
        val shadowPm = Shadows.shadowOf(context.packageManager)

        val onyxComponent = ComponentName("com.onyx", "com.onyx.common.screen.ui.WallpaperActivity")
        shadowPm.addActivityIfNotPresent(onyxComponent)
        shadowPm.addIntentFilterForActivity(onyxComponent, IntentFilter(Intent.ACTION_SET_WALLPAPER))

        val dreamComponent = ComponentName("com.android.settings", "com.android.settings.DreamSettings")
        shadowPm.addActivityIfNotPresent(dreamComponent)
        val dreamFilter = IntentFilter("android.settings.DREAM_SETTINGS").apply {
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        shadowPm.addIntentFilterForActivity(dreamComponent, dreamFilter)

        assertTrue(BooxScreensaverLauncher.openScreensaverSettings(context))
        val onyxStarted = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(onyxStarted)
        assertEquals(onyxComponent, onyxStarted.component)
    }

    @Test
    fun booxScreensaverLauncher_fallsBackToDreamSettingsOnNonOnyxDevice() {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val dreamComponent = ComponentName("com.android.settings", "com.android.settings.DreamSettings")
        shadowPm.addActivityIfNotPresent(dreamComponent)
        val dreamFilter = IntentFilter("android.settings.DREAM_SETTINGS").apply {
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        shadowPm.addIntentFilterForActivity(dreamComponent, dreamFilter)

        assertTrue(BooxScreensaverLauncher.openScreensaverSettings(context))
        val fallbackStarted = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(fallbackStarted)
        assertEquals("android.settings.DREAM_SETTINGS", fallbackStarted.action)
    }

    @Test
    fun booxOptimizationLauncher_prefersOnyxAppFreezeWhenInstalled() {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val onyxFreezeComponent = ComponentName("com.onyx", "com.onyx.common.setting.ui.SettingContainerActivity")
        shadowPm.addActivityIfNotPresent(onyxFreezeComponent)
        shadowPm.addIntentFilterForActivity(onyxFreezeComponent, IntentFilter("com.onyx.app.freeze.page"))

        assertTrue(BooxOptimizationLauncher.openBooxAppManagement(context))
        val onyxStarted = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(onyxStarted)
        assertEquals(onyxFreezeComponent, onyxStarted.component)
        assertEquals("com.onyx.app.freeze.page", onyxStarted.action)
    }

    @Test
    fun booxOptimizationLauncher_fallsBackToAppDetailsAndResolvesNaviBallSettings() {
        val shadowPm = Shadows.shadowOf(context.packageManager)

        // Without Onyx components, falls back to standard Android App Details settings
        assertTrue(BooxOptimizationLauncher.openBooxAppManagement(context))
        val appDetailsStarted = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(appDetailsStarted)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appDetailsStarted.action)
        assertEquals("package:${context.packageName}", appDetailsStarted.data.toString())

        // NaviBall Settings: false when missing, true when exported Onyx activity is present
        assertFalse(BooxOptimizationLauncher.openNaviBallSettings(context))
        val naviBallComponent = ComponentName(
            "com.onyx.floatingbutton",
            "com.onyx.floatingbutton.FloatButtonSettingActivity"
        )
        shadowPm.addActivityIfNotPresent(naviBallComponent)
        Shadows.shadowOf(app).clearNextStartedActivities()

        assertTrue(BooxOptimizationLauncher.openNaviBallSettings(context))
        val naviBallStarted = Shadows.shadowOf(app).nextStartedActivity
        assertNotNull(naviBallStarted)
        assertEquals(naviBallComponent, naviBallStarted.component)
    }

    @Test
    fun autoSyncIntentFilter_includesOnyxTopComponentChangeBroadcast() {
        val filter = AutoSyncRuntime.buildAutoSyncEventIntentFilter()
        assertTrue(filter.hasAction(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE))
    }

    @Test
    fun syncTrampoline_resolvePreSyncDelayMs_adaptsByForegroundReaderAndAppState() {
        val now = 1_700_000_000_000L

        // App disabled -> 0ms
        prefs.isAppEnabled = false
        assertEquals(0L, SyncTrampolineActivity.resolvePreSyncDelayMs(prefs, nowMillis = now))

        // App enabled, unknown foreground with NeoReader enabled -> 450ms
        prefs.isAppEnabled = true
        prefs.setReaderSourceEnabled(ReaderSourceIds.NEOREADER, true)
        assertEquals(450L, SyncTrampolineActivity.resolvePreSyncDelayMs(prefs, nowMillis = now))

        // Readest foreground -> 0ms
        prefs.recordObservedForegroundReader("com.bilingify.readest", now - 1_000L, synchronous = true)
        assertEquals(0L, SyncTrampolineActivity.resolvePreSyncDelayMs(prefs, nowMillis = now))

        // Librera / KOReader foreground -> 250ms
        prefs.recordObservedForegroundReader("com.foobnix.pdf.reader", now - 1_000L, synchronous = true)
        assertEquals(250L, SyncTrampolineActivity.resolvePreSyncDelayMs(prefs, nowMillis = now))
        prefs.recordObservedForegroundReader("org.koreader.launcher", now - 1_000L, synchronous = true)
        assertEquals(250L, SyncTrampolineActivity.resolvePreSyncDelayMs(prefs, nowMillis = now))

        // NeoReader foreground -> 450ms
        prefs.recordObservedForegroundReader("com.onyx.kreader", now - 1_000L, synchronous = true)
        assertEquals(450L, SyncTrampolineActivity.resolvePreSyncDelayMs(prefs, nowMillis = now))

        // Privacy mode -> 0ms
        prefs.isPrivacyModeEnabled = true
        assertEquals(0L, SyncTrampolineActivity.resolvePreSyncDelayMs(prefs, nowMillis = now))

        // NeoReader disabled, Readest-only -> 0ms; with KOReader/Librera enabled -> 250ms
        prefs.isPrivacyModeEnabled = false
        prefs.clearObservedForegroundReader(synchronous = true)
        prefs.setReaderSourceEnabled(ReaderSourceIds.NEOREADER, false)
        prefs.setReaderSourceEnabled(ReaderSourceIds.KOREADER, false)
        prefs.setReaderSourceEnabled(ReaderSourceIds.LIBRERA, false)
        prefs.setReaderSourceEnabled(ReaderSourceIds.READEST, true)
        assertEquals(0L, SyncTrampolineActivity.resolvePreSyncDelayMs(prefs, nowMillis = now))

        prefs.setReaderSourceEnabled(ReaderSourceIds.KOREADER, true)
        assertEquals(250L, SyncTrampolineActivity.resolvePreSyncDelayMs(prefs, nowMillis = now))
    }

    @Test
    fun quickSyncTile_notifyTrampolineSyncFinished_clearsSyncingFlag() {
        QuickSyncTileService.notifyTrampolineSyncFinished()
        assertFalse(QuickSyncTileService.isSyncingForTest())
    }
}
