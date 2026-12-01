package com.naofunyan.bookcover.telemetry

import android.content.Context
import android.util.Log
import com.naofunyan.bookcover.BuildConfig
import io.sentry.KeyValueCollectionBehavior
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.android.core.SentryAndroid

/**
 * Opt-in Sentry crash reporter for `github` and `play` builds.
 * Configured strictly for crash-only diagnostics: no PII, no performance tracing,
 * no session tracking, no automatic UI/system breadcrumbs, and strict on-device
 * scrubbing of local file paths, URIs, book titles, UUIDs, and device names.
 */
object CrashReporter {
    private const val TAG = "CrashReporter"
    private val FILE_PATH_WITH_EXT_REGEX = Regex(
        """(/(?:storage|sdcard|mnt|data)/[^\r\n"'\[\],;]+?\.(?:epub|pdf|cbz|cbr|zip|mobi|azw3?|txt|fb2|djvu|png|jpe?g|webp|gif|bmp|img|db|sqlite|xml|opf))""",
        RegexOption.IGNORE_CASE
    )
    private val FILE_PATH_REGEX = Regex("""(/(?:storage|sdcard|mnt|data)/[^\s"')\]]+)""")
    private val CONTENT_URI_REGEX = Regex("""(content://[^\s"')\]]+|file://[^\s"')\]]+)""")
    private val BOOK_TITLE_FIELD_REGEX = Regex("""\b(book|title)=('[^']*'|"[^"]*")""", RegexOption.IGNORE_CASE)
    private val BOOK_UUID_FIELD_REGEX = Regex("""\b(uuid)=([^\s,;)\]]+)""", RegexOption.IGNORE_CASE)

    const val isSupported: Boolean = true

    internal fun resolveEnvironmentName(flavor: String, buildType: String): String =
        "$flavor-$buildType"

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
                options.environment = resolveEnvironmentName(
                    BuildConfig.FLAVOR_DISTRIBUTION,
                    BuildConfig.BUILD_TYPE
                )
                options.release = "com.naofunyan.bookcover@${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"
                options.isDebug = BuildConfig.DEBUG
                options.dataCollection.apply {
                    userInfo = false
                    filePaths = false
                    databaseQueryData = false
                    cookies = KeyValueCollectionBehavior.off()
                    urlQueryParams = KeyValueCollectionBehavior.off()
                    httpBodies = emptySet()
                    httpHeaders.request = KeyValueCollectionBehavior.off()
                    httpHeaders.response = KeyValueCollectionBehavior.off()
                    graphql.document = false
                    graphql.variables = false
                }
                options.tracesSampleRate = 0.0
                options.isEnableAutoSessionTracking = false
                options.isAttachScreenshot = false
                options.isAttachViewHierarchy = false
                options.isEnableUserInteractionBreadcrumbs = false
                options.isEnableSystemEventBreadcrumbs = false
                options.isEnableActivityLifecycleBreadcrumbs = false
                options.isEnableAppLifecycleBreadcrumbs = false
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
            .replace(FILE_PATH_WITH_EXT_REGEX, "<redacted-path>")
            .replace(FILE_PATH_REGEX, "<redacted-path>")
            .replace(BOOK_TITLE_FIELD_REGEX) { "${it.groupValues[1]}=<redacted-title>" }
            .replace(BOOK_UUID_FIELD_REGEX) { "${it.groupValues[1]}=<redacted-id>" }
    }

    @Suppress("UnstableApiUsage")
    internal fun scrubPrivacyData(event: SentryEvent): SentryEvent {
        event.user = null
        event.serverName = null
        event.transaction = scrubText(event.transaction)
        event.contexts.device?.apply {
            name = null
            id = null
        }
        event.message?.let { msg ->
            msg.message = scrubText(msg.message)
            msg.formatted = scrubText(msg.formatted)
        }
        event.exceptions?.forEach { ex ->
            ex.value = scrubText(ex.value)
        }
        event.breadcrumbs?.forEach { crumb ->
            crumb.message = scrubText(crumb.message)
            crumb.data.entries.toList().forEach { (key, value) ->
                if (value is String) {
                    crumb.setData(key, scrubText(value).orEmpty())
                }
            }
        }
        event.extras?.entries?.toList()?.forEach { (key, value) ->
            if (value is String) {
                event.setExtra(key, scrubText(value).orEmpty())
            }
        }
        event.tags?.entries?.toList()?.forEach { (key, value) ->
            val scrubbed = scrubText(value)
            if (scrubbed != null && scrubbed != value) {
                event.setTag(key, scrubbed)
            }
        }
        return event
    }
}
