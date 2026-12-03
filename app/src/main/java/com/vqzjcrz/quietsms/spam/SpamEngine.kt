package com.vqzjcrz.quietsms.spam

import com.vqzjcrz.quietsms.core.Addresses

/**
 * Spam protection, kept deliberately simple: pick a level, optionally keep
 * a few plain lists. No regexes or priorities for the user to manage.
 */
enum class Protection { OFF, STANDARD, STRICT }

data class SpamSettings(
    val level: Protection = Protection.STANDARD,
    /** Let short-code senders (banks, 2FA, deliveries) through. */
    val allowCodes: Boolean = true,
    /** Numbers (any format) that always go to Spam. */
    val blockedNumbers: Set<String> = emptySet(),
    /** Words or phrases that send a stranger's text to Spam. */
    val blockedWords: Set<String> = emptySet(),
    /** Numbers that always reach the inbox. */
    val allowedNumbers: Set<String> = emptySet(),
)

data class IncomingMessage(
    val sender: String,
    val body: String,
    val isContact: Boolean,
    val messagedBefore: Boolean,
)

data class Verdict(val blocked: Boolean, val reason: String) {
    companion object {
        val INBOX = Verdict(false, "Delivered")
    }
}

object SpamEngine {

    /** Built-in scam patterns used by Standard and Strict. Label is shown on the "why" chip. */
    val SCAM_PATTERNS: List<Pair<String, Regex>> = listOf(
        "Toll scam" to "(toll|e-?z ?pass|sunpass|txtag|fastrak|peach ?pass|i-?pass|ntta|turnpike|dmv|traffic (ticket|violation)).{0,80}(unpaid|outstanding|overdue|balance|fee|penalt|suspen|final notice|due)",
        "Package scam" to "(usps|ups|fedex|dhl|parcel|package|shipment|delivery).{0,80}(redeliver|address (is )?(incomplete|invalid|incorrect|unclear)|unable to (be )?deliver|on hold|held at|confirm.{0,20}address|update.{0,20}address|customs fee)",
        "Prize scam" to "(you('ve| have)? (won|been selected)|claim your (prize|reward|gift)|free (gift|iphone|ipad)|gift ?card|congratulations.{0,40}(winner|selected|reward))",
        "Job scam" to "((remote|part.?time|online|work from home|flexible) (job|position|work|opportunit|role).{0,120}(\\$\\s?\\d|per (day|hour)|daily|salary|recruit))|((hiring|recruiter|hr).{0,60}(whatsapp|telegram))",
        "Bank phishing" to "(account|card|apple id|icloud|paypal|zelle|venmo|cash ?app|amazon|netflix|bank).{0,60}(suspended|locked|restricted|disabled|unusual|unauthori[sz]ed|verify|on hold|limited|deactivat)",
        "Loan offer" to "(pre-?approved|loan offer|debt relief|credit repair|cash advance|lower your (rate|payment)|consolidat.{0,10}debt)",
        "Stock tip" to "(stock (tip|alert|pick)s?|top (stock )?picks?\\b|buying opportunit|penny stocks?|hot stocks?|(stocks?|shares|ticker|nasdaq|nyse|otc).{0,100}(surge|soar|rally|breakout|undervalued|skyrocket|explod|near (its|their) lows|bottom))",
        // Unsolicited "Reply YES ... STOP to opt out" marketing. Skips real confirmations
        // (appointments, reservations, orders) that use the same wording.
        "Marketing from stranger" to "^(?!.*(confirm|appointment|appt|reservation|schedul|order|delivery|prescription|rx\\b)).*\\b(reply|text|respond)( with)? [\"'“]?(yes|y|info|interested|go)[\"'”]?\\b.{0,120}\\bstop\\b",
        "Crypto scam" to "(bitcoin|btc|crypto|usdt|ethereum|forex).{0,80}(invest|profit|return|earn|trading|opportunit)",
    ).map { (label, p) -> label to Regex(p, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)) }

    val LINK = Regex(
        "(?i)(https?://|www\\.|\\b[a-z0-9-]{2,}\\.(com|net|org|info|top|xyz|io|co|us|me|ly|link|click|app|site|online|shop|live|vip|cc|tk|biz|icu|cfd|sbs|lol|buzz)(/|\\b))",
    )

    fun evaluate(msg: IncomingMessage, s: SpamSettings): Verdict {
        val sender = Addresses.stripMmsType(msg.sender)
        if (s.allowedNumbers.any { sameSender(it, sender) }) return Verdict(false, "On your allow list")
        if (s.blockedNumbers.any { sameSender(it, sender) }) return Verdict(true, "Blocked number")
        if (msg.isContact) return Verdict(false, "Contact")
        if (msg.messagedBefore) return Verdict(false, "You've texted them")
        s.blockedWords.firstOrNull { wordRegex(it)?.containsMatchIn(msg.body) == true }?.let {
            return Verdict(true, "Blocked word: ${it.trim()}")
        }
        if (s.level == Protection.OFF) return Verdict.INBOX
        if (s.allowCodes && Addresses.isShortCode(sender)) return Verdict(false, "Verification code sender")
        SCAM_PATTERNS.firstOrNull { it.second.containsMatchIn(msg.body) }?.let { return Verdict(true, it.first) }
        if (Addresses.isEmail(sender)) return Verdict(true, "Email sender")
        if (LINK.containsMatchIn(msg.body)) return Verdict(true, "Link from stranger")
        if (s.level == Protection.STRICT) return Verdict(true, "Not in contacts")
        return Verdict.INBOX
    }

    fun sameSender(listed: String, sender: String): Boolean {
        val a = Addresses.normalize(listed)
        val b = Addresses.normalize(sender)
        return a.isNotEmpty() && (a == b || Addresses.looseEquals(a, b))
    }

    private fun wordRegex(word: String): Regex? {
        val w = word.trim()
        if (w.isEmpty()) return null
        val start = if (w.first().isLetterOrDigit()) "\\b" else ""
        val end = if (w.last().isLetterOrDigit()) "\\b" else ""
        return Regex(start + Regex.escape(w) + end, RegexOption.IGNORE_CASE)
    }
}
