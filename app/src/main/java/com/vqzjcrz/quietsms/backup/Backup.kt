package com.vqzjcrz.quietsms.backup

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.Telephony
import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import com.vqzjcrz.quietsms.core.AddressCanon
import com.vqzjcrz.quietsms.core.Addresses
import com.vqzjcrz.quietsms.data.Prefs
import com.vqzjcrz.quietsms.data.SelfNumbers
import com.vqzjcrz.quietsms.data.SmsStore
import com.vqzjcrz.quietsms.data.PhoneNorm
import com.vqzjcrz.quietsms.mms.pdu.Mms
import com.vqzjcrz.quietsms.mms.pdu.Pdu
import com.vqzjcrz.quietsms.mms.pdu.PduPart
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Import / export.
 *
 * Export writes a zip with messages.ndjson + data/ in the same layout as
 * "SMS Import / Export" (sms-ie), so the backup is portable.
 *
 * Import accepts that format, QuietSMS's own exports, and Fossify Messages JSON
 * exports. Every message is routed through QuietSMS's participant-key threading
 * (your own number removed, number formats unified), which is what keeps an
 * imported group from landing in several threads.
 */
object Backup {

    data class Progress(val done: Int, val total: Int, val stage: String)
    data class ImportReport(val sms: Int, val mms: Int, val skippedDuplicates: Int, val failed: Int)
    data class ExportReport(val sms: Int, val mms: Int)

    // ------------------------------------------------------------------ export

    fun export(context: Context, target: Uri, onProgress: (Progress) -> Unit): ExportReport {
        val cr = context.contentResolver
        var smsCount = 0
        var mmsCount = 0
        cr.openOutputStream(target)?.use { os ->
            ZipOutputStream(os.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("messages.ndjson"))
                val dataEntries = ArrayList<Pair<String, Long>>()
                cr.query(Telephony.Sms.CONTENT_URI, null, null, null, "date ASC")?.use { c ->
                    val total = c.count
                    while (c.moveToNext()) {
                        val o = rowToJson(c)
                        zip.write((o.toString() + "\n").toByteArray())
                        smsCount++
                        if (smsCount % 200 == 0) onProgress(Progress(smsCount, total, "Text messages"))
                    }
                }
                cr.query(Telephony.Mms.CONTENT_URI, null, "m_type IN (${Mms.TYPE_SEND_REQ},${Mms.TYPE_RETRIEVE_CONF})", null, "date ASC")?.use { c ->
                    val total = c.count
                    while (c.moveToNext()) {
                        val o = rowToJson(c)
                        val id = o.optLong("_id")
                        val addrs = JSONArray()
                        var sender: JSONObject? = null
                        cr.query(Uri.parse("content://mms/$id/addr"), null, null, null, null)?.use { a ->
                            while (a.moveToNext()) {
                                val ao = rowToJson(a)
                                if (ao.optInt("type") == Mms.ADDR_FROM) sender = ao else addrs.put(ao)
                            }
                        }
                        sender?.let { o.put("__sender_address", it) }
                        o.put("__recipient_addresses", addrs)
                        val parts = JSONArray()
                        cr.query(Uri.parse("content://mms/$id/part"), null, null, null, null)?.use { p ->
                            while (p.moveToNext()) {
                                val po = rowToJson(p)
                                val dataPath = po.optString("_data", "")
                                if (dataPath.isNotEmpty() && po.isNull("text")) {
                                    val name = File(dataPath).name
                                    dataEntries += ("data/$name" to po.optLong("_id"))
                                }
                                parts.put(po)
                            }
                        }
                        o.put("__parts", parts)
                        zip.write((o.toString() + "\n").toByteArray())
                        mmsCount++
                        if (mmsCount % 50 == 0) onProgress(Progress(mmsCount, total, "Multimedia messages"))
                    }
                }
                zip.closeEntry()
                dataEntries.forEachIndexed { i, (name, partId) ->
                    try {
                        cr.openInputStream(Uri.parse("content://mms/part/$partId"))?.use { input ->
                            zip.putNextEntry(ZipEntry(name))
                            input.copyTo(zip)
                            zip.closeEntry()
                        }
                    } catch (e: Exception) {
                        // skip unreadable attachment
                    }
                    if (i % 20 == 0) onProgress(Progress(i, dataEntries.size, "Attachments"))
                }
            }
        } ?: error("Couldn't open the destination file")
        return ExportReport(smsCount, mmsCount)
    }

    private fun rowToJson(c: Cursor): JSONObject {
        val o = JSONObject()
        for (i in 0 until c.columnCount) {
            val name = c.getColumnName(i)
            when (c.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> Unit
                Cursor.FIELD_TYPE_INTEGER -> o.put(name, c.getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> o.put(name, c.getDouble(i))
                Cursor.FIELD_TYPE_STRING -> o.put(name, c.getString(i))
                Cursor.FIELD_TYPE_BLOB -> o.put(name, Base64.encodeToString(c.getBlob(i), Base64.NO_WRAP))
            }
        }
        return o
    }

    // ------------------------------------------------------------------ import

    fun import(context: Context, source: Uri, onProgress: (Progress) -> Unit): ImportReport {
        // Copy to a temp file so we can open it as a zip and read it twice.
        val tmp = File(context.cacheDir, "import_${System.currentTimeMillis()}")
        context.contentResolver.openInputStream(source)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            ?: error("Couldn't open the backup file")
        try {
            val isZip = tmp.inputStream().use { val h = ByteArray(2); it.read(h) == 2 && h[0] == 'P'.code.toByte() && h[1] == 'K'.code.toByte() }
            return if (isZip) importZip(context, tmp, onProgress) else importJson(context, tmp, onProgress)
        } finally {
            tmp.delete()
        }
    }

    private fun importZip(context: Context, file: File, onProgress: (Progress) -> Unit): ImportReport {
        ZipFile(file).use { zip ->
            val entries = zip.entries().toList()
            val data = entries.filter { !it.isDirectory && it.name.contains('/') }.associateBy { it.name.substringAfterLast('/') }
            val main = entries.firstOrNull { it.name.endsWith(".ndjson") }
                ?: entries.firstOrNull { it.name.endsWith(".json") }
                ?: error("No messages file found in the zip")
            val loader: (String) -> ByteArray? = { path ->
                data[path.substringAfterLast('/')]?.let { e -> zip.getInputStream(e).use { it.readBytes() } }
            }
            val objects = {
                sequence {
                    if (main.name.endsWith(".ndjson")) {
                        zip.getInputStream(main).bufferedReader().useLines { lines ->
                            for (l in lines) if (l.isNotBlank()) yield(JSONObject(l))
                        }
                    } else {
                        yieldAll(readJsonArray(zip.getInputStream(main)))
                    }
                }
            }
            return Importer(context, loader, onProgress).run(objects)
        }
    }

    private fun importJson(context: Context, file: File, onProgress: (Progress) -> Unit): ImportReport {
        val first = file.inputStream().use { s ->
            var b: Int
            do { b = s.read() } while (b != -1 && b.toChar().isWhitespace())
            b
        }
        val objects: () -> Sequence<JSONObject> = if (first == '['.code) {
            { sequence { file.inputStream().use { yieldAll(readJsonArray(it)) } } }
        } else {
            { sequence { file.bufferedReader().useLines { lines -> for (l in lines) if (l.isNotBlank()) yield(JSONObject(l)) } } }
        }
        return Importer(context, { null }, onProgress).run(objects)
    }

    /** Streams a top-level JSON array of objects without loading the whole file. */
    private fun readJsonArray(input: InputStream): Sequence<JSONObject> = sequence {
        JsonReader(InputStreamReader(BufferedInputStream(input), Charsets.UTF_8)).use { r ->
            r.beginArray()
            while (r.hasNext()) {
                val v = readValue(r)
                if (v is JSONObject) yield(v)
            }
            r.endArray()
        }
    }

    private fun readValue(r: JsonReader): Any? = when (r.peek()) {
        JsonToken.BEGIN_OBJECT -> {
            val o = JSONObject()
            r.beginObject()
            while (r.hasNext()) {
                val name = r.nextName()
                val v = readValue(r)
                if (v != null) o.put(name, v)
            }
            r.endObject()
            o
        }
        JsonToken.BEGIN_ARRAY -> {
            val a = JSONArray()
            r.beginArray()
            while (r.hasNext()) a.put(readValue(r))
            r.endArray()
            a
        }
        JsonToken.STRING -> r.nextString()
        JsonToken.NUMBER -> {
            val s = r.nextString()
            s.toLongOrNull() ?: s.toDoubleOrNull() ?: s
        }
        JsonToken.BOOLEAN -> r.nextBoolean()
        JsonToken.NULL -> { r.nextNull(); null }
        else -> { r.skipValue(); null }
    }

    private class Importer(
        val context: Context,
        val loadData: (String) -> ByteArray?,
        val onProgress: (Progress) -> Unit,
    ) {
        private val norm = PhoneNorm(context)
        private var index = SmsStore.loadIndex(context)
        private val threadCache = HashMap<String, Long>()
        private val existing = HashSet<String>()
        private var sms = 0
        private var mms = 0
        private var dupes = 0
        private var failed = 0
        private var lastSelfCount = 0

        fun run(objects: () -> Sequence<JSONObject>): ImportReport {
            onProgress(Progress(0, 0, "Scanning backup"))
            prescanSelf(objects())
            index = SmsStore.loadIndex(context)
            onProgress(Progress(0, 0, "Checking for duplicates"))
            loadExistingSignatures()
            var n = 0
            for (o in objects()) {
                n++
                try {
                    if (isMms(o)) importMms(o) else importSms(o)
                } catch (e: Exception) {
                    failed++
                }
                if (n % 100 == 0) onProgress(Progress(n, 0, "Importing"))
            }
            onProgress(Progress(n, n, "Done"))
            return ImportReport(sms, mms, dupes, failed)
        }

        /**
         * Learn the user's own number from the backup before importing, so the
         * very first group message already lands in the right thread.
         */
        private fun prescanSelf(objects: Sequence<JSONObject>) {
            val groups = ArrayList<List<String>>()
            for (o in objects) {
                if (!isMms(o)) continue
                if (o.int(Telephony.Mms.MESSAGE_BOX_INBOX, "msg_box", "messageBox") != Telephony.Mms.MESSAGE_BOX_INBOX) continue
                var from: String? = null
                val to = ArrayList<String>()
                val addrObjs = ArrayList<JSONObject>()
                o.optJSONObject("__sender_address")?.let { addrObjs += it }
                listOf("__recipient_addresses", "addresses").forEach { k ->
                    o.optJSONArray(k)?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { addrObjs += it } }
                }
                for (a in addrObjs) {
                    val addr = Addresses.stripMmsType(a.str("address") ?: continue)
                    when (a.int(Mms.ADDR_TO, "type")) {
                        Mms.ADDR_FROM -> from = addr
                        Mms.ADDR_TO -> to += addr
                    }
                }
                SelfNumbers.learnFromIncoming(context, from, to)
                if (to.size > 1) groups += to.map { norm.normalize(it) }
            }
            if (SelfNumbers.all(context).isEmpty()) {
                SelfNumbers.suggestFromGroups(groups)?.let { me ->
                    val prefs = Prefs(context)
                    if (me !in prefs.rejectedSelfNumbers) prefs.learnedSelfNumbers = prefs.learnedSelfNumbers + me
                }
            }
            lastSelfCount = Prefs(context).learnedSelfNumbers.size
        }

        private fun isMms(o: JSONObject): Boolean =
            o.has("__parts") || o.has("parts") || o.has("m_type") || o.has("messageType") ||
                o.optString("backupType") == "mms" || o.has("msg_box")

        private fun JSONObject.str(vararg keys: String): String? {
            for (k in keys) if (has(k) && !isNull(k)) return optString(k)
            return null
        }

        private fun JSONObject.long(default: Long, vararg keys: String): Long {
            for (k in keys) if (has(k) && !isNull(k)) return optLong(k, default)
            return default
        }

        private fun JSONObject.int(default: Int, vararg keys: String): Int {
            for (k in keys) if (has(k) && !isNull(k)) return optInt(k, default)
            return default
        }

        private fun smsSig(date: Long, address: String, body: String) =
            "s|$date|${Addresses.digitsOnly(address).takeLast(7)}|${body.hashCode()}"

        private fun mmsSig(dateSec: Long, box: Int, text: String) = "m|$dateSec|$box|${text.hashCode()}"

        private fun loadExistingSignatures() {
            val cr = context.contentResolver
            cr.query(Telephony.Sms.CONTENT_URI, arrayOf("date", "address", "body"), null, null, null)?.use { c ->
                while (c.moveToNext()) existing += smsSig(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "")
            }
            cr.query(Telephony.Mms.CONTENT_URI, arrayOf("_id", "date", "msg_box"), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val text = mmsText(c.getLong(0))
                    existing += mmsSig(c.getLong(1), c.getInt(2), text)
                }
            }
        }

        private fun mmsText(id: Long): String {
            context.contentResolver.query(Uri.parse("content://mms/$id/part"), arrayOf("ct", "text"), null, null, null)?.use { c ->
                val sb = StringBuilder()
                while (c.moveToNext()) if (c.getString(0) == Mms.CT_TEXT) sb.append(c.getString(1) ?: "")
                return sb.toString()
            }
            return ""
        }

        private fun threadFor(addresses: List<String>): Long {
            val participants = index.participantsFor(addresses)
            val key = AddressCanon.keyOf(participants)
            threadCache[key]?.let { return it }
            val id = index.byKey[key]?.primaryThreadId ?: Telephony.Threads.getOrCreateThreadId(context, participants.toSet())
            threadCache[key] = id
            return id
        }

        private fun importSms(o: JSONObject) {
            val address = o.str("address") ?: return
            val body = o.str("body") ?: ""
            val date = o.long(System.currentTimeMillis(), "date")
            val sig = smsSig(date, address, body)
            if (!existing.add(sig)) { dupes++; return }
            val v = android.content.ContentValues().apply {
                put("address", address)
                put("body", body)
                put("date", date)
                put("date_sent", o.long(0, "date_sent", "dateSent"))
                put("type", o.int(Telephony.Sms.MESSAGE_TYPE_INBOX, "type"))
                put("read", o.int(1, "read"))
                put("seen", o.int(1, "seen", "read"))
                put("status", o.int(Telephony.Sms.STATUS_NONE, "status"))
                put("sub_id", o.int(-1, "sub_id", "subscriptionId"))
                put("locked", o.int(0, "locked"))
                o.str("service_center", "serviceCenter")?.let { put("service_center", it) }
                put("thread_id", threadFor(listOf(address)))
            }
            context.contentResolver.insert(Telephony.Sms.CONTENT_URI, v)
            sms++
        }

        private fun importMms(o: JSONObject) {
            val box = o.int(Telephony.Mms.MESSAGE_BOX_INBOX, "msg_box", "messageBox")
            val pdu = Pdu(o.int(if (box == Telephony.Mms.MESSAGE_BOX_INBOX) Mms.TYPE_RETRIEVE_CONF else Mms.TYPE_SEND_REQ, "m_type", "messageType"))
            if (pdu.messageType == Mms.TYPE_NOTIFICATION_IND) return
            pdu.subject = o.str("sub", "subject")?.takeIf { it.isNotBlank() }
            pdu.messageId = o.str("m_id", "messageId")
            pdu.transactionId = o.str("tr_id", "transactionId")
            pdu.contentType = o.str("ct_t", "contentType") ?: Mms.CT_MULTIPART_RELATED
            var dateSec = o.long(System.currentTimeMillis() / 1000, "date")
            if (dateSec > 100_000_000_000L) dateSec /= 1000 // some exports use ms
            pdu.date = o.long(dateSec, "date_sent", "dateSent").let { if (it > 100_000_000_000L) it / 1000 else it }

            // Addresses: sms-ie (__sender_address/__recipient_addresses) or Fossify (addresses)
            val addrObjs = ArrayList<JSONObject>()
            o.optJSONObject("__sender_address")?.let { addrObjs += it }
            listOf("__recipient_addresses", "addresses").forEach { k ->
                o.optJSONArray(k)?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { addrObjs += it } }
            }
            for (a in addrObjs) {
                val addr = Addresses.stripMmsType(a.str("address") ?: continue)
                if (addr.isBlank()) continue
                when (a.int(Mms.ADDR_TO, "type")) {
                    Mms.ADDR_FROM -> if (addr != "insert-address-token") pdu.from = addr
                    Mms.ADDR_CC -> pdu.cc += addr
                    Mms.ADDR_BCC -> pdu.bcc += addr
                    else -> pdu.to += addr
                }
            }

            val partsArr = o.optJSONArray("__parts") ?: o.optJSONArray("parts") ?: JSONArray()
            for (i in 0 until partsArr.length()) {
                val p = partsArr.optJSONObject(i) ?: continue
                val ct = (p.str("ct", "contentType", "type") ?: "application/octet-stream").lowercase()
                val text = p.str("text")
                val bytes: ByteArray = when {
                    text != null && (ct == Mms.CT_TEXT || ct == Mms.CT_SMIL || ct.startsWith("text/")) -> text.toByteArray()
                    p.str("data") != null -> try { Base64.decode(p.optString("data"), Base64.DEFAULT) } catch (e: Exception) { ByteArray(0) }
                    p.str("_data") != null -> loadData(p.optString("_data")) ?: ByteArray(0)
                    p.str("binary") != null -> try { Base64.decode(p.optString("binary"), Base64.DEFAULT) } catch (e: Exception) { ByteArray(0) }
                    text != null -> text.toByteArray()
                    else -> ByteArray(0)
                }
                if (bytes.isEmpty() && !ct.startsWith("text/")) continue
                pdu.parts += PduPart(
                    contentType = ct,
                    data = bytes,
                    charset = p.int(if (ct.startsWith("text/") || ct == Mms.CT_SMIL) Mms.CHARSET_UTF8 else 0, "chset", "charset"),
                    name = p.str("name"),
                    filename = p.str("fn", "filename"),
                    contentId = p.str("cid", "contentId"),
                    contentLocation = p.str("cl", "contentLocation"),
                )
            }
            val sig = mmsSig(dateSec, box, pdu.bodyText())
            if (!existing.add(sig)) { dupes++; return }

            if (box == Telephony.Mms.MESSAGE_BOX_INBOX) {
                SelfNumbers.learnFromIncoming(context, pdu.from, pdu.to)
                maybeRefreshSelves()
            }
            val everyone = if (box == Telephony.Mms.MESSAGE_BOX_INBOX) listOfNotNull(pdu.from) + pdu.to + pdu.cc else pdu.to + pdu.cc
            if (everyone.isEmpty()) { failed++; return }
            val threadId = threadFor(everyone)
            SmsStore.insertMms(
                context, pdu, box, threadId, o.int(-1, "sub_id", "subscriptionId"),
                read = o.int(1, "read") == 1, dateSeconds = dateSec,
            )
            mms++
        }

        /** When a new self number is learned mid-import, rebuild the index so later messages use it. */
        private fun maybeRefreshSelves() {
            val now = Prefs(context).learnedSelfNumbers.size
            if (now != lastSelfCount) {
                lastSelfCount = now
                index = SmsStore.loadIndex(context)
                threadCache.clear()
            }
        }
    }
}
