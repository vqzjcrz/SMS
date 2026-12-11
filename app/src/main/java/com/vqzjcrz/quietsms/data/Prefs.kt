package com.vqzjcrz.quietsms.data

import android.content.Context
import android.content.SharedPreferences
import com.vqzjcrz.quietsms.spam.Protection
import com.vqzjcrz.quietsms.spam.SpamSettings


class Prefs(context: Context) {
    private val sp: SharedPreferences = context.applicationContext.getSharedPreferences("quietsms", Context.MODE_PRIVATE)

    private fun str(k: String, d: String) = sp.getString(k, d) ?: d
    private fun set(k: String): Set<String> = sp.getStringSet(k, emptySet())?.toSet() ?: emptySet()

    /** One of the theme ids in ui/theme/Themes.kt. */
    var theme: String
        get() = str("theme", "daylight")
        set(v) = sp.edit().putString("theme", v).apply()

    /** Daylight in light mode, Midnight in dark mode. */
    var followSystem: Boolean
        get() = sp.getBoolean("follow_system", false)
        set(v) = sp.edit().putBoolean("follow_system", v).apply()

    /** Numbers the user typed in as their own. */
    var userSelfNumbers: Set<String>
        get() = set("self_user")
        set(v) = sp.edit().putStringSet("self_user", v).apply()

    /** Numbers learned from MMS headers (1:1 MMS "To" is always us). */
    var learnedSelfNumbers: Set<String>
        get() = set("self_learned")
        set(v) = sp.edit().putStringSet("self_learned", v).apply()

    /** Numbers the user rejected as "not me". */
    var rejectedSelfNumbers: Set<String>
        get() = set("self_rejected")
        set(v) = sp.edit().putStringSet("self_rejected", v).apply()

    var pinned: Set<String>
        get() = set("pinned")
        set(v) = sp.edit().putStringSet("pinned", v).apply()

    var favorites: Set<String>
        get() = set("favorites")
        set(v) = sp.edit().putStringSet("favorites", v).apply()

    /** Your own order for pinned chats and favorites (conversation keys, top first). */
    var pinnedOrder: List<String>
        get() = str("pinned_order", "").split('\n').filter { it.isNotBlank() }
        set(v) = sp.edit().putString("pinned_order", v.joinToString("\n")).apply()

    var favoritesOrder: List<String>
        get() = str("favorites_order", "").split('\n').filter { it.isNotBlank() }
        set(v) = sp.edit().putString("favorites_order", v.joinToString("\n")).apply()

    var muted: Set<String>
        get() = set("muted")
        set(v) = sp.edit().putStringSet("muted", v).apply()

    var autoDownloadMms: Boolean
        get() = sp.getBoolean("auto_mms", true)
        set(v) = sp.edit().putBoolean("auto_mms", v).apply()

    /** Ask the carrier for full-size MMS media (see mms/MediaProfile.kt). */
    var hqMedia: Boolean
        get() = sp.getBoolean("hq_media", false)
        set(v) = sp.edit().putBoolean("hq_media", v).apply()

    var deliveryReports: Boolean
        get() = sp.getBoolean("delivery_reports", false)
        set(v) = sp.edit().putBoolean("delivery_reports", v).apply()

    /** Send long texts (more than this many SMS segments) as MMS instead. 0 = never. */
    var longTextAsMmsSegments: Int
        get() = sp.getInt("long_mms", 0)
        set(v) = sp.edit().putInt("long_mms", v).apply()

    var protection: Protection
        get() = runCatching { Protection.valueOf(str("protection", Protection.STANDARD.name)) }.getOrDefault(Protection.STANDARD)
        set(v) = sp.edit().putString("protection", v.name).apply()

    var allowCodes: Boolean
        get() = sp.getBoolean("allow_codes", true)
        set(v) = sp.edit().putBoolean("allow_codes", v).apply()

    /** No notification when something is caught. */
    var silentBlocking: Boolean
        get() = sp.getBoolean("silent_blocking", true)
        set(v) = sp.edit().putBoolean("silent_blocking", v).apply()

    /** Delete caught spam after this many days. 0 = keep forever. */
    var spamRetentionDays: Int
        get() = sp.getInt("spam_retention", 30)
        set(v) = sp.edit().putInt("spam_retention", v).apply()

    var blockedNumbers: Set<String>
        get() = set("blocked_numbers")
        set(v) = sp.edit().putStringSet("blocked_numbers", v).apply()

    var blockedWords: Set<String>
        get() = set("blocked_words")
        set(v) = sp.edit().putStringSet("blocked_words", v).apply()

    var allowedNumbers: Set<String>
        get() = set("allowed_numbers")
        set(v) = sp.edit().putStringSet("allowed_numbers", v).apply()

    fun spamSettings() = SpamSettings(protection, allowCodes, blockedNumbers, blockedWords, allowedNumbers)

    var lastSelfScan: Long
        get() = sp.getLong("self_scan", 0)
        set(v) = sp.edit().putLong("self_scan", v).apply()

    fun draftFor(key: String): String = str("draft:$key", "")
    fun setDraft(key: String, text: String) {
        if (text.isBlank()) sp.edit().remove("draft:$key").apply() else sp.edit().putString("draft:$key", text).apply()
    }
}
