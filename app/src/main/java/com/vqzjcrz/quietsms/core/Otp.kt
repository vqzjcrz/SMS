package com.vqzjcrz.quietsms.core

/** Finds a one-time code in a verification text so it can be copied in one tap. */
object Otp {
    private val KEYWORD = Regex("(?i)(code|otp|passcode|pin|verification|verify|one[- ]time|2fa|security|login|sign[- ]in)")
    private val AFTER_KEYWORD = Regex("(?i)(?:code|otp|passcode|pin)(?:\\s+(?:is|:))?[\\s:#-]*([A-Z0-9]{0,2}-?\\d{4,8})\\b")
    private val BEFORE_KEYWORD = Regex("(?i)\\b(\\d{4,8})\\b\\s*(?:is your|is the|is our|as your)")
    private val G_PREFIX = Regex("\\bG-(\\d{6})\\b")
    private val STANDALONE = Regex("(?<![\\d$.,:/-])\\b(\\d{4,8})\\b(?![\\d.,:/%-])")

    fun find(text: String): String? {
        if (!KEYWORD.containsMatchIn(text)) return null
        G_PREFIX.find(text)?.let { return it.groupValues[1] }
        BEFORE_KEYWORD.find(text)?.let { return it.groupValues[1] }
        AFTER_KEYWORD.find(text)?.let { m ->
            val code = m.groupValues[1].filter { it.isDigit() }
            if (code.length in 4..8) return code
        }
        val all = STANDALONE.findAll(text).map { it.groupValues[1] }.filterNot { looksLikeYear(it) }.toList()
        return all.singleOrNull()
    }

    private fun looksLikeYear(s: String) = s.length == 4 && (s.startsWith("19") || s.startsWith("20"))
}
