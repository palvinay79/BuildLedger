package com.example.domain.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.text.TextUtils
import android.view.View
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class LanguageGroup {
    SYSTEM,
    STANDARD
}

data class AppLanguage(
    val tag: String,
    val bcp47Tag: String,
    val nativeName: String,
    val englishName: String,
    val flag: String,
    val group: LanguageGroup,
    val isRtl: Boolean = false
)

/**
 * Central, extensible catalog of all supported app languages.
 * English is always first and the default language, followed by all other supported languages
 * including Hindi and Urdu in a single unified list.
 * Adding a new language only requires appending an entry here, adding its
 * `res/values-<qualifier>/strings.xml` resource file, and listing it in `res/xml/locales_config.xml`.
 */
object SupportedLanguages {
    const val SYSTEM_DEFAULT_TAG = ""
    const val DEFAULT_LANGUAGE_TAG = "en"

    val systemDefault = AppLanguage(
        tag = SYSTEM_DEFAULT_TAG,
        bcp47Tag = "",
        nativeName = "System Default",
        englishName = "Follow device language",
        flag = "🌐",
        group = LanguageGroup.SYSTEM,
        isRtl = false
    )

    val all: List<AppLanguage> = listOf(
        // Default language (always first)
        AppLanguage("en", "en", "English", "English", "🇬🇧", LanguageGroup.STANDARD),

        // Other supported languages (including Hindi and Urdu)
        AppLanguage("hi", "hi", "हिन्दी", "Hindi", "🇮🇳", LanguageGroup.STANDARD),
        AppLanguage("ur", "ur", "اردو", "Urdu", "🇵🇰", LanguageGroup.STANDARD, isRtl = true),
        AppLanguage("es", "es", "Español", "Spanish", "🇪🇸", LanguageGroup.STANDARD),
        AppLanguage("fr", "fr", "Français", "French", "🇫🇷", LanguageGroup.STANDARD),
        AppLanguage("de", "de", "Deutsch", "German", "🇩🇪", LanguageGroup.STANDARD),
        AppLanguage("pt", "pt", "Português", "Portuguese", "🇵🇹", LanguageGroup.STANDARD),
        AppLanguage("ar", "ar", "العربية", "Arabic", "🇸🇦", LanguageGroup.STANDARD, isRtl = true),
        AppLanguage("zh-CN", "zh-CN", "简体中文", "Chinese (Simplified)", "🇨🇳", LanguageGroup.STANDARD),
        AppLanguage("zh-TW", "zh-TW", "繁體中文", "Chinese (Traditional)", "🇹🇼", LanguageGroup.STANDARD),
        AppLanguage("ja", "ja", "日本語", "Japanese", "🇯🇵", LanguageGroup.STANDARD),
        AppLanguage("ko", "ko", "한국어", "Korean", "🇰🇷", LanguageGroup.STANDARD),
        AppLanguage("ru", "ru", "Русский", "Russian", "🇷🇺", LanguageGroup.STANDARD),
        AppLanguage("it", "it", "Italiano", "Italian", "🇮🇹", LanguageGroup.STANDARD),
        AppLanguage("nl", "nl", "Nederlands", "Dutch", "🇳🇱", LanguageGroup.STANDARD),
        AppLanguage("tr", "tr", "Türkçe", "Turkish", "🇹🇷", LanguageGroup.STANDARD),
        AppLanguage("in", "id", "Bahasa Indonesia", "Indonesian", "🇮🇩", LanguageGroup.STANDARD),
        AppLanguage("ms", "ms", "Bahasa Melayu", "Malay", "🇲🇾", LanguageGroup.STANDARD),
        AppLanguage("th", "th", "ไทย", "Thai", "🇹🇭", LanguageGroup.STANDARD),
        AppLanguage("vi", "vi", "Tiếng Việt", "Vietnamese", "🇻🇳", LanguageGroup.STANDARD),
        AppLanguage("fa", "fa", "فارسی", "Persian", "🇮🇷", LanguageGroup.STANDARD, isRtl = true),
        AppLanguage("pl", "pl", "Polski", "Polish", "🇵🇱", LanguageGroup.STANDARD),
        AppLanguage("uk", "uk", "Українська", "Ukrainian", "🇺🇦", LanguageGroup.STANDARD),
        AppLanguage("iw", "he", "עברית", "Hebrew", "🇮🇱", LanguageGroup.STANDARD, isRtl = true)
    )

    val defaultLanguage: AppLanguage = all.first { it.tag == DEFAULT_LANGUAGE_TAG }

    fun findByTag(rawTag: String): AppLanguage? {
        val normalized = AppLocaleManager.normalizeTag(rawTag)
        if (normalized.isBlank()) return systemDefault
        return all.firstOrNull {
            it.tag.equals(normalized, ignoreCase = true) ||
                it.bcp47Tag.equals(normalized, ignoreCase = true)
        }
    }

    fun matchLocale(locale: Locale): AppLanguage {
        val lang = locale.language.lowercase(Locale.US)
        val country = locale.country.uppercase(Locale.US)
        val script = locale.script.lowercase(Locale.US)
        if (lang == "zh") {
            return if (script == "hant" || country in setOf("TW", "HK", "MO")) {
                all.first { it.tag == "zh-TW" }
            } else {
                all.first { it.tag == "zh-CN" }
            }
        }
        val normalized = AppLocaleManager.normalizeTag(lang)
        return all.firstOrNull {
            it.tag.equals(normalized, ignoreCase = true) ||
                it.bcp47Tag.equals(normalized, ignoreCase = true)
        } ?: defaultLanguage
    }
}

/**
 * Zero-dependency per-app locale manager compatible with Android API 24..36+.
 * Persists user language choice synchronously in SharedPreferences so cold starts,
 * WorkManager workers, BroadcastReceivers, PDF exports, and Jetpack Compose update
 * consistently without logging the user out or dropping navigation state.
 */
object AppLocaleManager {
    private const val PREFS_NAME = "buildledger_locale_prefs"
    private const val KEY_SELECTED_TAG = "selected_language_tag"

    private val rtlLanguageCodes = setOf("ar", "ur", "fa", "iw", "he", "ps", "sd", "yi")

    @Volatile
    private var capturedSystemLocale: Locale = Locale.getDefault()

    @Volatile
    private var initialized: Boolean = false

    private val _selectedTag = MutableStateFlow(SupportedLanguages.DEFAULT_LANGUAGE_TAG)
    val selectedTagFlow: StateFlow<String> = _selectedTag.asStateFlow()

    fun captureSystemLocaleIfNeeded() {
        if (!initialized) {
            capturedSystemLocale = Locale.getDefault()
        }
    }

    fun init(context: Context) {
        captureSystemLocaleIfNeeded()
        val saved = getSavedTag(context)
        val effectiveTag = syncWithAndroidSystemLocale(context, saved)
        initialized = true
        _selectedTag.value = effectiveTag
        Locale.setDefault(resolveLocale(effectiveTag))
    }

    fun getSystemDefaultLocale(): Locale = capturedSystemLocale

    fun getSavedTag(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_SELECTED_TAG)) {
            return SupportedLanguages.DEFAULT_LANGUAGE_TAG
        }
        return normalizeTag(prefs.getString(KEY_SELECTED_TAG, SupportedLanguages.DEFAULT_LANGUAGE_TAG).orEmpty())
    }

    fun setLanguage(context: Context, rawTag: String) {
        captureSystemLocaleIfNeeded()
        val normalized = normalizeTag(rawTag)
        val validTag = if (normalized.isBlank() || SupportedLanguages.findByTag(normalized) != null) {
            normalized
        } else {
            SupportedLanguages.DEFAULT_LANGUAGE_TAG
        }

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SELECTED_TAG, validTag)
            .commit()

        initialized = true
        val targetLocale = resolveLocale(validTag)
        Locale.setDefault(targetLocale)
        _selectedTag.value = validTag

        // Mirror to Android 13+ per-app system language settings when available
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val lm = context.getSystemService(LocaleManager::class.java)
                if (lm != null) {
                    val bcp47 = SupportedLanguages.findByTag(validTag)?.bcp47Tag.orEmpty()
                    lm.applicationLocales = if (validTag.isBlank() || bcp47.isBlank()) {
                        LocaleList.getEmptyLocaleList()
                    } else {
                        LocaleList.forLanguageTags(bcp47)
                    }
                }
            }
        }
    }

    fun normalizeTag(rawTag: String): String {
        val trimmed = rawTag.trim().replace('_', '-')
        if (trimmed.isBlank()) return SupportedLanguages.SYSTEM_DEFAULT_TAG
        val lower = trimmed.lowercase(Locale.US)
        return when {
            lower == "id" || lower.startsWith("id-") || lower == "in" -> "in"
            lower == "he" || lower.startsWith("he-") || lower == "iw" -> "iw"
            lower == "tl" || lower == "fil" || lower.startsWith("fil-") -> "fil"
            lower == "no" || lower == "nb" || lower.startsWith("nb-") -> "nb"
            lower == "zh-tw" || lower == "zh-hk" || lower == "zh-mo" || lower.startsWith("zh-hant") -> "zh-TW"
            lower == "zh" || lower == "zh-cn" || lower == "zh-sg" || lower.startsWith("zh-hans") -> "zh-CN"
            else -> {
                val exact = SupportedLanguages.all.firstOrNull {
                    it.tag.equals(trimmed, ignoreCase = true) ||
                        it.bcp47Tag.equals(trimmed, ignoreCase = true)
                }
                if (exact != null) return exact.tag
                val baseLang = lower.substringBefore('-')
                SupportedLanguages.all.firstOrNull {
                    it.tag.equals(baseLang, ignoreCase = true) ||
                        it.bcp47Tag.equals(baseLang, ignoreCase = true)
                }?.tag ?: trimmed
            }
        }
    }

    fun resolveLocale(rawTag: String = _selectedTag.value): Locale {
        val tag = normalizeTag(rawTag)
        if (tag.isBlank()) return capturedSystemLocale
        return when (tag) {
            "zh-CN" -> Locale.SIMPLIFIED_CHINESE
            "zh-TW" -> Locale.TRADITIONAL_CHINESE
            "in" -> Locale("in")
            "iw" -> Locale("iw")
            "fil" -> Locale.forLanguageTag("fil")
            "nb" -> Locale("nb")
            else -> {
                val matched = SupportedLanguages.findByTag(tag)
                if (matched != null) {
                    Locale.forLanguageTag(matched.bcp47Tag)
                } else {
                    Locale.ENGLISH
                }
            }
        }
    }

    fun isRtl(locale: Locale = resolveLocale(), tag: String = _selectedTag.value): Boolean {
        val normalized = normalizeTag(tag)
        if (normalized.isNotBlank()) {
            SupportedLanguages.findByTag(normalized)?.let { return it.isRtl }
        }
        val lang = locale.language.lowercase(Locale.US)
        if (lang in rtlLanguageCodes) return true
        return runCatching {
            TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL
        }.getOrDefault(false)
    }

    fun createLocalizedConfiguration(base: Context, tagOverride: String? = null): Configuration {
        val tag = tagOverride ?: getSavedTag(base)
        val locale = resolveLocale(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return config
    }

    fun localizedContext(base: Context, tagOverride: String? = null): Context {
        val config = createLocalizedConfiguration(base, tagOverride)
        val configCtx = base.createConfigurationContext(config)
        return LocalizedContextWrapper(base, configCtx.resources)
    }

    fun wrapBaseContext(base: Context): Context {
        captureSystemLocaleIfNeeded()
        val tag = getSavedTag(base)
        val locale = resolveLocale(tag)
        Locale.setDefault(locale)
        val config = createLocalizedConfiguration(base, tag)
        return base.createConfigurationContext(config)
    }

    fun activeLanguageOption(tag: String = _selectedTag.value): AppLanguage {
        val normalized = normalizeTag(tag)
        return if (normalized.isBlank()) {
            SupportedLanguages.systemDefault
        } else {
            SupportedLanguages.findByTag(normalized) ?: SupportedLanguages.systemDefault
        }
    }

    fun resolvedDisplayLanguage(tag: String = _selectedTag.value): AppLanguage {
        val normalized = normalizeTag(tag)
        return if (normalized.isBlank()) {
            SupportedLanguages.matchLocale(capturedSystemLocale)
        } else {
            SupportedLanguages.findByTag(normalized) ?: SupportedLanguages.all.first { it.tag == "en" }
        }
    }

    private fun syncWithAndroidSystemLocale(context: Context, savedTag: String): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return savedTag
        val systemAppTag = runCatching {
            val lm = context.getSystemService(LocaleManager::class.java)
            val locales = lm?.applicationLocales
            if (locales != null && !locales.isEmpty) {
                normalizeTag(locales[0].toLanguageTag())
            } else {
                null
            }
        }.getOrNull()

        if (!systemAppTag.isNullOrBlank() && savedTag.isBlank() && SupportedLanguages.findByTag(systemAppTag) != null) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SELECTED_TAG, systemAppTag)
                .apply()
            return systemAppTag
        }
        return savedTag
    }

    /**
     * Test helper to reset in-memory state cleanly between Robolectric tests.
     */
    internal fun resetForTesting(systemLocale: Locale = Locale.US) {
        capturedSystemLocale = systemLocale
        initialized = false
        _selectedTag.value = SupportedLanguages.DEFAULT_LANGUAGE_TAG
        Locale.setDefault(systemLocale)
    }
}

/**
 * ContextWrapper that preserves the underlying Activity (for CredentialManager, PrintManager,
 * and startActivity) while serving live localized Resources for Jetpack Compose stringResource().
 */
private class LocalizedContextWrapper(
    base: Context,
    private val localizedResources: Resources
) : ContextWrapper(base) {
    override fun getResources(): Resources = localizedResources
    override fun getAssets(): AssetManager = localizedResources.assets
}

