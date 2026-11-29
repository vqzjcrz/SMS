package com.vqzjcrz.quietsms.core

/**
 * Pure helpers for phone numbers / MMS addresses. No Android dependencies so
 * the threading logic can be unit tested on the JVM.
 */
object Addresses {
    private val TYPE_SUFFIX = Regex("/TYPE=.*$", RegexOption.IGNORE_CASE)

    /** MMS addresses look like "+15551234567/TYPE=PLMN". */
    fun stripMmsType(raw: String): String = raw.replace(TYPE_SUFFIX, "").trim()

    fun isEmail(a: String): Boolean = a.contains('@')

    /** True if the string only contains digits and common dial punctuation. */
    fun isPhoneLike(a: String): Boolean {
        val s = a.trim()
        if (s.isEmpty()) return false
        var digits = 0
        for (c in s) {
            when {
                c.isDigit() -> digits++
                c == '+' || c == '-' || c == ' ' || c == '(' || c == ')' || c == '.' -> Unit
                else -> return false
            }
        }
        return digits > 0
    }

    fun digitsOnly(a: String): String = a.filter { it.isDigit() }

    /** Short codes (e.g. 2FA senders, carriers) are 3–6 digits. */
    fun isShortCode(a: String): Boolean {
        val s = stripMmsType(a)
        if (!isPhoneLike(s) || s.trim().startsWith("+")) return false
        val d = digitsOnly(s)
        return d.length in 3..6
    }

    /** Alphanumeric sender IDs ("AMAZON", "Chase") */
    fun isAlphanumericSender(a: String): Boolean {
        val s = stripMmsType(a)
        return s.isNotEmpty() && !isEmail(s) && !isPhoneLike(s)
    }

    private val TOLL_FREE = setOf("800", "833", "844", "855", "866", "877", "888")

    /** US/Canada toll-free numbers, which banks and services use for alerts. */
    fun isTollFree(a: String): Boolean {
        val s = stripMmsType(a)
        if (!isPhoneLike(s)) return false
        val n = normalize(s)
        return n.length == 12 && n.startsWith("+1") && n.substring(2, 5) in TOLL_FREE
    }

    /** Senders that are services rather than people: short codes, named senders, toll-free numbers. */
    fun isAutomatedSender(a: String): Boolean = isShortCode(a) || isAlphanumericSender(a) || isTollFree(a)

    /**
     * Pure-JVM normalization. [countryCode] is the calling code of the home
     * network ("1" for US/Canada). The Android layer prefers
     * PhoneNumberUtils.formatNumberToE164 and falls back to this.
     */
    fun normalize(raw: String, countryCode: String = "1"): String {
        val a = stripMmsType(raw)
        if (a.isEmpty()) return ""
        if (isEmail(a)) return a.lowercase()
        if (!isPhoneLike(a)) return a.lowercase().filter { it.isLetterOrDigit() }
        val d = digitsOnly(a)
        if (a.startsWith("+")) return "+$d"
        if (d.length <= 6) return d
        if (d.startsWith("00") && d.length > 8) return "+" + d.drop(2)
        if (countryCode == "1") {
            if (d.length == 10) return "+1$d"
            if (d.length == 11 && d.startsWith("1")) return "+$d"
            if (d.startsWith("011") && d.length > 10) return "+" + d.drop(3)
            return d
        }
        if (d.startsWith("0") && d.length in 8..12) return "+" + countryCode + d.drop(1)
        if (d.startsWith(countryCode) && d.length >= 10) return "+$d"
        return d
    }

    /**
     * Loose equality on already-normalized values, modelled on Android's
     * PHONE_NUMBERS_EQUAL: phone numbers match when their trailing digits
     * (up to 10, at least 7) agree.
     */
    fun looseEquals(a: String, b: String): Boolean {
        if (a == b) return a.isNotEmpty()
        if (!isPhoneLike(a) || !isPhoneLike(b)) return false
        val da = digitsOnly(a)
        val db = digitsOnly(b)
        if (da.length < 7 || db.length < 7) return false
        val n = minOf(da.length, db.length, 10)
        return da.takeLast(n) == db.takeLast(n)
    }

    /** Address format used inside an outgoing m-send-req. */
    fun toMmsAddress(raw: String): String {
        val a = stripMmsType(raw)
        if (isEmail(a)) return a
        if (isPhoneLike(a)) {
            val plus = if (a.startsWith("+")) "+" else ""
            return plus + digitsOnly(a) + "/TYPE=PLMN"
        }
        return a
    }
}
