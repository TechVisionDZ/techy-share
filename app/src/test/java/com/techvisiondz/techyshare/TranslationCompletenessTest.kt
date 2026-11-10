package com.techvisiondz.techyshare

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Translation completeness gate for Techy Share.
 *
 * Validates that every user-facing string key exists in all supported
 * languages (English default, Arabic, French, Russian), that format arguments
 * match across languages, and that no translation is empty or duplicated.
 */
class TranslationCompletenessTest {

    private val supportedLocales = listOf("values", "values-ar", "values-fr", "values-ru")

    private fun resDir(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        )
        return candidates.firstOrNull { it.resolve("values/strings.xml").isFile }
            ?: error("Could not locate app res directory from ${File(".").absolutePath}")
    }

    private data class StringsFile(
        val keys: List<String>,
        val values: Map<String, String>
    )

    private fun parseStringsFile(localeDir: String): StringsFile {
        val file = resDir().resolve("$localeDir/strings.xml")
        assertTrue("Missing strings file: $file", file.isFile)
        val document = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(file)
        val nodes = document.getElementsByTagName("string")
        val keys = mutableListOf<String>()
        val values = mutableMapOf<String, String>()
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val name = node.attributes.getNamedItem("name").nodeValue
            keys.add(name)
            values[name] = node.textContent
        }
        return StringsFile(keys, values)
    }

    private fun formatArgs(value: String): List<String> {
        // Matches positional (%1$s, %3$d) and simple (%s, %d) format specifiers,
        // including the %% escape (filtered out).
        val regex = Regex("%(\\d+\\$)?[sdf]")
        val percentEncoded = value.replace("%%", "")
        return regex.findAll(percentEncoded).map { it.value }.sorted().toList()
    }

    @Test
    fun `all supported locales provide a strings file`() {
        supportedLocales.forEach { locale ->
            val file = resDir().resolve("$locale/strings.xml")
            assertTrue("Missing locale directory: $locale", file.isFile)
        }
    }

    @Test
    fun `every key in the default locale exists in all translations`() {
        val default = parseStringsFile("values")
        val defaultKeys = default.keys.distinct().toSet()
        supportedLocales.drop(1).forEach { locale ->
            val translated = parseStringsFile(locale)
            val translatedKeys = translated.keys.distinct().toSet()
            val missing = defaultKeys - translatedKeys
            assertTrue(
                "$locale is missing keys: $missing",
                missing.isEmpty()
            )
        }
    }

    @Test
    fun `translations declare no unknown keys`() {
        val default = parseStringsFile("values")
        val defaultKeys = default.keys.distinct().toSet()
        supportedLocales.drop(1).forEach { locale ->
            val translated = parseStringsFile(locale)
            val extra = translated.keys.distinct().toSet() - defaultKeys
            assertTrue(
                "$locale declares keys absent from the default locale: $extra",
                extra.isEmpty()
            )
        }
    }

    @Test
    fun `no duplicate keys in any locale`() {
        supportedLocales.forEach { locale ->
            val parsed = parseStringsFile(locale)
            val duplicates = parsed.keys.groupingBy { it }.eachCount().filterValues { it > 1 }
            assertTrue(
                "$locale contains duplicate keys: $duplicates",
                duplicates.isEmpty()
            )
        }
    }

    @Test
    fun `no empty translations`() {
        supportedLocales.forEach { locale ->
            val parsed = parseStringsFile(locale)
            val empty = parsed.values.filterValues { it.isBlank() }.keys
            assertTrue(
                "$locale contains empty values for: $empty",
                empty.isEmpty()
            )
        }
    }

    @Test
    fun `format arguments match the default locale`() {
        val default = parseStringsFile("values")
        supportedLocales.drop(1).forEach { locale ->
            val translated = parseStringsFile(locale)
            default.values.forEach { (key, defaultValue) ->
                val expected = formatArgs(defaultValue)
                val actual = formatArgs(translated.values[key] ?: error("Missing key '$key' in $locale"))
                assertTrue(
                    "$locale key '$key' format args differ: expected $expected, found $actual",
                    expected == actual
                )
            }
        }
    }

    @Test
    fun `language selector names are never translated`() {
        // These keys must be identical in every language: they are the native
        // names shown in the language picker.
        val neverTranslated = setOf(
            "language_english",
            "language_arabic",
            "language_french",
            "language_russian",
            "privacy_contact_email_value"
        )
        val expected = parseStringsFile("values")
        supportedLocales.drop(1).forEach { locale ->
            val translated = parseStringsFile(locale)
            neverTranslated.forEach { key ->
                assertEquals(
                    "$locale must not translate '$key'",
                    expected.values[key],
                    translated.values[key]
                )
            }
        }
    }

    @Test
    fun `required permission explanation keys are localized`() {
        val requiredKeys = setOf(
            "permission_gate_title",
            "permission_gate_rationale",
            "permission_gate_grant_btn",
            "permission_gate_open_settings",
            "permission_gate_permanently_denied",
            "permission_reason_nearby_wifi",
            "permission_reason_fine_location",
            "permission_reason_coarse_location",
            "permission_reason_bluetooth_scan",
            "permission_reason_bluetooth_connect",
            "error_location_disabled",
            "error_wifi_disabled",
            "error_wifi_unsupported"
        )
        supportedLocales.forEach { locale ->
            val parsed = parseStringsFile(locale)
            val missing = requiredKeys - parsed.values.keys
            assertTrue("$locale is missing permission strings: $missing", missing.isEmpty())
        }
    }

    @Test
    fun `phase 16 settings sub-page keys are localized`() {
        val requiredKeys = setOf(
            // Settings hub
            "topbar_toggle_theme",
            "settings_section_general",
            "settings_section_transfer",
            "settings_section_preferences",
            "settings_notifications_title",
            "settings_notifications_desc",
            "settings_permissions_title",
            "settings_permissions_desc",
            "settings_privacy_title",
            "settings_privacy_desc",
            "settings_about_title",
            "settings_about_desc",
            "about_build_word",
            // Notifications page
            "notif_channel_name",
            "notif_channel_description",
            "notif_enable_title",
            "notif_status_header",
            "notif_status_granted",
            "notif_status_needs_permission",
            "notif_status_permanently_denied",
            "notif_status_blocked",
            "notif_status_not_required",
            "notif_behavior_explanation",
            "notif_request_permission_btn",
            "notif_open_system_settings_btn",
            // Permissions page
            "perm_nearby_wifi_title",
            "perm_nearby_wifi_explanation",
            "perm_location_title",
            "perm_location_explanation",
            "perm_bluetooth_title",
            "perm_bluetooth_explanation",
            "perm_notifications_title",
            "perm_notifications_explanation",
            "perm_status_granted",
            "perm_status_not_granted",
            "perm_status_permanently_denied",
            "perm_status_not_required",
            "perm_action_request",
            "perm_action_open_settings",
            "perm_action_manage_notifications",
            // Privacy policy
            "privacy_overview_title",
            "privacy_data_handled_title",
            "privacy_storage_title",
            "privacy_connectivity_title",
            "privacy_security_title",
            "privacy_permissions_title",
            "privacy_sharing_title",
            "privacy_retention_title",
            "privacy_rights_title",
            "privacy_contact_title",
            "privacy_contact_email_value",
            // About page
            "about_tagline",
            "about_description",
            "about_developer_title",
            "about_contact_title",
            "about_copyright",
            "developer_info"
        )
        supportedLocales.forEach { locale ->
            val parsed = parseStringsFile(locale)
            val missing = requiredKeys - parsed.values.keys
            assertTrue("$locale is missing Phase 16 settings strings: $missing", missing.isEmpty())
        }
    }
}
