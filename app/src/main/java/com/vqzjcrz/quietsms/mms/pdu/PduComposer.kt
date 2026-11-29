package com.vqzjcrz.quietsms.mms.pdu

import com.vqzjcrz.quietsms.core.Addresses
import java.io.ByteArrayOutputStream

internal class PduWriter {
    private val out = ByteArrayOutputStream()

    val size: Int get() = out.size()
    fun bytes(): ByteArray = out.toByteArray()

    fun octet(b: Int) = out.write(b and 0xFF)
    fun write(bytes: ByteArray) = out.write(bytes, 0, bytes.size)
    fun write(w: PduWriter) = write(w.bytes())

    fun shortInteger(v: Int) = octet((v and 0x7F) or 0x80)

    fun longInteger(v: Long) {
        var tmp = v
        val bytes = ArrayList<Int>()
        do {
            bytes.add((tmp and 0xFF).toInt())
            tmp = tmp ushr 8
        } while (tmp != 0L)
        octet(bytes.size)
        for (i in bytes.indices.reversed()) octet(bytes[i])
    }

    fun integerValue(v: Long) = if (v in 0..127) shortInteger(v.toInt()) else longInteger(v)

    fun uintvar(v: Long) {
        val groups = ArrayList<Int>()
        var tmp = v
        do {
            groups.add((tmp and 0x7F).toInt())
            tmp = tmp ushr 7
        } while (tmp != 0L)
        for (i in groups.indices.reversed()) octet(if (i > 0) groups[i] or 0x80 else groups[i])
    }

    fun valueLength(len: Int) {
        if (len <= 30) octet(len) else { octet(31); uintvar(len.toLong()) }
    }

    fun textString(s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        if (b.isNotEmpty() && (b[0].toInt() and 0xFF) >= 0x80) octet(0x7F)
        write(b)
        octet(0)
    }

    fun quotedString(s: String) {
        octet(0x22)
        write(s.toByteArray(Charsets.UTF_8))
        octet(0)
    }

    fun encodedString(s: String) {
        if (s.all { it.code in 0x20..0x7E }) {
            textString(s)
            return
        }
        val inner = PduWriter()
        inner.shortInteger(Mms.CHARSET_UTF8)
        inner.textString(s)
        valueLength(inner.size)
        write(inner)
    }
}

/** Builds outgoing PDUs: m-send-req, m-acknowledge-ind, m-notifyresp-ind. */
object PduComposer {

    data class OutgoingPart(
        val contentType: String,
        val data: ByteArray,
        val contentId: String,
        val contentLocation: String,
        val charset: Int = 0,
        val name: String? = null,
    )

    fun sendReq(
        recipients: List<String>,
        parts: List<OutgoingPart>,
        transactionId: String,
        subject: String? = null,
        dateSeconds: Long = System.currentTimeMillis() / 1000,
        requestDeliveryReport: Boolean = false,
    ): ByteArray {
        val w = PduWriter()
        header(w, Mms.F_MESSAGE_TYPE); w.octet(Mms.TYPE_SEND_REQ)
        header(w, Mms.F_TRANSACTION_ID); w.textString(transactionId)
        header(w, Mms.F_MMS_VERSION); w.shortInteger(Mms.VERSION_1_2)
        header(w, Mms.F_DATE); w.longInteger(dateSeconds)
        header(w, Mms.F_FROM); w.valueLength(1); w.octet(0x81) // insert-address-token
        for (r in recipients) {
            header(w, Mms.F_TO); w.encodedString(Addresses.toMmsAddress(r))
        }
        if (!subject.isNullOrBlank()) {
            header(w, Mms.F_SUBJECT); w.encodedString(subject)
        }
        header(w, Mms.F_MESSAGE_CLASS); w.octet(0x80) // personal
        val expiry = PduWriter().apply { octet(0x81); longInteger(7L * 24 * 3600) } // relative, 7 days
        header(w, Mms.F_EXPIRY); w.valueLength(expiry.size); w.write(expiry)
        header(w, Mms.F_PRIORITY); w.octet(0x81) // normal
        header(w, Mms.F_DELIVERY_REPORT); w.octet(if (requestDeliveryReport) Mms.YES else Mms.NO)
        header(w, Mms.F_READ_REPORT); w.octet(Mms.NO)

        // Content-Type: application/vnd.wap.multipart.related; start=<smil>; type=application/smil
        val smil = parts.firstOrNull { it.contentType.equals(Mms.CT_SMIL, true) }
        val ct = PduWriter()
        ct.shortInteger(WellKnown.code(Mms.CT_MULTIPART_RELATED))
        if (smil != null) {
            ct.shortInteger(WellKnown.P_START_OLD); ct.textString("<${smil.contentId}>")
            ct.shortInteger(WellKnown.P_TYPE_REL); ct.textString(Mms.CT_SMIL)
        }
        header(w, Mms.F_CONTENT_TYPE); w.valueLength(ct.size); w.write(ct)

        // Body
        w.uintvar(parts.size.toLong())
        for (p in parts) {
            val h = PduWriter()
            val pct = PduWriter()
            val code = WellKnown.code(p.contentType)
            if (code >= 0) pct.shortInteger(code) else pct.textString(p.contentType)
            if (p.charset != 0) {
                pct.shortInteger(WellKnown.P_CHARSET)
                pct.integerValue(p.charset.toLong())
            }
            if (p.name != null) {
                pct.shortInteger(WellKnown.P_NAME_OLD); pct.textString(p.name)
            }
            h.valueLength(pct.size); h.write(pct)
            h.shortInteger(WellKnown.H_CONTENT_LOCATION); h.textString(p.contentLocation)
            h.shortInteger(WellKnown.H_CONTENT_ID); h.quotedString("<${p.contentId}>")
            w.uintvar(h.size.toLong())
            w.uintvar(p.data.size.toLong())
            w.write(h)
            w.write(p.data)
        }
        return w.bytes()
    }

    fun acknowledgeInd(transactionId: String, reportAllowed: Boolean = false): ByteArray {
        val w = PduWriter()
        header(w, Mms.F_MESSAGE_TYPE); w.octet(Mms.TYPE_ACKNOWLEDGE_IND)
        header(w, Mms.F_TRANSACTION_ID); w.textString(transactionId)
        header(w, Mms.F_MMS_VERSION); w.shortInteger(Mms.VERSION_1_2)
        header(w, Mms.F_REPORT_ALLOWED); w.octet(if (reportAllowed) Mms.YES else Mms.NO)
        return w.bytes()
    }

    fun notifyRespInd(transactionId: String, status: Int, reportAllowed: Boolean = false): ByteArray {
        val w = PduWriter()
        header(w, Mms.F_MESSAGE_TYPE); w.octet(Mms.TYPE_NOTIFYRESP_IND)
        header(w, Mms.F_TRANSACTION_ID); w.textString(transactionId)
        header(w, Mms.F_MMS_VERSION); w.shortInteger(Mms.VERSION_1_2)
        header(w, Mms.F_STATUS); w.octet(status)
        header(w, Mms.F_REPORT_ALLOWED); w.octet(if (reportAllowed) Mms.YES else Mms.NO)
        return w.bytes()
    }

    /** A simple SMIL layout: one slide per media item, text on the first slide. */
    fun smil(textLocation: String?, media: List<Pair<String, String>>): String {
        val sb = StringBuilder()
        sb.append("<smil><head><layout><root-layout/>")
        sb.append("<region id=\"Image\" fit=\"meet\" top=\"0\" left=\"0\" height=\"80%\" width=\"100%\"/>")
        sb.append("<region id=\"Text\" top=\"80%\" left=\"0\" height=\"20%\" width=\"100%\"/>")
        sb.append("</layout></head><body>")
        if (media.isEmpty() && textLocation != null) {
            sb.append("<par dur=\"5000ms\"><text src=\"").append(textLocation).append("\" region=\"Text\"/></par>")
        }
        media.forEachIndexed { i, (location, mime) ->
            val tag = when {
                mime.startsWith("image/") -> "img"
                mime.startsWith("video/") -> "video"
                mime.startsWith("audio/") -> "audio"
                else -> "ref"
            }
            sb.append("<par dur=\"5000ms\">")
            sb.append("<").append(tag).append(" src=\"").append(location).append("\"")
            if (tag == "img" || tag == "video") sb.append(" region=\"Image\"")
            sb.append("/>")
            if (i == 0 && textLocation != null) {
                sb.append("<text src=\"").append(textLocation).append("\" region=\"Text\"/>")
            }
            sb.append("</par>")
        }
        sb.append("</body></smil>")
        return sb.toString()
    }

    private fun header(w: PduWriter, field: Int) = w.octet(field or 0x80)
}
