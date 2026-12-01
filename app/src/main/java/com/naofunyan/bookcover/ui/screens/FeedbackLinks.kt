package com.naofunyan.bookcover.ui.screens

import android.content.Context
import android.net.Uri
import com.naofunyan.bookcover.BuildConfig
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.hardware.DeviceProfile
import com.naofunyan.bookcover.localization.AppLocalization
import java.util.Locale

internal object FeedbackLinks {

    private const val GITHUB_NEW_ISSUE_BASE = "https://github.com/naofunyan/BookCover/issues/new"
    private const val SUPPORT_EMAIL = "naofunyan@gmail.com"

    /**
     * Per-language Google Form URLs.
     */
    private val GOOGLE_FORM_URLS: Map<String, String> = mapOf(
        "EN" to "https://forms.gle/KePMfxMTD1xXHkwM6",
        "VI" to "https://forms.gle/fzgXcTsg6gskzFNx9",
        "JA" to "",
        "ZH-CN" to "",
        "ZH-TW" to "",
        "KO" to "",
        "DE" to "",
        "FR" to "",
        "ES" to ""
    )

    fun resolveLocaleKey(
        selectedLanguageCode: String,
        systemLocale: Locale = Locale.getDefault()
    ): String {
        val raw = if (selectedLanguageCode.equals("SYSTEM", ignoreCase = true)) {
            val lang = systemLocale.language.uppercase(Locale.US)
            val country = systemLocale.country.uppercase(Locale.US)
            when {
                lang == "ZH" && (country == "TW" || country == "HK" || country == "MO") -> "ZH-TW"
                lang == "ZH" -> "ZH-CN"
                else -> lang
            }
        } else {
            selectedLanguageCode.uppercase(Locale.US)
        }
        return if (raw == "ZH") "ZH-CN" else raw
    }

    fun resolveGoogleFormUrl(
        selectedLanguageCode: String,
        formUrls: Map<String, String> = GOOGLE_FORM_URLS,
        systemLocale: Locale = Locale.getDefault()
    ): String? {
        val key = resolveLocaleKey(selectedLanguageCode, systemLocale)
        val localized = formUrls[key]?.trim().orEmpty()
        if (localized.isNotEmpty()) return localized
        return formUrls["EN"]?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun formatDeviceName(profile: DeviceProfile): String {
        val mfg = profile.manufacturer.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
        }
        return "$mfg ${profile.model}".trim()
    }

    fun buildClipboardDiagnosticsText(context: Context, profile: DeviceProfile): String {
        val localized = AppLocalization.localizedContext(context)
        return buildString {
            appendLine(localized.getString(R.string.feedback_diag_app, BuildConfig.VERSION_NAME, BuildConfig.FLAVOR_DISTRIBUTION))
            appendLine(localized.getString(R.string.feedback_diag_device, formatDeviceName(profile)))
            appendLine(localized.getString(R.string.feedback_diag_android, profile.androidRelease, profile.sdkInt))
            append(localized.getString(R.string.feedback_diag_display, profile.panelWidth, profile.panelHeight, profile.densityDpi))
        }
    }

    fun buildDeviceDiagnosticsBody(context: Context, profile: DeviceProfile): String {
        val localized = AppLocalization.localizedContext(context)
        return buildString {
            appendLine(localized.getString(R.string.feedback_diag_header))
            appendLine(buildClipboardDiagnosticsText(context, profile))
            appendLine("--------------------------")
            appendLine()
            append(localized.getString(R.string.feedback_diag_prompt))
        }
    }

    fun buildGithubIssueUrl(context: Context, profile: DeviceProfile): String {
        val body = buildDeviceDiagnosticsBody(context, profile)
        return "$GITHUB_NEW_ISSUE_BASE?body=${Uri.encode(body)}"
    }

    fun buildSupportMailtoUrl(context: Context, profile: DeviceProfile): String {
        val localized = AppLocalization.localizedContext(context)
        val subject = localized.getString(R.string.feedback_email_subject, BuildConfig.VERSION_NAME)
        val body = buildDeviceDiagnosticsBody(context, profile)
        return "mailto:$SUPPORT_EMAIL?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"
    }
}
