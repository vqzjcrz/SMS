package com.vqzjcrz.quietsms.mms.pdu

/**
 * Minimal, self-contained MMS PDU model (OMA-WAP-MMS-ENC 1.2/1.3).
 * Only the fields this app needs are modelled; unknown headers are skipped.
 */
object Mms {
    // Message types (X-Mms-Message-Type values)
    const val TYPE_SEND_REQ = 0x80
    const val TYPE_SEND_CONF = 0x81
    const val TYPE_NOTIFICATION_IND = 0x82
    const val TYPE_NOTIFYRESP_IND = 0x83
    const val TYPE_RETRIEVE_CONF = 0x84
    const val TYPE_ACKNOWLEDGE_IND = 0x85
    const val TYPE_DELIVERY_IND = 0x86
    const val TYPE_READ_REC_IND = 0x87
    const val TYPE_READ_ORIG_IND = 0x88

    // Header field codes (without the 0x80 bit)
    const val F_BCC = 0x01
    const val F_CC = 0x02
    const val F_CONTENT_LOCATION = 0x03
    const val F_CONTENT_TYPE = 0x04
    const val F_DATE = 0x05
    const val F_DELIVERY_REPORT = 0x06
    const val F_DELIVERY_TIME = 0x07
    const val F_EXPIRY = 0x08
    const val F_FROM = 0x09
    const val F_MESSAGE_CLASS = 0x0A
    const val F_MESSAGE_ID = 0x0B
    const val F_MESSAGE_TYPE = 0x0C
    const val F_MMS_VERSION = 0x0D
    const val F_MESSAGE_SIZE = 0x0E
    const val F_PRIORITY = 0x0F
    const val F_READ_REPORT = 0x10
    const val F_REPORT_ALLOWED = 0x11
    const val F_RESPONSE_STATUS = 0x12
    const val F_RESPONSE_TEXT = 0x13
    const val F_SENDER_VISIBILITY = 0x14
    const val F_STATUS = 0x15
    const val F_SUBJECT = 0x16
    const val F_TO = 0x17
    const val F_TRANSACTION_ID = 0x18
    const val F_RETRIEVE_STATUS = 0x19
    const val F_RETRIEVE_TEXT = 0x1A
    const val F_READ_STATUS = 0x1B

    // Address type codes used in the telephony provider's addr table
    const val ADDR_FROM = 137
    const val ADDR_TO = 151
    const val ADDR_CC = 130
    const val ADDR_BCC = 129

    const val VERSION_1_2 = 0x12
    const val RESPONSE_OK = 0x80
    const val RETRIEVE_OK = 0x80
    const val STATUS_RETRIEVED = 0x81
    const val YES = 0x80
    const val NO = 0x81

    const val CHARSET_UTF8 = 106

    const val CT_MULTIPART_RELATED = "application/vnd.wap.multipart.related"
    const val CT_MULTIPART_MIXED = "application/vnd.wap.multipart.mixed"
    const val CT_SMIL = "application/smil"
    const val CT_TEXT = "text/plain"
}

class PduPart(
    var contentType: String,
    var data: ByteArray,
    var charset: Int = 0,
    var name: String? = null,
    var filename: String? = null,
    var contentId: String? = null,
    var contentLocation: String? = null,
) {
    val isText: Boolean get() = contentType.equals(Mms.CT_TEXT, true)
    val isSmil: Boolean get() = contentType.equals(Mms.CT_SMIL, true)

    fun text(): String = Charsets2.decode(data, charset)
}

class Pdu(var messageType: Int = 0) {
    var transactionId: String? = null
    var version: Int = Mms.VERSION_1_2
    /** Seconds since epoch. */
    var date: Long = 0
    /** null = insert-address-token (let the MMSC fill in our number). */
    var from: String? = null
    val to = mutableListOf<String>()
    val cc = mutableListOf<String>()
    val bcc = mutableListOf<String>()
    var subject: String? = null
    var contentLocation: String? = null
    var messageSize: Long = 0
    var expiry: Long = 0
    var expiryRelative: Boolean = false
    var messageClass: String? = null
    var messageId: String? = null
    var responseStatus: Int = 0
    var responseText: String? = null
    var status: Int = 0
    var retrieveStatus: Int = 0
    var retrieveText: String? = null
    var priority: Int = 0
    var deliveryReport: Int = 0
    var readReport: Int = 0
    var contentType: String? = null
    var contentTypeStart: String? = null
    var contentTypeType: String? = null
    val parts = mutableListOf<PduPart>()

    /** All text in the message body (excluding SMIL). */
    fun bodyText(): String = parts.filter { it.isText }.joinToString("\n") { it.text() }.trim()

    fun mediaParts(): List<PduPart> = parts.filter { !it.isText && !it.isSmil }
}

class PduException(msg: String) : Exception(msg)

/** MIBenum <-> java charset mapping for the charsets that show up in MMS. */
object Charsets2 {
    private val byMib = mapOf(
        3 to "US-ASCII", 4 to "ISO-8859-1", 5 to "ISO-8859-2", 6 to "ISO-8859-3", 7 to "ISO-8859-4",
        8 to "ISO-8859-5", 9 to "ISO-8859-6", 10 to "ISO-8859-7", 11 to "ISO-8859-8", 12 to "ISO-8859-9",
        17 to "Shift_JIS", 18 to "EUC-JP", 38 to "EUC-KR", 106 to "UTF-8", 113 to "GBK", 1000 to "UTF-16BE",
        1013 to "UTF-16BE", 1014 to "UTF-16LE", 1015 to "UTF-16", 2025 to "GB2312", 2026 to "Big5",
        2252 to "windows-1252",
    )

    fun nameFor(mib: Int): String = byMib[mib] ?: "UTF-8"

    fun mibFor(name: String): Int {
        val n = name.trim().lowercase()
        if (n == "utf8") return 106
        return byMib.entries.firstOrNull { it.value.lowercase() == n }?.key ?: 106
    }

    fun decode(bytes: ByteArray, mib: Int): String {
        if (bytes.isEmpty()) return ""
        val cs = try {
            java.nio.charset.Charset.forName(nameFor(if (mib == 0) 106 else mib))
        } catch (e: Exception) {
            Charsets.UTF_8
        }
        return String(bytes, cs)
    }
}
