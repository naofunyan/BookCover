package com.naofunyan.bookcover.updates

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import androidx.core.content.IntentCompat
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization

/**
 * Receives commit results from Android's [PackageInstaller] for in-app GitHub updates.
 * Non-exported; invoked only via an explicit PendingIntent created by [GithubAppUpdateInstaller].
 */
class UpdateInstallResultReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_INSTALL_RESULT = "com.naofunyan.bookcover.updates.ACTION_INSTALL_RESULT"
        const val EXTRA_SESSION_ID = "com.naofunyan.bookcover.updates.EXTRA_SESSION_ID"
        private const val TAG = "UpdateInstallReceiver"
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        if (intent.action != ACTION_INSTALL_RESULT) return

        val localized = AppLocalization.localizedContext(context)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java
                )
                if (confirmIntent != null) {
                    GithubAppUpdateInstaller.onInstallConfirmationRequired(context, confirmIntent)
                } else {
                    Log.w(TAG, "STATUS_PENDING_USER_ACTION received without EXTRA_INTENT")
                    GithubAppUpdateInstaller.onInstallFailed(
                        context,
                        statusMessage.ifBlank {
                            localized.getString(R.string.update_install_error_confirm_unavailable)
                        }
                    )
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                GithubAppUpdateInstaller.onInstallSucceeded(context)
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                GithubAppUpdateInstaller.onInstallCancelledByUser()
            }
            else -> {
                Log.w(TAG, "PackageInstaller failed (status=$status): $statusMessage")
                GithubAppUpdateInstaller.onInstallFailed(
                    context,
                    statusMessage.ifBlank {
                        localized.getString(R.string.update_install_error_status, status)
                    }
                )
            }
        }
    }
}
