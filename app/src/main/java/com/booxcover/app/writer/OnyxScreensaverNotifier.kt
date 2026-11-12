package com.booxcover.app.writer

import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.File

/**
 * Handles explicit system broadcasts to the Onyx Boox OS to notify screensaver and daydream changes.
 *
 * Onyx OS Broadcast Contracts:
 * 1. "onyx.action.SCREENSAVER":
 *    - Receiver: com.onyx.common.broadcast.ScreensaverReceiver in /system/priv-app/kcb-release
 *    - Extras:
 *      - "type" (Int): 1 = Wallpaper, 16 (0x10) = Fixed screensaver / standby picture, 17 (0x11) = Power-off image.
 *      - "file" (String): Absolute path to the screensaver file (/sdcard/Pictures/Screensaver/cover.png).
 *      - "show_result_hint" (Boolean): false to suppress the Onyx system toast.
 *    - Effect: Updates Onyx's DreamBundle / MMKV key_carousel_images for the fixed screensaver.
 *
 * 2. "onyx_dream_refresh":
 *    - Receiver: OnyxDaydreamService dynamic receiver ($registerRefreshBroadcast$1)
 *    - Effect: If daydream is actively running or dozing, wakes daydream, calls invokeStopDozing(),
 *      reloads the bitmap from disk, executes applyGCOnce() (hardware full E-ink refresh),
 *      and re-dozes (invokeStartDozing()).
 *
 * 3. "update_standby_pic":
 *    - Broadcast notifying any other standby picture listeners in Onyx UI.
 */
object OnyxScreensaverNotifier {

    private const val TAG = "OnyxNotifier"
    private const val TYPE_FIXED_SCREENSAVER = 16 // 0x10 in com.onyx.common.broadcast.ScreensaverReceiver

    fun notifyScreensaverUpdated(context: Context, filePath: String, register: Boolean = false) {
        try {
            if (register) ScreensaverWriter.cleanupRedundantScreensaverFiles(context)

            if (!register) {
                // Onyx reads Pictures/cover.png directly at sleep; re-registering on every book open
                // makes Onyx re-copy an older file asynchronously (race => one book behind).
                context.sendBroadcast(Intent("onyx_dream_refresh"))
                Log.d(TAG, "Refreshed screensaver (no re-register) for: $filePath")
                return
            }

            // Onyx copies the given file into Pictures/cover.png itself. Hand it a private staging
            // copy so it never copies the live file onto itself.
            val staged = try {
                val dst = File(context.getExternalFilesDir(null), "cover.png")
                File(filePath).copyTo(dst, overwrite = true)
                dst.absolutePath
            } catch (_: Exception) { filePath }
            @Suppress("NAME_SHADOWING") val filePath = staged

            // 1. Tell Onyx system to register the fixed image screensaver in key_carousel_images
            val screensaverIntent = Intent("onyx.action.SCREENSAVER").apply {
                putExtra("type", TYPE_FIXED_SCREENSAVER)
                putExtra("file", filePath)
                putExtra("show_result_hint", false)
            }
            context.sendBroadcast(screensaverIntent)

            // Send legacy type=0 broadcast for older Onyx firmware listeners
            try {
                val legacyIntent = Intent("onyx.action.SCREENSAVER").apply {
                    putExtra("type", 0)
                    putExtra("file", filePath)
                    putExtra("show_result_hint", false)
                }
                context.sendBroadcast(legacyIntent)
            } catch (_: Exception) {}

            // 2. Notify OnyxDaydreamService to refresh its buffer if currently dozing
            context.sendBroadcast(Intent("onyx_dream_refresh"))

            // 3. Notify generic standby picture listeners
            context.sendBroadcast(Intent("update_standby_pic"))

            Log.d(TAG, "Successfully dispatched Onyx screensaver broadcasts for: $filePath")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to dispatch Onyx screensaver broadcasts: ${e.message}")
        }
    }
}
