package com.vqzjcrz.quietsms

import com.vqzjcrz.quietsms.core.AddressCanon
import com.vqzjcrz.quietsms.core.Addresses
import com.vqzjcrz.quietsms.core.Otp
import com.vqzjcrz.quietsms.mms.pdu.Mms
import com.vqzjcrz.quietsms.mms.pdu.PduComposer
import com.vqzjcrz.quietsms.mms.pdu.PduParser
import com.vqzjcrz.quietsms.spam.IncomingMessage
import com.vqzjcrz.quietsms.spam.Protection
import com.vqzjcrz.quietsms.spam.SpamEngine
import com.vqzjcrz.quietsms.spam.SpamSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressTests {
    @Test fun normalizesUsFormats() {
        assertEquals("+15551234567", Addresses.normalize("(555) 123-4567"))
        assertEquals("+15551234567", Addresses.normalize("1-555-123-4567"))
        assertEquals("+15551234567", Addresses.normalize("+1 555 123 4567"))
        assertEquals("+15551234567", Addresses.normalize("+15551234567/TYPE=PLMN"))
        assertEquals("72975", Addresses.normalize("72975"))
        assertEquals("bob@example.com", Addresses.normalize("Bob@Example.com"))
        assertEquals("amazon", Addresses.normalize("AMAZON"))
    }

    @Test fun looseEquality() {
        assertTrue(Addresses.looseEquals("+15551234567", "5551234567"))
        assertTrue(Addresses.looseEquals("+447700900123", "07700900123"))
        assertFalse(Addresses.looseEquals("+15551234567", "+15551234568"))
        assertFalse(Addresses.looseEquals("12345", "12345678"))
    }

    @Test fun shortCodesAndAlpha() {
        assertTrue(Addresses.isShortCode("72975"))
        assertFalse(Addresses.isShortCode("+15551234567"))
        assertTrue(Addresses.isAlphanumericSender("CHASE"))
    }
}

class CanonTests {
    private fun canon() = AddressCanon { Addresses.normalize(it) }

    @Test fun splitGroupThreadsCollapseToOneKey() {
        val me = "+15550001111"
        val c = canon()
        // Thread A: created when we sent (self excluded, national formatting)
        val threadA = listOf("(555) 222-3333", "555-444-5555")
        // Thread B: created by another app on receive (self left in, E.164 + /TYPE)
        val threadB = listOf("+15552223333/TYPE=PLMN", "+15554445555", "5550001111")
        // Thread C: bad import with 11-digit formatting
        val threadC = listOf("15554445555", "15552223333")
        (threadA + threadB + threadC + me).forEach { c.register(it) }
        val kA = AddressCanon.keyOf(c.participants(threadA, listOf(me)))
        val kB = AddressCanon.keyOf(c.participants(threadB, listOf(me)))
        val kC = AddressCanon.keyOf(c.participants(threadC, listOf(me)))
        assertEquals(kA, kB)
        assertEquals(kA, kC)
        assertEquals("+15552223333|+15554445555", kA)
    }

    @Test fun oneToOneDiffersFromGroup() {
        val c = canon()
        val one = c.participants(listOf("5552223333"), emptyList())
        val group = c.participants(listOf("5552223333", "5554445555"), emptyList())
        assertFalse(AddressCanon.keyOf(one) == AddressCanon.keyOf(group))
    }

    @Test fun noteToSelfKeepsSelf() {
        val c = canon()
        val p = c.participants(listOf("+15550001111"), listOf("5550001111"))
        assertEquals(listOf("+15550001111"), p)
    }
}

class SpamTests {
    private val std = SpamSettings()
    private fun msg(sender: String, body: String, contact: Boolean = false, before: Boolean = false) =
        IncomingMessage(sender, body, contact, before)

    @Test fun standardBlocksCommonScams() {
        val cases = listOf(
            "SunPass: You have an unpaid toll balance of $4.15. Pay now to avoid penalties" to "Toll scam",
            "USPS: Your package is on hold due to an incomplete address, update here" to "Package scam",
            "Congratulations! You've been selected for a $500 gift card" to "Prize scam",
            "Hi, we have a remote job opportunity, earn $300 per day, reply YES" to "Job scam",
            "Your Apple ID has been locked due to unusual activity" to "Bank phishing",
            "You're pre-approved for a loan offer up to $25,000" to "Loan offer",
            "Grow your bitcoin with our trading platform, 30% profit weekly" to "Crypto scam",
        )
        for ((body, reason) in cases) {
            val v = SpamEngine.evaluate(msg("+12125550199", body), std)
            assertTrue(body, v.blocked)
            assertEquals(reason, v.reason)
        }
    }

    @Test fun stockTipsAndReplyYesMarketingBlocked() {
        val iveda = "Iveda: A buying opportunity may be emerging as stocks approach bottom levels. Our top pick trades near its lows. Reply YES for it or STOP to opt out."
        assertEquals("Stock tip", SpamEngine.evaluate(msg("+12623266634", iveda), std).reason)
        assertTrue(SpamEngine.evaluate(msg("+12125550199", "Big savings this weekend only! Reply YES to get your coupon or STOP to opt out"), std).blocked)
        // Real confirmations with the same wording still arrive.
        assertFalse(SpamEngine.evaluate(msg("+12125550199", "Your appointment is Tue 3pm. Reply Y to confirm or STOP to opt out"), std).blocked)
        assertFalse(SpamEngine.evaluate(msg("+12125550199", "Can you text me yes or no before you stop by?"), std).blocked)
    }

    @Test fun normalTextsFromStrangersGetThrough() {
        assertFalse(SpamEngine.evaluate(msg("+12125550199", "Hey it's Jake from the gym, here's my number"), std).blocked)
        assertFalse(SpamEngine.evaluate(msg("+12125550199", "Your table for 4 is ready"), std).blocked)
    }

    @Test fun linksFromStrangersBlockedButNotFromPeopleYouKnow() {
        val body = "check this out secure-login.top/x"
        assertTrue(SpamEngine.evaluate(msg("+12125550199", body), std).blocked)
        assertFalse(SpamEngine.evaluate(msg("+12125550199", body, before = true), std).blocked)
        assertFalse(SpamEngine.evaluate(msg("+12125550199", body, contact = true), std).blocked)
    }

    @Test fun shortCodesAllowedWhenEnabled() {
        val body = "Your code is 123456. Track at example.com/x"
        assertFalse(SpamEngine.evaluate(msg("72975", body), std).blocked)
        assertTrue(SpamEngine.evaluate(msg("72975", body), std.copy(allowCodes = false)).blocked)
    }

    @Test fun emailSenders() {
        assertTrue(SpamEngine.evaluate(msg("promo@example.com", "hello"), std).blocked)
    }

    @Test fun strictOnlyLetsKnownPeopleThrough() {
        val strict = std.copy(level = Protection.STRICT)
        assertTrue(SpamEngine.evaluate(msg("+12125550199", "hey whats up"), strict).blocked)
        assertFalse(SpamEngine.evaluate(msg("+12125550199", "hey whats up", contact = true), strict).blocked)
        assertFalse(SpamEngine.evaluate(msg("72975", "Code 1234"), strict).blocked)
    }

    @Test fun offLetsEverythingThroughExceptYourLists() {
        val off = std.copy(level = Protection.OFF, blockedNumbers = setOf("(212) 555-0100"))
        assertFalse(SpamEngine.evaluate(msg("+12125550199", "unpaid toll balance fee"), off).blocked)
        assertTrue(SpamEngine.evaluate(msg("+12125550100", "hi"), off).blocked)
    }

    @Test fun listsMatchAnyFormatAndAllowWins() {
        val s = std.copy(blockedNumbers = setOf("212-555-0199"), allowedNumbers = setOf("+1 212 555 0123"), blockedWords = setOf("free spins"))
        assertTrue(SpamEngine.evaluate(msg("+12125550199", "hi"), s).blocked)
        assertFalse(SpamEngine.evaluate(msg("2125550123", "unpaid toll balance fee"), s).blocked)
        assertEquals("Blocked word: free spins", SpamEngine.evaluate(msg("+13105550100", "Get 50 FREE SPINS now"), s).reason)
        assertFalse(SpamEngine.evaluate(msg("+13105550100", "free spinsters club"), s).blocked)
    }
}

class PduTests {
    @Test fun sendReqRoundTrip() {
        val text = "Hey everyone 👋 dinner at 7?"
        val image = ByteArray(5000) { (it % 251).toByte() }
        val smil = PduComposer.smil("text_0.txt", listOf("image_0.jpg" to "image/jpeg"))
        val parts = listOf(
            PduComposer.OutgoingPart(Mms.CT_SMIL, smil.toByteArray(), "smil", "smil.xml", Mms.CHARSET_UTF8),
            PduComposer.OutgoingPart(Mms.CT_TEXT, text.toByteArray(), "text_0", "text_0.txt", Mms.CHARSET_UTF8),
            PduComposer.OutgoingPart("image/jpeg", image, "image_0", "image_0.jpg", name = "image_0.jpg"),
        )
        val bytes = PduComposer.sendReq(listOf("+15552223333", "(555) 444-5555"), parts, "T123", subject = "Plans ✨")
        val pdu = PduParser.parse(bytes)
        assertEquals(Mms.TYPE_SEND_REQ, pdu.messageType)
        assertEquals("T123", pdu.transactionId)
        assertEquals(listOf("+15552223333", "5554445555"), pdu.to)
        assertNull(pdu.from)
        assertEquals("Plans ✨", pdu.subject)
        assertEquals(Mms.CT_MULTIPART_RELATED, pdu.contentType)
        assertEquals("<smil>", pdu.contentTypeStart)
        assertEquals(Mms.CT_SMIL, pdu.contentTypeType)
        assertEquals(3, pdu.parts.size)
        assertEquals(text, pdu.bodyText())
        val img = pdu.mediaParts().single()
        assertEquals("image/jpeg", img.contentType)
        assertEquals("<image_0>", img.contentId)
        assertEquals("image_0.jpg", img.contentLocation)
        assertEquals("image_0.jpg", img.name)
        assertTrue(image.contentEquals(img.data))
    }

    @Test fun parsesNotificationInd() {
        // Hand-assembled m-notification-ind as a carrier would send it.
        val b = java.io.ByteArrayOutputStream()
        fun o(vararg x: Int) = x.forEach { b.write(it) }
        fun s(t: String) { b.write(t.toByteArray()); b.write(0) }
        o(0x8C, 0x82)                    // type notification-ind
        o(0x98); s("abc123")             // transaction id
        o(0x8D, 0x92)                    // version 1.2
        val from = "+15552223333/TYPE=PLMN"
        o(0x89, from.length + 2, 0x80); s(from) // From: value-length, address-present, text
        o(0x8A, 0x80)                    // class personal
        o(0x8E, 0x02, 0x1F, 0x40)        // size 8000
        o(0x88, 0x05, 0x81, 0x03, 0x09, 0x3A, 0x80) // expiry relative 604800
        o(0x83); s("http://mmsc.example.com/mms/abc123") // content-location
        val pdu = PduParser.parse(b.toByteArray())
        assertEquals(Mms.TYPE_NOTIFICATION_IND, pdu.messageType)
        assertEquals("abc123", pdu.transactionId)
        assertEquals("+15552223333", pdu.from)
        assertEquals(8000L, pdu.messageSize)
        assertEquals(604800L, pdu.expiry)
        assertTrue(pdu.expiryRelative)
        assertEquals("http://mmsc.example.com/mms/abc123", pdu.contentLocation)
    }

    @Test fun wellKnownTableIndices() {
        // Wire bytes must match WAP-230-WSP Table 40 exactly.
        val bytes = PduComposer.sendReq(listOf("+15552223333"), emptyList(), "t")
        // No SMIL -> Content-Type is the last header: 0x84, len 1, 0xB3, then 0 parts.
        val tail = bytes.takeLast(4).map { it.toInt() and 0xFF }
        assertEquals(listOf(0x84, 0x01, 0xB3, 0x00), tail) // multipart.related = 0x33
        val p = PduParser.parseMultipart(byteArrayOf(1, 1, 0, 0x9E.toByte()))
        assertEquals("image/jpeg", p.single().contentType) // 0x1E
        val q = PduParser.parseMultipart(byteArrayOf(1, 1, 0, 0xA0.toByte()))
        assertEquals("image/png", q.single().contentType) // 0x20
    }

    @Test fun acknowledgeInd() {
        val pdu = PduParser.parse(PduComposer.acknowledgeInd("tx9"))
        assertEquals(Mms.TYPE_ACKNOWLEDGE_IND, pdu.messageType)
        assertEquals("tx9", pdu.transactionId)
    }

    @Test fun longParts() {
        // Part > 127 bytes header/data lengths exercise uintvar paths; long recipient list uses value-length 31.
        val big = ByteArray(300_000) { 7 }
        val parts = listOf(PduComposer.OutgoingPart("video/mp4", big, "v", "v.mp4"))
        val many = (0 until 12).map { "+1555000${1000 + it}" }
        val pdu = PduParser.parse(PduComposer.sendReq(many, parts, "x", subject = "ü".repeat(40)))
        assertEquals(12, pdu.to.size)
        assertEquals("ü".repeat(40), pdu.subject)
        assertEquals(300_000, pdu.parts.single().data.size)
        assertEquals("video/mp4", pdu.parts.single().contentType)
    }
}

class InboxSortingTests {
    @Test fun automatedSenders() {
        assertTrue(Addresses.isAutomatedSender("72975"))
        assertTrue(Addresses.isAutomatedSender("CHASE"))
        assertTrue(Addresses.isAutomatedSender("+18885550123"))
        assertTrue(Addresses.isAutomatedSender("1 (833) 555-0123"))
        assertFalse(Addresses.isAutomatedSender("+15125550148"))
        assertFalse(Addresses.isAutomatedSender("friend@example.com"))
    }

    @Test fun findsCodes() {
        assertEquals("482913", Otp.find("Your Chase verification code is 482913. Don't share it."))
        assertEquals("553201", Otp.find("G-553201 is your Google verification code."))
        assertEquals("8812", Otp.find("8812 is your Uber code"))
        assertEquals("190455", Otp.find("Amazon: Your one-time passcode: 190455"))
        assertEquals("3341", Otp.find("Use code 3341 to sign in"))
        assertEquals(null, Otp.find("Your package will arrive by 8pm on 12/3"))
        assertEquals(null, Otp.find("Your appointment is at 1030 on Main St"))
        assertEquals(null, Otp.find("Pay $4200 now"))
    }
}
