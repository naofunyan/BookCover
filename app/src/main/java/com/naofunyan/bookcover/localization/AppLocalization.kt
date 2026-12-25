package com.naofunyan.bookcover.localization

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.preferences.SyncPreferences
import java.util.Locale

data class AppLanguageOption(
    val code: String,
    @param:StringRes val nameRes: Int? = null,
    val fallbackName: String = "",
    @param:StringRes val nativeLabelRes: Int? = null,
    val fallbackNativeLabel: String = "",
    @param:StringRes val buttonLabelRes: Int? = null,
    val fallbackButtonLabel: String = fallbackNativeLabel.uppercase(Locale.US)
)

object AppLocalization {

    val languages = listOf(
        AppLanguageOption(
            code = "SYSTEM",
            nameRes = R.string.language_system_name,
            nativeLabelRes = R.string.language_system_native,
            buttonLabelRes = R.string.language_system_button
        ),
        AppLanguageOption(
            code = "EN",
            nameRes = R.string.language_english_name,
            fallbackNativeLabel = "English (US)",
            fallbackButtonLabel = "ENGLISH"
        ),
        AppLanguageOption(
            code = "VI",
            nameRes = R.string.language_vietnamese_name,
            fallbackNativeLabel = "Tiếng Việt",
            fallbackButtonLabel = "TIẾNG VIỆT"
        )
    )

    fun optionForCode(code: String): AppLanguageOption {
        return languages.firstOrNull { it.code.equals(code, ignoreCase = true) }
            ?: languages.first()
    }

    fun resolveLocale(languageCode: String): Locale {
        if (languageCode.equals("SYSTEM", ignoreCase = true)) {
            return Resources.getSystem().configuration.locales.get(0) ?: Locale.getDefault()
        }
        return when (languageCode.uppercase(Locale.US)) {
            "EN" -> Locale.US
            "VI" -> Locale.forLanguageTag("vi")
            "JA" -> Locale.JAPANESE
            "ZH", "ZH-CN" -> Locale.SIMPLIFIED_CHINESE
            "ZH-TW" -> Locale.TRADITIONAL_CHINESE
            "DE" -> Locale.GERMAN
            "FR" -> Locale.FRENCH
            "ES" -> Locale.forLanguageTag("es")
            else -> Locale.forLanguageTag(languageCode)
        }
    }

    fun resolveEffectiveLanguageCode(languageCode: String): String {
        val locale = runCatching { resolveLocale(languageCode) }
            .getOrElse { Locale.getDefault() }
        return locale.language.uppercase(Locale.US).ifBlank { "EN" }
    }

    fun buildLocalizedConfiguration(baseConfiguration: Configuration, languageCode: String): Configuration {
        val locale = resolveLocale(languageCode)
        return Configuration(baseConfiguration).apply {
            setLocale(locale)
        }
    }

    fun localizedContext(
        context: Context,
        languageCode: String = SyncPreferences(context).selectedLanguageCode
    ): Context {
        val config = buildLocalizedConfiguration(context.resources.configuration, languageCode)
        val configContext = context.createConfigurationContext(config)
        return LocalizedContextWrapper(context, configContext.resources)
    }

    private class LocalizedContextWrapper(
        base: Context,
        private val localizedResources: Resources
    ) : ContextWrapper(base) {
        override fun getResources(): Resources = localizedResources
    }
}
