package com.booxcover.app.telemetry

import android.content.Context
import android.util.Log
import com.booxcover.app.BuildConfig
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.android.core.SentryAndroid

/**
 * Sentry crash reporter for `github` and `play` builds.
 * Configured strictly for crash-only diagnostics: no PII, no performance tracing,
 * no session tracking, and local file/URI path scrubbing.
 */
object CrashReporter {
    private const val TAG = "CrashReporter"
    private val FILE_PATH_REGEX = Regex("""(/(?:storage|sdcard|mnt|data)/[^\s"')\]]+)""")
    private val CONTENT_URI_REGEX = Regex("""(content://[^\s"')\]]+|file://[^\s"')\]]+)""")

    const val isSupported: Boolean = true

    @Synchronized
    fun syncEnabledState(context: Context, enabled: Boolean) {
        val dsn = BuildConfig.SENTRY_DSN.trim()
        if (!enabled || dsn.isBlank()) {
            if (Sentry.isEnabled()) {
                Sentry.close()
                Log.d(TAG, "Sentry crash reporting disabled.")
            }
            return
        }
        if (Sentry.isEnabled()) return

        try {
            SentryAndroid.init(context.applicationContext) { options ->
                options.dsn = dsn
                options.environment = BuildConfig.FLAVOR_DISTRIBUTION
                options.release = "com.booxcover.app@${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"
                options.isDebug = BuildConfig.DEBUG
                options.tracesSampleRate = 0.0
                options.isEnableAutoSessionTracking = false
                options.isAttachScreenshot = false
                options.isAttachViewHierarchy = false
                options.setBeforeSend { event, _ -> scrubPrivacyData(event) }
            }
            Log.d(TAG, "Sentry crash reporting initialized (${BuildConfig.FLAVOR_DISTRIBUTION}).")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to initialize Sentry: ${e.message}")
        }
    }

    internal fun scrubText(raw: String?): String? {
        if (raw.isNullOrBlank()) return raw
        return raw
            .replace(CONTENT_URI_REGEX, "<redacted-uri>")
            .replace(FILE_PATH_REGEX, "<redacted-path>")
    }

    private fun scrubPrivacyData(event: SentryEvent): SentryEvent {
        event.user = null
        event.message?.let { msg ->
            msg.message = scrubText(msg.message)
            msg.formatted = scrubText(msg.formatted)
        }
        event.exceptions?.forEach { ex ->
            ex.value = scrubText(ex.value)
        }
        event.breadcrumbs?.forEach { crumb ->
            crumb.message = scrubText(crumb.message)
        }
        return event
    }
}
