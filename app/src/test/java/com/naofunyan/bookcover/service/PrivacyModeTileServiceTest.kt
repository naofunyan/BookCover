package com.naofunyan.bookcover.service

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.service.quicksettings.Tile
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.naofunyan.bookcover.MainActivity
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.preferences.SyncPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PrivacyModeTileServiceTest {

    private lateinit var app: Application
    private lateinit var prefs: SyncPreferences

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(SyncPreferences.PREFS_NAME, Application.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        prefs = SyncPreferences(app)
        prefs.isAppEnabled = true
        prefs.isPrivacyModeEnabled = false
        PrivacyModeTileService.clickRateLimiter.reset()
        QuickSyncTileService.clickRateLimiter.reset()
        SyncTrampolineActivity.syncRateLimiter.reset()
        ShadowToast.reset()
    }

    private fun drainMainAndBackground() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(300)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(300)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitForPrivacySyncIdle(minSeqExclusive: Long = -1L, timeoutMs: Long = 15_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val current = ExternalSyncStateSignal.events.value
            if (current.seq > minSeqExclusive && !current.isPrivacySyncing) {
                break
            }
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun latestToastText(): String? = ShadowToast.getTextOfLatestToast()

    @Test
    fun privacyModeTile_onStartListening_reflectsOffOnAndAppDisabledStates() {
        val controller = Robolectric.buildService(PrivacyModeTileService::class.java).create()
        val service = controller.get()
        val tile = service.qsTile

        // OFF state
        service.onStartListening()
        drainMainAndBackground()
        assertEquals(Tile.STATE_INACTIVE, tile.state)
        assertEquals(app.getString(R.string.qs_privacy_tile_label), tile.label.toString())
        assertEquals(app.getString(R.string.qs_privacy_tile_off_subtitle), tile.subtitle.toString())

        // ON state
        prefs.isPrivacyModeEnabled = true
        service.onStartListening()
        drainMainAndBackground()
        assertEquals(Tile.STATE_ACTIVE, tile.state)
        assertEquals(app.getString(R.string.qs_privacy_tile_on_subtitle), tile.subtitle.toString())

        // Master power OFF state
        prefs.isAppEnabled = false
        service.onStartListening()
        drainMainAndBackground()
        assertEquals(Tile.STATE_INACTIVE, tile.state)
        assertEquals(app.getString(R.string.qs_tile_off_subtitle), tile.subtitle.toString())
    }

    @Test
    fun privacyModeTile_onClick_guardsAppDisabledAndRateLimits() {
        val controller = Robolectric.buildService(PrivacyModeTileService::class.java).create()
        val service = controller.get()
        val tile = service.qsTile

        // When master power is OFF, tapping must NOT flip isPrivacyModeEnabled
        prefs.isAppEnabled = false
        service.onClick()
        drainMainAndBackground()
        assertFalse(prefs.isPrivacyModeEnabled)
        assertEquals(Tile.STATE_INACTIVE, tile.state)
        assertEquals(app.getString(R.string.toast_sync_app_off), latestToastText())

        // When master power is ON, first click persists true and second rapid click is rate-limited
        prefs.isAppEnabled = true
        service.onClick()
        assertTrue(prefs.isPrivacyModeEnabled)
        assertEquals(Tile.STATE_ACTIVE, tile.state)
        service.onClick()
        assertTrue("Second click within 1s must be ignored by rate limiter", prefs.isPrivacyModeEnabled)
        waitForPrivacySyncIdle()
    }

    @Test
    fun quickSyncTile_whilePrivacyModeOn_hidesTitleAndSkipsTrampoline() {
        prefs.isPrivacyModeEnabled = true
        prefs.recordSuccessfulSync(
            uuid = "secret-uuid",
            title = "Secret Book Title",
            cacheKey = "k",
            timestampMillis = 1_700_000_000_000L,
            writeMethod = "Direct",
            mediaUri = null
        )

        val controller = Robolectric.buildService(QuickSyncTileService::class.java).create()
        val service = controller.get()
        val tile = service.qsTile

        // onStartListening must NOT leak "Secret Book Title" or mimic the Privacy Mode tile
        service.onStartListening()
        drainMainAndBackground()
        assertEquals(Tile.STATE_INACTIVE, tile.state)
        assertEquals(app.getString(R.string.qs_tile_label), tile.label.toString())
        assertEquals(app.getString(R.string.qs_privacy_tile_on_subtitle), tile.subtitle.toString())

        // onClick must NOT launch SyncTrampolineActivity and must show kept-hidden toast
        service.onClick()
        drainMainAndBackground()
        assertNull(Shadows.shadowOf(app).nextStartedActivity)
        assertEquals(app.getString(R.string.toast_privacy_mode_on), latestToastText())
    }

    @Test
    fun syncTrampoline_allowsPrivacyModeTileTriggerSource() {
        assertEquals(
            "Privacy Mode Tile",
            SyncTrampolineActivity.sanitizeTriggerSource("Privacy Mode Tile")
        )
        assertEquals(
            "Quick Settings Tile",
            SyncTrampolineActivity.sanitizeTriggerSource("Unknown Source")
        )
    }

    @Test
    fun mainActivity_naviBallQuickSync_whilePrivacyModeOn_shortCircuitsWithoutTrampoline() {
        prefs.isNaviBallQuickSyncEnabled = true
        prefs.isAppEnabled = true
        prefs.isPrivacyModeEnabled = true

        // NaviBall sends an explicit MainActivity launch with no action/data/category
        val launchIntent = Intent(app, MainActivity::class.java)
        val controller = Robolectric.buildActivity(MainActivity::class.java, launchIntent).create()
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertTrue(activity.isFinishing)
        assertNull(Shadows.shadowOf(activity).nextStartedActivity)
        assertEquals(app.getString(R.string.toast_privacy_mode_on), latestToastText())
    }

    @Test
    fun privacyModeTile_onClick_emitsExternalSyncStateSignalForOpenApp() {
        val controller = Robolectric.buildService(PrivacyModeTileService::class.java).create()
        val service = controller.get()

        // Turn Privacy Mode ON via tile
        val seqBeforeOn = ExternalSyncStateSignal.events.value.seq
        service.onClick()
        val duringOn = ExternalSyncStateSignal.events.value
        assertTrue(duringOn.seq > seqBeforeOn)
        assertTrue(duringOn.isPrivacySyncing)

        waitForPrivacySyncIdle(minSeqExclusive = duringOn.seq)
        val afterOn = ExternalSyncStateSignal.events.value
        assertTrue(afterOn.seq > duringOn.seq)
        assertFalse(afterOn.isPrivacySyncing)

        // Reset rate limiter and turn Privacy Mode OFF via tile
        PrivacyModeTileService.clickRateLimiter.reset()
        prefs.isPrivacyModeEnabled = true
        val seqBeforeOff = ExternalSyncStateSignal.events.value.seq
        service.onClick()
        val duringOff = ExternalSyncStateSignal.events.value
        assertTrue(duringOff.seq > seqBeforeOff)
        assertTrue(duringOff.isPrivacySyncing)
        assertFalse(prefs.isPrivacyModeEnabled)
    }
}
