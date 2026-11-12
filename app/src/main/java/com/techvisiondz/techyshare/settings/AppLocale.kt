package com.techvisiondz.techyshare.settings

import android.annotation.SuppressLint
import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Applies the user's language selection as the app's locale on every supported
 * Android version (app minSdk is 26).
 *
 * Mechanism:
 *  - Android 13+ (API 33): uses the platform per-app language mechanism
 *    ([LocaleManager]); the system applies, persists and recreates activities
 *    automatically. System Settings > Apps > Techy Share > Language stays in sync.
 *  - Android 12 and below: the stored preference is applied by wrapping the
 *    activity base context in [resolveContext] (called from
 *    `MainActivity.attachBaseContext`), and a language change recreates the
 *    activity.
 *
 * The preference file is read directly (same file and key as
 * SharedPreferencesSettingsRepository) because no repository can be created
 * as early as attachBaseContext.
 */
object AppLocale {

    private const val PREF_NAME = "techy_share_settings"
    private const val KEY_LANGUAGE = "language"

    /** Wraps the activity base context with the stored per-app locale. */
    fun resolveContext(base: Context): Context {
        val option = currentOption(base)
        return if (option == LanguageOption.SYSTEM) {
            base
        } else {
            wrap(base, option.code)
        }
    }

    /**
     * The effective language selection. On Android 13+ a language chosen from
     * the system per-app language settings wins; otherwise the in-app
     * preference is used. Defaults to SYSTEM for fresh installs so the app
     * follows the device language (Arabic, English, French or Russian).
     */
    fun currentOption(context: Context): LanguageOption {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = runCatching {
                context.getSystemService(LocaleManager::class.java)?.applicationLocales
            }.getOrNull()
            if (locales != null && !locales.isEmpty) {
                return LanguageOption.fromCode(locales[0].toLanguageTag()) ?: LanguageOption.SYSTEM
            }
        }
        val stored = prefs(context).getString(KEY_LANGUAGE, null)
        return LanguageOption.fromName(stored) ?: LanguageOption.SYSTEM
    }

    /**
     * Applies a language change immediately.
     * On Android 13+ the system applies per-app locales and recreates the
     * activity; below that the preference is persisted synchronously and the
     * activity is recreated so attachBaseContext rebuilds the configuration.
     */
    fun apply(activity: Activity, option: LanguageOption) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val localeManager = activity.getSystemService(LocaleManager::class.java)
                val locales = if (option == LanguageOption.SYSTEM) {
                    LocaleList.getEmptyLocaleList()
                } else {
                    LocaleList(Locale.forLanguageTag(option.code))
                }
                localeManager?.setApplicationLocales(locales)
            }
        } else {
            prefs(activity).edit().putString(KEY_LANGUAGE, option.name).apply()
            activity.recreate()
        }
    }

    @SuppressLint("AppBundleLocaleChanges")
    private fun wrap(base: Context, languageTag: String): Context {
        val locale = Locale.forLanguageTag(languageTag)
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLayoutDirection(locale)
        return base.createConfigurationContext(configuration)
    }

    private fun prefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    }
}
