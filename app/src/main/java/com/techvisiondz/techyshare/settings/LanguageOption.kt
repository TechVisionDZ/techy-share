package com.techvisiondz.techyshare.settings

/**
 * Languages supported by Techy Share. `code` is the BCP-47 tag used to build
 * the per-app locale; [displayName] is the language's own native name and is
 * intentionally never translated.
 */
enum class LanguageOption(val code: String, val displayName: String, val isRtl: Boolean) {
    SYSTEM("system", "System default", false),
    ENGLISH("en", "English", false),
    ARABIC("ar", "العربية", true),
    FRENCH("fr", "Français", false),
    RUSSIAN("ru", "Русский", false);

    companion object {
        fun fromName(name: String?): LanguageOption? {
            return entries.firstOrNull { it.name == name }
        }

        fun fromCode(code: String?): LanguageOption? {
            if (code.isNullOrBlank()) return null
            val normalized = code.substringBefore('-').lowercase()
            return entries.firstOrNull { it.code == normalized }
        }
    }
}
