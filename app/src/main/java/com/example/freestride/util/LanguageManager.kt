package com.example.freestride.util

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.example.freestride.widget.FreeStrideGlanceWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

data class LanguageOption(
    val tag: String?, // null = System default
    val nativeName: String,
    val englishName: String
)

object LanguageManager {
    private val widgetRefreshScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO.limitedParallelism(1)
    )

    private fun normalizeIndonesianTag(tag: String?): String? = when {
        tag.equals("in", ignoreCase = true) -> "id"
        else -> tag
    }
    /**
     * System default + all 50 supported locales using native display names.
     */
    val SUPPORTED_LANGUAGES: List<LanguageOption> = listOf(
        LanguageOption(null, "System default", "Follow device language"),
        LanguageOption("en", "English", "English"),
        LanguageOption("es", "Español", "Spanish"),
        LanguageOption("fr", "Français", "French"),
        LanguageOption("de", "Deutsch", "German"),
        LanguageOption("it", "Italiano", "Italian"),
        LanguageOption("pt-BR", "Português (Brasil)", "Portuguese (Brazil)"),
        LanguageOption("pt-PT", "Português (Portugal)", "Portuguese (Portugal)"),
        LanguageOption("nl", "Nederlands", "Dutch"),
        LanguageOption("sv", "Svenska", "Swedish"),
        LanguageOption("nb", "Norsk bokmål", "Norwegian Bokmål"),
        LanguageOption("da", "Dansk", "Danish"),
        LanguageOption("fi", "Suomi", "Finnish"),
        LanguageOption("is", "Íslenska", "Icelandic"),
        LanguageOption("pl", "Polski", "Polish"),
        LanguageOption("cs", "Čeština", "Czech"),
        LanguageOption("sk", "Slovenčina", "Slovak"),
        LanguageOption("hu", "Magyar", "Hungarian"),
        LanguageOption("ro", "Română", "Romanian"),
        LanguageOption("bg", "Български", "Bulgarian"),
        LanguageOption("el", "Ελληνικά", "Greek"),
        LanguageOption("hr", "Hrvatski", "Croatian"),
        LanguageOption("sr", "Српски", "Serbian"),
        LanguageOption("sl", "Slovenščina", "Slovenian"),
        LanguageOption("uk", "Українська", "Ukrainian"),
        LanguageOption("ru", "Русский", "Russian"),
        LanguageOption("tr", "Türkçe", "Turkish"),
        LanguageOption("ar", "العربية", "Arabic"),
        LanguageOption("he", "עברית", "Hebrew"),
        LanguageOption("fa", "فارسی", "Persian"),
        LanguageOption("ur", "اردو", "Urdu"),
        LanguageOption("hi", "हिन्दी", "Hindi"),
        LanguageOption("bn", "বাংলা", "Bengali"),
        LanguageOption("ta", "தமிழ்", "Tamil"),
        LanguageOption("te", "తెలుగు", "Telugu"),
        LanguageOption("mr", "मराठी", "Marathi"),
        LanguageOption("gu", "ગુજરાતી", "Gujarati"),
        LanguageOption("pa", "ਪੰਜਾਬੀ", "Punjabi"),
        LanguageOption("th", "ไทย", "Thai"),
        LanguageOption("vi", "Tiếng Việt", "Vietnamese"),
        LanguageOption("id", "Bahasa Indonesia", "Indonesian"),
        LanguageOption("ms", "Bahasa Melayu", "Malay"),
        LanguageOption("fil", "Filipino", "Filipino"),
        LanguageOption("zh-CN", "简体中文", "Chinese (Simplified)"),
        LanguageOption("zh-TW", "繁體中文", "Chinese (Traditional)"),
        LanguageOption("ja", "日本語", "Japanese"),
        LanguageOption("ko", "한국어", "Korean"),
        LanguageOption("sw", "Kiswahili", "Swahili"),
        LanguageOption("af", "Afrikaans", "Afrikaans"),
        LanguageOption("ca", "Català", "Catalan"),
        LanguageOption("eu", "Euskara", "Basque"),
        LanguageOption("cy", "Cymraeg", "Welsh")
    )

    val REQUIRED_50_QUALIFIERS: List<String> = listOf(
        "es", "fr", "de", "it", "pt-rBR", "pt-rPT", "nl", "sv", "nb", "da",
        "fi", "is", "pl", "cs", "sk", "hu", "ro", "bg", "el", "hr",
        "sr", "sl", "uk", "ru", "tr", "ar", "he", "fa", "ur", "hi",
        "bn", "ta", "te", "mr", "gu", "pa", "th", "vi", "in", "ms",
        "fil", "zh-rCN", "zh-rTW", "ja", "ko", "sw", "af", "ca", "eu", "cy"
    )

    fun getCurrentAppLanguageTag(fallbackPref: String?): String? {
        val locales = AppCompatDelegate.getApplicationLocales()
        val tag = if (!locales.isEmpty) {
            locales.toLanguageTags().split(",").firstOrNull()?.takeIf { it.isNotBlank() }
        } else {
            fallbackPref?.takeIf { it.isNotBlank() }
        }
        return normalizeIndonesianTag(tag)
    }

    fun displayNameForTag(tag: String?): String {
        if (tag.isNullOrBlank()) return "System default"
        val normalized = normalizeIndonesianTag(tag)
        return SUPPORTED_LANGUAGES.firstOrNull {
            it.tag.equals(tag, ignoreCase = true) || it.tag.equals(normalized, ignoreCase = true)
        }?.nativeName ?: tag
    }

    fun applyLanguage(context: Context, languageTag: String?) {
        val normalized = normalizeIndonesianTag(languageTag)
        val list = if (normalized.isNullOrBlank()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(normalized)
        }
        AppCompatDelegate.setApplicationLocales(list)
        val appContext = context.applicationContext
        widgetRefreshScope.launch {
            FreeStrideGlanceWidget.refreshAll(appContext)
        }
    }
}
