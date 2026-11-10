package com.techvisiondz.techyshare.settings

/**
 * Pure helpers for the About page. All values that change over time (the
 * version) are passed in from PackageManager at runtime — never hardcoded.
 */
object AboutInfo {

    /**
     * Formats the human-readable version line, e.g. "1.4.2 (build 17)".
     *
     * @param versionName PackageManager's versionName; "–" when null.
     * @param versionCode PackageManager's longVersionCode.
     * @param buildWord localized word for "build" (e.g. "build", "конструкция").
     */
    fun formatVersion(
        versionName: String?,
        versionCode: Long,
        buildWord: String = "build"
    ): String {
        val name = versionName?.takeIf { it.isNotBlank() } ?: "–"
        return "$name ($buildWord $versionCode)"
    }
}
