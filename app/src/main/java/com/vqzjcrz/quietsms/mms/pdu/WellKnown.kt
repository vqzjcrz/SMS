package com.vqzjcrz.quietsms.mms.pdu

/** WAP-230-WSP Table 40: well-known content types (index = assigned number). */
internal object WellKnown {
    val CONTENT_TYPES = arrayOf(
        "*/*", "text/*", "text/html", "text/plain", "text/x-hdml", "text/x-ttml", "text/x-vCalendar",
        "text/x-vCard", "text/vnd.wap.wml", "text/vnd.wap.wmlscript", "text/vnd.wap.wta-event",
        "multipart/*", "multipart/mixed", "multipart/form-data", "multipart/byterantes",
        "multipart/alternative", "application/*", "application/java-vm",
        "application/x-www-form-urlencoded", "application/x-hdmlc", "application/vnd.wap.wmlc",
        "application/vnd.wap.wmlscriptc", "application/vnd.wap.wta-eventc", "application/vnd.wap.uaprof",
        "application/vnd.wap.wtls-ca-certificate", "application/vnd.wap.wtls-user-certificate",
        "application/x-x509-ca-cert", "application/x-x509-user-cert", "image/*", "image/gif",
        "image/jpeg", "image/tiff", "image/png", "image/vnd.wap.wbmp",
        "application/vnd.wap.multipart.*", "application/vnd.wap.multipart.mixed",
        "application/vnd.wap.multipart.form-data", "application/vnd.wap.multipart.byteranges",
        "application/vnd.wap.multipart.alternative", "application/xml", "text/xml",
        "application/vnd.wap.wbxml", "application/x-x968-cross-cert", "application/x-x968-ca-cert",
        "application/x-x968-user-cert", "text/vnd.wap.si", "application/vnd.wap.sic", "text/vnd.wap.sl",
        "application/vnd.wap.slc", "text/vnd.wap.co", "application/vnd.wap.coc",
        "application/vnd.wap.multipart.related", "application/vnd.wap.sia",
        "text/vnd.wap.connectivity-xml", "application/vnd.wap.connectivity-wbxml",
        "application/pkcs7-mime", "application/vnd.wap.hashed-certificate",
        "application/vnd.wap.signed-certificate", "application/vnd.wap.cert-response",
        "application/xhtml+xml", "application/wml+xml", "text/css", "application/vnd.wap.mms-message",
        "application/vnd.wap.rollover-certificate", "application/vnd.wap.locc+wbxml",
        "application/vnd.wap.loc+xml", "application/vnd.syncml.dm+wbxml", "application/vnd.syncml.dm+xml",
        "application/vnd.syncml.notification", "application/vnd.wap.xhtml+xml",
        "application/vnd.wv.csp.cir", "application/vnd.oma.dd+xml", "application/vnd.oma.drm.message",
        "application/vnd.oma.drm.content", "application/vnd.oma.drm.rights+xml",
        "application/vnd.oma.drm.rights+wbxml",
    )

    fun mime(code: Int): String = CONTENT_TYPES.getOrNull(code) ?: "application/octet-stream"

    fun code(mime: String): Int = CONTENT_TYPES.indexOfFirst { it.equals(mime, ignoreCase = true) }

    // WSP well-known parameter tokens (without the 0x80 bit)
    const val P_Q = 0x00
    const val P_CHARSET = 0x01
    const val P_LEVEL = 0x02
    const val P_TYPE = 0x03
    const val P_NAME_OLD = 0x05
    const val P_FILENAME_OLD = 0x06
    const val P_TYPE_REL = 0x09
    const val P_START_OLD = 0x0A
    const val P_START_INFO_OLD = 0x0B
    const val P_NAME = 0x17
    const val P_FILENAME = 0x18
    const val P_START = 0x19
    const val P_START_INFO = 0x1A

    // WSP well-known header fields used in multipart part headers
    const val H_CONTENT_LOCATION = 0x0E
    const val H_CONTENT_DISPOSITION_OLD = 0x2E
    const val H_CONTENT_ID = 0x40
    const val H_CONTENT_DISPOSITION = 0x45
}
