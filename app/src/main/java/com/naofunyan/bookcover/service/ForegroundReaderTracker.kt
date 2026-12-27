package com.naofunyan.bookcover.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.core.content.ContextCompat
import com.naofunyan.bookcover.data.ReaderSourceRegistry
import com.naofunyan.bookcover.preferences.SyncPreferences

/**
 * Lightweight main-process tracker for Onyx foreground component broadcasts.
 *
 * Records the most recently opened supported reading app so manual 1-tap triggers
 * (NaviBall and Quick Settings Sync Tile) pick the right reader even when Auto-Sync is OFF.
 * Requires no extra permissions, no foreground service, and no WakeLock.
 */
object ForegroundReaderTracker {

    private const val TAG = "ForegroundReaderTracker"
    private val lock = Any()

    @Volatile
    var isActive: Boolean = false
        private set

    private var receiver: BroadcastReceiver? = null

    fun syncState(context: Context) {
        val appContext = context.applicationContext
        if (SyncPreferences(appContext).isAppEnabled) {
            start(appContext)
        } else {
            stop(appContext, clearObserved = true)
        }
    }

    fun start(context: Context) {
        val appContext = context.applicationContext
        synchronized(lock) {
            if (isActive && receiver != null) {
                return
            }
            val newReceiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val topPackage = AutoSyncRuntime.extractTopComponentPackage(intent) ?: return
                    if (topPackage !in ReaderSourceRegistry.KNOWN_READER_PACKAGES) return
                    val prefs = SyncPreferences(appContext)
                    if (prefs.isAppEnabled) {
                        prefs.recordObservedForegroundReader(topPackage, synchronous = false)
                    }
                }
            }
            try {
                ContextCompat.registerReceiver(
                    appContext,
                    newReceiver,
                    IntentFilter(AutoSyncRuntime.ACTION_ONYX_TOP_COMPONENT_CHANGE),
                    ContextCompat.RECEIVER_EXPORTED
                )
                receiver = newReceiver
                isActive = true
            } catch (e: Exception) {
                Log.w(TAG, "Failed to register foreground reader tracker: ${e.javaClass.simpleName}")
            }
        }
    }

    fun stop(context: Context, clearObserved: Boolean = true) {
        val appContext = context.applicationContext
        synchronized(lock) {
            receiver?.let { registered ->
                try {
                    appContext.unregisterReceiver(registered)
                } catch (_: Exception) {}
            }
            receiver = null
            isActive = false
            if (clearObserved) {
                runCatching { SyncPreferences(appContext).clearObservedForegroundReader() }
            }
        }
    }
}
