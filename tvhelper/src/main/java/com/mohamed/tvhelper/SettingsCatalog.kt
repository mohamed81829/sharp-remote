package com.mohamed.tvhelper

import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Allowlist of TV settings sections openable via tvhelper://settings/<name>.
 *
 * Each section lists Android Settings actions to try in order. Android TV
 * ships TvSettings, which handles most android.settings.* actions but not
 * all of them on every vendor build, so every section falls back to the
 * main Settings screen instead of failing silently.
 *
 * Deliberately NOT included: factory reset and anything destructive.
 * Opening a screen is all the helper ever does; changing values stays
 * with the person holding the remote.
 */
object SettingsCatalog {

    data class Section(val label: String, val actions: List<String>)

    private fun section(label: String, vararg actions: String) =
        Section(label, actions.toList() + Settings.ACTION_SETTINGS)

    val SECTIONS: Map<String, Section> = mapOf(
        "main" to section("الإعدادات", Settings.ACTION_SETTINGS),
        "network" to section(
            "الشبكة والإنترنت",
            Settings.ACTION_WIFI_SETTINGS,
            Settings.ACTION_WIRELESS_SETTINGS,
            Settings.ACTION_NETWORK_OPERATOR_SETTINGS
        ),
        "wifi" to section("الواي فاي", Settings.ACTION_WIFI_SETTINGS),
        "bluetooth" to section("البلوتوث", Settings.ACTION_BLUETOOTH_SETTINGS),
        "apps" to section(
            "التطبيقات",
            Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS,
            Settings.ACTION_APPLICATION_SETTINGS
        ),
        "storage" to section(
            "وحدة التخزين",
            Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
            Settings.ACTION_MEMORY_CARD_SETTINGS
        ),
        "device" to section(
            "تفضيلات الجهاز",
            Settings.ACTION_DEVICE_INFO_SETTINGS,
            Settings.ACTION_SETTINGS
        ),
        "about" to section("حول الجهاز", Settings.ACTION_DEVICE_INFO_SETTINGS),
        "display" to section("العرض والصورة", Settings.ACTION_DISPLAY_SETTINGS),
        "sound" to section("الصوت", Settings.ACTION_SOUND_SETTINGS),
        "accessibility" to section("إمكانية الوصول", Settings.ACTION_ACCESSIBILITY_SETTINGS),
        "language" to section(
            "اللغة والإدخال",
            Settings.ACTION_LOCALE_SETTINGS,
            Settings.ACTION_INPUT_METHOD_SETTINGS
        ),
        "keyboard" to section("لوحة المفاتيح", Settings.ACTION_INPUT_METHOD_SETTINGS),
        "datetime" to section("التاريخ والوقت", Settings.ACTION_DATE_SETTINGS),
        "accounts" to section("الحسابات", Settings.ACTION_SYNC_SETTINGS, Settings.ACTION_ADD_ACCOUNT),
        "security" to section("الأمان", Settings.ACTION_SECURITY_SETTINGS),
        "privacy" to section("الخصوصية", Settings.ACTION_PRIVACY_SETTINGS),
        "notifications" to section(
            "الإشعارات",
            Settings.ACTION_APP_NOTIFICATION_SETTINGS,
            Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
        ),
        "home" to section("الشاشة الرئيسية", Settings.ACTION_HOME_SETTINGS),
        "search" to section("البحث", Settings.ACTION_SEARCH_SETTINGS),
        "voice" to section("المساعد الصوتي", Settings.ACTION_VOICE_INPUT_SETTINGS),
        "captions" to section("الترجمة المرئية", Settings.ACTION_CAPTIONING_SETTINGS),
        "developer" to section("خيارات المطور", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
        // ACTION_SYSTEM_UPDATE_SETTINGS is @hide in the SDK; use the literal action.
        "update" to section("تحديث النظام", "android.settings.SYSTEM_UPDATE_SETTINGS"),
        "battery" to section("الطاقة", Settings.ACTION_BATTERY_SAVER_SETTINGS),
        "location" to section("الموقع", Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        "nfc" to section("NFC", Settings.ACTION_NFC_SETTINGS),
        "cast" to section("البث", Settings.ACTION_CAST_SETTINGS),
        "dream" to section("شاشة التوقف", Settings.ACTION_DREAM_SETTINGS),
        "print" to section("الطباعة", Settings.ACTION_PRINT_SETTINGS)
    )

    val ALIASES: Map<String, String> = mapOf(
        "settings" to "main",
        "internet" to "network",
        "wi-fi" to "wifi",
        "applications" to "apps",
        "allapps" to "apps",
        "memory" to "storage",
        "devicepreferences" to "device",
        "preferences" to "device",
        "deviceinfo" to "about",
        "info" to "about",
        "picture" to "display",
        "audio" to "sound",
        "input" to "language",
        "date" to "datetime",
        "time" to "datetime",
        "account" to "accounts",
        "energy" to "battery",
        "power" to "battery",
        "screensaver" to "dream"
    )

    fun resolve(name: String): Section? {
        val key = name.lowercase().trim()
        return SECTIONS[ALIASES[key] ?: key]
    }

    /** Opens the section; returns its label, or null if unknown/unresolvable. */
    fun open(context: Context, name: String): String? {
        val section = resolve(name) ?: return null
        for (action in section.actions) {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolves = try {
                context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
            } catch (_: Exception) {
                false
            }
            if (!resolves) continue
            try {
                context.startActivity(intent)
                return section.label
            } catch (_: Exception) {
                // try next action
            }
        }
        return null
    }
}
