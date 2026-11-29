package com.vqzjcrz.quietsms.mms.pdu

import com.vqzjcrz.quietsms.core.Addresses

/** Low-level WSP/MMS primitive reader. */
internal class PduReader(private val buf: ByteArray, var pos: Int = 0, var limit: Int = buf.size) {

    fun hasMore() = pos < limit

    fun peek(): Int {
        if (pos >= limit) throw PduException("Unexpected end of PDU")
        return buf[pos].toInt() and 0xFF
    }

    fun read(): Int {
        if (pos >= limit) throw PduException("Unexpected end of PDU")
        return buf[pos++].toInt() and 0xFF
    }

    fun readBytes(n: Int): ByteArray {
        if (n < 0 || pos + n > limit) throw PduException("Length $n out of range")
        val r = buf.copyOfRange(pos, pos + n)
        pos += n
        return r
    }

    fun uintvar(): Long {
        var r = 0L
        repeat(5) {
            val b = read()
            r = (r shl 7) or (b and 0x7F).toLong()
            if (b and 0x80 == 0) return r
        }
        throw PduException("uintvar too long")
    }

    fun valueLength(): Int {
        val b = read()
        return when {
            b <= 30 -> b
            b == 31 -> uintvar().toInt()
            else -> throw PduException("Bad value-length $b")
        }
    }

    /** Text-string / Quoted-string: optional quote byte, then bytes up to NUL. */
    fun textBytes(): ByteArray {
        if (hasMore() && (peek() == 0x7F || peek() == 0x22)) pos++
        val start = pos
        while (pos < limit && buf[pos].toInt() != 0) pos++
        val r = buf.copyOfRange(start, pos)
        if (pos < limit) pos++ // NUL
        return r
    }

    fun text(): String = String(textBytes(), Charsets.UTF_8)

    fun shortInteger(): Int = read() and 0x7F

    fun longInteger(): Long {
        val len = read()
        if (len > 8) throw PduException("long-integer too long ($len)")
        var r = 0L
        repeat(len) { r = (r shl 8) or read().toLong() }
        return r
    }

    fun integerValue(): Long = if (peek() >= 0x80) shortInteger().toLong() else longInteger()

    /** Encoded-string-value: Text-string | Value-length Char-set Text-string */
    fun encodedString(): String {
        if (peek() <= 31) {
            val len = valueLength()
            val end = pos + len
            val charset = if (peek() >= 0x80) shortInteger() else if (peek() <= 30) longInteger().toInt() else 106
            val savedLimit = limit
            limit = minOf(end, savedLimit)
            val bytes = textBytes()
            limit = savedLimit
            pos = end
            return Charsets2.decode(bytes, charset)
        }
        return text()
    }

    /** Text-value: No-value | Token-text | Quoted-string */
    fun textValue(): String {
        if (peek() == 0) {
            pos++
            return ""
        }
        return text()
    }

    /** Skip one header value of unknown type using the generic WSP rules. */
    fun skipValue() {
        val b = peek()
        when {
            b >= 0x80 -> pos++
            b <= 30 -> { pos++; pos += b }
            b == 31 -> { pos++; val l = uintvar().toInt(); pos += l }
            else -> textBytes()
        }
        if (pos > limit) pos = limit
    }
}

internal class ContentTypeValue(
    val mime: String,
    var charset: Int = 0,
    var type: String? = null,
    var start: String? = null,
    var name: String? = null,
    var filename: String? = null,
)

object PduParser {

    fun parse(bytes: ByteArray): Pdu {
        val r = PduReader(bytes)
        val pdu = Pdu()
        while (r.hasMore()) {
            val b = r.peek()
            if (b < 0x80) {
                // Application-header: Token-text Application-specific-value
                r.textBytes()
                if (r.hasMore()) r.textBytes()
                continue
            }
            r.read()
            when (b and 0x7F) {
                Mms.F_MESSAGE_TYPE -> pdu.messageType = r.read()
                Mms.F_TRANSACTION_ID -> pdu.transactionId = r.text()
                Mms.F_MMS_VERSION -> pdu.version = if (r.peek() >= 0x80) r.shortInteger() else { r.textBytes(); Mms.VERSION_1_2 }
                Mms.F_DATE -> pdu.date = r.integerValue()
                Mms.F_FROM -> {
                    val len = r.valueLength()
                    val end = r.pos + len
                    val token = if (len > 0) r.read() else 0x81
                    pdu.from = if (token == 0x80 && r.pos < end) Addresses.stripMmsType(r.encodedString()) else null
                    r.pos = end
                }
                Mms.F_TO -> pdu.to += Addresses.stripMmsType(r.encodedString())
                Mms.F_CC -> pdu.cc += Addresses.stripMmsType(r.encodedString())
                Mms.F_BCC -> pdu.bcc += Addresses.stripMmsType(r.encodedString())
                Mms.F_SUBJECT -> pdu.subject = r.encodedString()
                Mms.F_CONTENT_LOCATION -> pdu.contentLocation = r.text()
                Mms.F_MESSAGE_SIZE -> pdu.messageSize = r.integerValue()
                Mms.F_EXPIRY, Mms.F_DELIVERY_TIME -> {
                    val field = b and 0x7F
                    val len = r.valueLength()
                    val end = r.pos + len
                    val token = r.read()
                    val v = r.integerValue()
                    if (field == Mms.F_EXPIRY) {
                        pdu.expiry = v
                        pdu.expiryRelative = token == 0x81
                    }
                    r.pos = end
                }
                Mms.F_MESSAGE_CLASS -> pdu.messageClass = if (r.peek() >= 0x80) {
                    when (r.read()) {
                        0x80 -> "personal"
                        0x81 -> "advertisement"
                        0x82 -> "informational"
                        0x83 -> "auto"
                        else -> "personal"
                    }
                } else r.text()
                Mms.F_MESSAGE_ID -> pdu.messageId = r.text()
                Mms.F_RESPONSE_STATUS -> pdu.responseStatus = r.read()
                Mms.F_RESPONSE_TEXT -> pdu.responseText = r.encodedString()
                Mms.F_STATUS -> pdu.status = r.read()
                Mms.F_RETRIEVE_STATUS -> pdu.retrieveStatus = r.read()
                Mms.F_RETRIEVE_TEXT -> pdu.retrieveText = r.encodedString()
                Mms.F_PRIORITY -> pdu.priority = r.read()
                Mms.F_DELIVERY_REPORT -> pdu.deliveryReport = r.read()
                Mms.F_READ_REPORT -> pdu.readReport = r.read()
                Mms.F_CONTENT_TYPE -> {
                    val ct = contentType(r)
                    pdu.contentType = ct.mime
                    pdu.contentTypeStart = ct.start
                    pdu.contentTypeType = ct.type
                    // Content-Type is always the last header; the body follows.
                    val body = r.readBytes(r.limit - r.pos)
                    parseBody(pdu, ct, body)
                    return pdu
                }
                else -> r.skipValue()
            }
        }
        return pdu
    }

    private fun parseBody(pdu: Pdu, ct: ContentTypeValue, body: ByteArray) {
        if (body.isEmpty()) return
        if (ct.mime.contains("multipart", ignoreCase = true)) {
            pdu.parts += parseMultipart(body)
        } else {
            pdu.parts += PduPart(contentType = ct.mime, data = body, charset = ct.charset, name = ct.name, filename = ct.filename)
        }
    }

    fun parseMultipart(body: ByteArray): List<PduPart> {
        val r = PduReader(body)
        val out = mutableListOf<PduPart>()
        val count = r.uintvar().toInt()
        for (i in 0 until count) {
            if (!r.hasMore()) break
            val headersLen = r.uintvar().toInt()
            val dataLen = r.uintvar().toInt()
            val headersStart = r.pos
            val headersEnd = headersStart + headersLen
            val savedLimit = r.limit
            r.limit = minOf(headersEnd, savedLimit)
            val ct = contentType(r)
            val part = PduPart(contentType = ct.mime, data = ByteArray(0), charset = ct.charset, name = ct.name, filename = ct.filename)
            var transferEncoding: String? = null
            while (r.pos < r.limit) {
                val b = r.peek()
                if (b >= 0x80) {
                    r.read()
                    when (b and 0x7F) {
                        WellKnown.H_CONTENT_LOCATION -> part.contentLocation = r.text()
                        WellKnown.H_CONTENT_ID -> part.contentId = r.text()
                        WellKnown.H_CONTENT_DISPOSITION, WellKnown.H_CONTENT_DISPOSITION_OLD -> {
                            if (r.peek() <= 31) {
                                val len = r.valueLength()
                                val end = r.pos + len
                                if (r.pos < end) {
                                    if (r.peek() >= 0x80) r.read() else r.textBytes()
                                    val tmp = ContentTypeValue("")
                                    parseParams(r, end, tmp)
                                    if (part.filename == null) part.filename = tmp.filename ?: tmp.name
                                }
                                r.pos = end
                            } else r.skipValue()
                        }
                        else -> r.skipValue()
                    }
                } else {
                    val name = r.text().lowercase()
                    val value = if (r.pos < r.limit) r.text() else ""
                    when (name) {
                        "content-location" -> part.contentLocation = value
                        "content-id" -> part.contentId = value
                        "content-transfer-encoding" -> transferEncoding = value.lowercase()
                    }
                }
            }
            r.limit = savedLimit
            r.pos = headersEnd
            var data = r.readBytes(minOf(dataLen, r.limit - r.pos))
            if (transferEncoding == "base64") {
                data = try {
                    java.util.Base64.getMimeDecoder().decode(data)
                } catch (e: Exception) {
                    data
                }
            }
            part.data = data
            if (part.contentType.contains("multipart", ignoreCase = true)) {
                // Nested multipart (e.g. multipart/alternative): flatten it.
                val nested = try { parseMultipart(data) } catch (e: Exception) { emptyList() }
                if (nested.isNotEmpty()) out += nested else out += part
            } else {
                out += part
            }
        }
        return out
    }

    internal fun contentType(r: PduReader): ContentTypeValue {
        val b = r.peek()
        if (b >= 0x80) {
            r.read()
            return ContentTypeValue(WellKnown.mime(b and 0x7F))
        }
        if (b > 31) return ContentTypeValue(r.text())
        val len = r.valueLength()
        val end = r.pos + len
        if (len == 0) return ContentTypeValue("application/octet-stream")
        val mime = when {
            r.peek() >= 0x80 -> WellKnown.mime(r.read() and 0x7F)
            r.peek() <= 30 -> WellKnown.mime(r.longInteger().toInt())
            else -> r.text()
        }
        val ct = ContentTypeValue(mime)
        parseParams(r, end, ct)
        r.pos = end
        return ct
    }

    internal fun parseParams(r: PduReader, end: Int, ct: ContentTypeValue) {
        while (r.pos < end) {
            val b = r.peek()
            if (b >= 0x80) {
                r.read()
                when (b and 0x7F) {
                    WellKnown.P_CHARSET -> ct.charset = when {
                        r.peek() >= 0x80 -> r.shortInteger()
                        r.peek() <= 30 -> r.longInteger().toInt()
                        else -> Charsets2.mibFor(r.text())
                    }
                    WellKnown.P_TYPE, WellKnown.P_TYPE_REL -> ct.type = when {
                        r.peek() >= 0x80 -> WellKnown.mime(r.read() and 0x7F)
                        r.peek() in 1..30 -> WellKnown.mime(r.longInteger().toInt())
                        else -> r.textValue()
                    }
                    WellKnown.P_START, WellKnown.P_START_OLD -> ct.start = r.textValue()
                    WellKnown.P_NAME, WellKnown.P_NAME_OLD -> ct.name = r.textValue()
                    WellKnown.P_FILENAME, WellKnown.P_FILENAME_OLD -> ct.filename = r.textValue()
                    WellKnown.P_Q -> r.uintvar()
                    else -> r.skipValue()
                }
            } else if (b == 0) {
                r.read()
            } else {
                val name = r.text().lowercase()
                if (r.pos >= end) break
                val v = r.peek()
                val value = if (v >= 0x80 || v in 1..30) r.integerValue().toString() else r.textValue()
                when (name) {
                    "charset" -> ct.charset = value.toIntOrNull() ?: Charsets2.mibFor(value)
                    "type" -> ct.type = value
                    "start" -> ct.start = value
                    "name" -> ct.name = value
                    "filename" -> ct.filename = value
                }
            }
        }
    }
}
