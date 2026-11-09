package com.techvisiondz.techyshare.settings

enum class LanguageOption(val code: String, val displayName: String, val isRtl: Boolean) {
    ENGLISH("en", "English (LTR)", false),
    ARABIC("ar", "العربية (RTL)", true)
}
