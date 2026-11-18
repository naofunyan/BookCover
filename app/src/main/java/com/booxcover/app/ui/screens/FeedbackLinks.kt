package com.booxcover.app.ui.screens

import android.net.Uri
import com.booxcover.app.BuildConfig
import com.booxcover.app.hardware.DeviceProfile
import java.util.Locale

internal object FeedbackLinks {

    private const val GITHUB_NEW_ISSUE_BASE = "https://github.com/naofunyan/BooxCover/issues/new"
    const val SUPPORT_EMAIL = "naofunyan@gmail.com"

    /**
     * Per-language Google Form URLs.
     */
    private val GOOGLE_FORM_URLS: Map<String, String> = mapOf(
        "EN" to "",
        "VI" to "",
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

    fun buildClipboardDiagnosticsText(profile: DeviceProfile): String {
        val mfg = profile.manufacturer.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
        }
        return buildString {
            appendLine("App: BooxCover v${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR_DISTRIBUTION})")
            appendLine("Device: $mfg ${profile.model}".trim())
            appendLine("Android: ${profile.androidRelease} (API ${profile.sdkInt})")
            append("Display: ${profile.panelWidth} x ${profile.panelHeight} px (${profile.densityDpi} DPI)")
        }
    }

    fun buildDeviceDiagnosticsBody(profile: DeviceProfile): String {
        return buildString {
            appendLine("--- Device Diagnostics ---")
            appendLine(buildClipboardDiagnosticsText(profile))
            appendLine("--------------------------")
            appendLine()
            append("Describe the bug or suggestion:")
        }
    }

    fun buildGithubIssueUrl(profile: DeviceProfile): String {
        val body = buildDeviceDiagnosticsBody(profile)
        return "$GITHUB_NEW_ISSUE_BASE?body=${Uri.encode(body)}"
    }

    fun buildSupportMailtoUrl(profile: DeviceProfile): String {
        val subject = "BooxCover v${BuildConfig.VERSION_NAME} Feedback"
        val body = buildDeviceDiagnosticsBody(profile)
        return "mailto:$SUPPORT_EMAIL?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"
    }
}
