package com.vqzjcrz.quietsms.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.Telephony
import com.vqzjcrz.quietsms.core.AddressCanon
import com.vqzjcrz.quietsms.core.Addresses
import com.vqzjcrz.quietsms.mms.pdu.Mms
import com.vqzjcrz.quietsms.mms.pdu.Pdu

/**
 * Snapshot of every conversation, keyed by participants rather than by
 * system thread id. Built fresh whenever we need to route a message.
 */
class ConversationIndex(
    val canon: AddressCanon,
    val selves: List<String>,
    val conversations: List<Conversation>,
    /** Raw (self-included) canonical participants of each system thread. */
    val threadMembers: Map<Long, List<String>>,
) {
    val byKey: Map<String, Conversation> = conversations.associateBy { it.key }
    private val byThread: Map<Long, Conversation> = conversations.flatMap { c -> c.threadIds.map { it to c } }.toMap()

    fun participantsFor(addresses: Iterable<String>): List<String> = canon.participants(addresses, selves)
    fun keyFor(addresses: Iterable<String>): String = AddressCanon.keyOf(participantsFor(addresses))
    fun forThread(threadId: Long): Conversation? = byThread[threadId]
    fun isSelf(address: String): Boolean = selves.any { canon.same(it, address) }
}

private data class ThreadRow(
    val id: Long,
    val date: Long,
    val count: Int,
    val recipientIds: List<Long>,
    val snippet: String,
    val read: Boolean,
)

object SmsStore {
    private val THREADS_URI: Uri = Uri.parse("content://mms-sms/conversations?simple=true")
    private val CANONICAL_URI: Uri = Uri.parse("content://mms-sms/canonical-addresses")
    private val PART_URI: Uri = Uri.parse("content://mms/part")
    val OBSERVE_URI: Uri = Uri.parse("content://mms-sms/")

    // ------------------------------------------------------------------ index

    fun loadIndex(context: Context): ConversationIndex {
        val prefs = Prefs(context)
        val canon = PhoneNorm(context).newCanon()
        val addresses = canonicalAddresses(context)
        canon.registerAll(addresses.values)
        val selves = SelfNumbers.all(context)
        canon.registerAll(selves)
        val threads = threads(context)
        val pinned = prefs.pinned
        val muted = prefs.muted
        val favorites = prefs.favorites
        val unreadByThread = unreadCounts(context)

        val threadMembers = HashMap<Long, List<String>>()
        val groups = LinkedHashMap<String, MutableList<ThreadRow>>()
        val groupParticipants = HashMap<String, List<String>>()
        for (t in threads) {
            val raw = t.recipientIds.mapNotNull { addresses[it] }
            if (raw.isEmpty()) continue
            threadMembers[t.id] = raw.map { canon.canonical(it) }.filter { it.isNotEmpty() }.distinct().sorted()
            val participants = canon.participants(raw, selves)
            if (participants.isEmpty()) continue
            val key = AddressCanon.keyOf(participants)
            groups.getOrPut(key) { mutableListOf() }.add(t)
            groupParticipants[key] = participants
        }

        val conversations = groups.map { (key, rows) ->
            val participants = groupParticipants.getValue(key)
            val newest = rows.maxByOrNull { it.date }!!
            val exact = rows.filter { threadMembers[it.id] == participants }
            val primary = (exact.ifEmpty { rows }).maxWithOrNull(compareBy<ThreadRow> { it.count }.thenBy { it.date })!!
            Conversation(
                key = key,
                participants = participants,
                threadIds = rows.map { it.id },
                primaryThreadId = primary.id,
                date = newest.date,
                snippet = rows.sortedByDescending { it.date }.firstOrNull { it.snippet.isNotBlank() }?.snippet ?: "",
                // Count real unread messages; Android's per-thread read flag can go stale.
                unread = rows.sumOf { unreadByThread[it.id] ?: 0 } > 0,
                unreadCount = rows.sumOf { unreadByThread[it.id] ?: 0 },
                messageCount = rows.sumOf { it.count },
                pinned = key in pinned,
                muted = key in muted,
                favorite = key in favorites,
            )
        }.sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.date })

        return ConversationIndex(canon, selves, conversations, threadMembers)
    }

    /** Thread id to write a message for these participants into. Never creates a duplicate. */
    fun resolveThreadId(context: Context, addresses: Collection<String>, index: ConversationIndex = loadIndex(context)): Long {
        val participants = index.participantsFor(addresses)
        index.byKey[AddressCanon.keyOf(participants)]?.let { return it.primaryThreadId }
        return Telephony.Threads.getOrCreateThreadId(context, participants.toSet())
    }

    private fun unreadCounts(context: Context): Map<Long, Int> {
        val out = HashMap<Long, Int>()
        try {
            context.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf("thread_id"), "read = 0 AND type = 1", null, null)?.use { c ->
                while (c.moveToNext()) out.merge(c.getLong(0), 1, Int::plus)
            }
            context.contentResolver.query(Telephony.Mms.CONTENT_URI, arrayOf("thread_id"), "read = 0 AND msg_box = 1", null, null)?.use { c ->
                while (c.moveToNext()) out.merge(c.getLong(0), 1, Int::plus)
            }
        } catch (e: Exception) {
            // ignore
        }
        return out
    }

    private fun canonicalAddresses(context: Context): Map<Long, String> {
        val out = HashMap<Long, String>()
        try {
            context.contentResolver.query(CANONICAL_URI, arrayOf("_id", "address"), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val a = c.getString(1) ?: continue
                    out[c.getLong(0)] = a
                }
            }
        } catch (e: Exception) {
            // ignore
        }
        return out
    }

    private fun threads(context: Context): List<ThreadRow> {
        val out = ArrayList<ThreadRow>()
        try {
            context.contentResolver.query(
                THREADS_URI, arrayOf("_id", "date", "message_count", "recipient_ids", "snippet", "read"),
                null, null, "date DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val count = c.int("message_count")
                    if (count <= 0) continue
                    out += ThreadRow(
                        id = c.long("_id"),
                        date = c.long("date"),
                        count = count,
                        recipientIds = c.str("recipient_ids").split(' ').mapNotNull { it.trim().toLongOrNull() },
                        snippet = c.str("snippet"),
                        read = c.int("read") == 1,
                    )
                }
            }
        } catch (e: Exception) {
            // ignore
        }
        return out
    }

    // --------------------------------------------------------------- messages

    fun messages(context: Context, threadIds: List<Long>, limit: Int = 300): List<Message> {
        if (threadIds.isEmpty()) return emptyList()
        val inClause = "thread_id IN (${threadIds.joinToString(",")})"
        val cr = context.contentResolver
        val out = ArrayList<Message>()

        cr.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf("_id", "thread_id", "address", "body", "date", "type", "read", "status", "sub_id"),
            inClause, null, "date DESC",
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                val type = c.int("type")
                val st = c.int("status")
                out += Message(
                    id = c.long("_id"), isMms = false, threadId = c.long("thread_id"), date = c.long("date"),
                    status = when (type) {
                        Telephony.Sms.MESSAGE_TYPE_INBOX -> MsgStatus.RECEIVED
                        Telephony.Sms.MESSAGE_TYPE_SENT -> if (st == Telephony.Sms.STATUS_COMPLETE) MsgStatus.DELIVERED else MsgStatus.SENT
                        Telephony.Sms.MESSAGE_TYPE_DRAFT -> MsgStatus.DRAFT
                        Telephony.Sms.MESSAGE_TYPE_FAILED -> MsgStatus.FAILED
                        Telephony.Sms.MESSAGE_TYPE_OUTBOX, Telephony.Sms.MESSAGE_TYPE_QUEUED -> MsgStatus.SENDING
                        else -> MsgStatus.RECEIVED
                    },
                    sender = c.strOrNull("address"), text = c.str("body"), subject = null, attachments = emptyList(),
                    read = c.int("read") == 1, subId = c.int("sub_id"),
                )
            }
        }

        val dl = QuietDb.get(context).downloadStates()
        val mms = ArrayList<Message>()
        cr.query(
            Telephony.Mms.CONTENT_URI,
            arrayOf("_id", "thread_id", "date", "msg_box", "read", "sub", "m_type", "sub_id", "m_size"),
            "$inClause AND m_type IN (${Mms.TYPE_SEND_REQ},${Mms.TYPE_RETRIEVE_CONF},${Mms.TYPE_NOTIFICATION_IND})",
            null, "date DESC",
        )?.use { c ->
            var n = 0
            while (c.moveToNext() && n++ < limit) {
                val id = c.long("_id")
                val box = c.int("msg_box")
                val type = c.int("m_type")
                val status = when {
                    type == Mms.TYPE_NOTIFICATION_IND -> when (dl[id]) {
                        QuietDb.DL_DOWNLOADING -> MsgStatus.DOWNLOADING
                        QuietDb.DL_FAILED -> MsgStatus.DOWNLOAD_FAILED
                        else -> MsgStatus.NOT_DOWNLOADED
                    }
                    box == Telephony.Mms.MESSAGE_BOX_INBOX -> MsgStatus.RECEIVED
                    box == Telephony.Mms.MESSAGE_BOX_SENT -> MsgStatus.SENT
                    box == Telephony.Mms.MESSAGE_BOX_OUTBOX -> MsgStatus.SENDING
                    box == Telephony.Mms.MESSAGE_BOX_FAILED -> MsgStatus.FAILED
                    box == Telephony.Mms.MESSAGE_BOX_DRAFTS -> MsgStatus.DRAFT
                    else -> MsgStatus.RECEIVED
                }
                mms += Message(
                    id = id, isMms = true, threadId = c.long("thread_id"), date = c.long("date") * 1000L,
                    status = status, sender = null, text = "", subject = c.strOrNull("sub")?.takeIf { it.isNotBlank() },
                    attachments = emptyList(), read = c.int("read") == 1, subId = c.int("sub_id"), sizeBytes = c.long("m_size"),
                )
            }
        }

        // Fill in MMS bodies (one batched parts query) and senders.
        val partsByMid = HashMap<Long, MutableList<Triple<Long, String, Pair<String?, String?>>>>()
        if (mms.isNotEmpty()) {
            mms.map { it.id }.chunked(400).forEach { chunk ->
                cr.query(PART_URI, arrayOf("_id", "mid", "ct", "text", "name", "cl"), "mid IN (${chunk.joinToString(",")})", null, "seq ASC")?.use { c ->
                    while (c.moveToNext()) {
                        val ct = c.str("ct").lowercase()
                        partsByMid.getOrPut(c.long("mid")) { mutableListOf() } +=
                            Triple(c.long("_id"), ct, c.strOrNull("text") to (c.strOrNull("name") ?: c.strOrNull("cl")))
                    }
                }
            }
        }
        for (m in mms) {
            val parts = partsByMid[m.id].orEmpty()
            val text = parts.filter { it.second == "text/plain" }.joinToString("\n") { p ->
                p.third.first ?: readPartText(context, p.first)
            }.trim()
            val atts = parts.filter { it.second != "text/plain" && it.second != "application/smil" }
                .map { Attachment(it.first, it.second, it.third.second) }
            val sender = if (m.status == MsgStatus.RECEIVED || m.status == MsgStatus.NOT_DOWNLOADED ||
                m.status == MsgStatus.DOWNLOADING || m.status == MsgStatus.DOWNLOAD_FAILED
            ) {
                SelfNumbers.addresses(context, m.id).firstOrNull { it.second == Mms.ADDR_FROM }?.first
            } else null
            out += m.copy(text = text, attachments = atts, sender = sender)
        }
        return out.sortedByDescending { it.date }.take(limit).reversed()
    }

    private fun readPartText(context: Context, partId: Long): String = try {
        context.contentResolver.openInputStream(Uri.parse("content://mms/part/$partId"))?.use {
            String(it.readBytes(), Charsets.UTF_8)
        } ?: ""
    } catch (e: Exception) {
        ""
    }

    /** Latest unread messages of a conversation (for notifications). */
    fun unreadMessages(context: Context, threadIds: List<Long>, max: Int = 8): List<Message> =
        messages(context, threadIds, 40).filter { !it.read && !it.outgoing }.takeLast(max)

    fun hasOutgoing(context: Context, threadIds: List<Long>): Boolean {
        if (threadIds.isEmpty()) return false
        val inClause = "thread_id IN (${threadIds.joinToString(",")})"
        val cr = context.contentResolver
        try {
            cr.query(Telephony.Sms.CONTENT_URI, arrayOf("_id"), "$inClause AND type = ${Telephony.Sms.MESSAGE_TYPE_SENT}", null, null)?.use {
                if (it.count > 0) return true
            }
            cr.query(Telephony.Mms.CONTENT_URI, arrayOf("_id"), "$inClause AND msg_box = ${Telephony.Mms.MESSAGE_BOX_SENT}", null, null)?.use {
                if (it.count > 0) return true
            }
        } catch (e: Exception) {
            // ignore
        }
        return false
    }

    // --------------------------------------------------------------- writing

    fun insertInboxSms(context: Context, address: String, body: String, dateSent: Long, subId: Int, threadId: Long, read: Boolean = false): Uri? {
        val v = ContentValues().apply {
            put("address", address); put("body", body); put("date", System.currentTimeMillis()); put("date_sent", dateSent)
            put("read", if (read) 1 else 0); put("seen", if (read) 1 else 0); put("type", Telephony.Sms.MESSAGE_TYPE_INBOX)
            put("sub_id", subId); put("thread_id", threadId)
        }
        return context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, v)
    }

    fun insertOutboxSms(context: Context, address: String, body: String, subId: Int, threadId: Long): Uri? {
        val v = ContentValues().apply {
            put("address", address); put("body", body); put("date", System.currentTimeMillis())
            put("read", 1); put("seen", 1); put("type", Telephony.Sms.MESSAGE_TYPE_OUTBOX)
            put("sub_id", subId); put("thread_id", threadId); put("status", Telephony.Sms.STATUS_NONE)
        }
        return context.contentResolver.insert(Telephony.Sms.Outbox.CONTENT_URI, v)
    }

    fun setSmsType(context: Context, uri: Uri, type: Int, errorCode: Int = 0) {
        val v = ContentValues().apply { put("type", type); if (errorCode != 0) put("error_code", errorCode) }
        context.contentResolver.update(uri, v, null, null)
    }

    fun setSmsStatus(context: Context, uri: Uri, status: Int) {
        context.contentResolver.update(uri, ContentValues().apply { put("status", status) }, null, null)
    }

    /**
     * Persist a full MMS (m-retrieve-conf for inbox, m-send-req for outbox).
     * [to]/[from] are written into the addr table.
     */
    fun insertMms(
        context: Context,
        pdu: Pdu,
        box: Int,
        threadId: Long,
        subId: Int,
        read: Boolean,
        dateSeconds: Long = System.currentTimeMillis() / 1000,
    ): Uri? {
        val cr = context.contentResolver
        val media = pdu.mediaParts()
        val size = pdu.parts.sumOf { it.data.size }.toLong()
        val v = ContentValues().apply {
            put("thread_id", threadId)
            put("date", dateSeconds)
            put("date_sent", if (pdu.date > 0) pdu.date else dateSeconds)
            put("msg_box", box)
            put("read", if (read) 1 else 0)
            put("seen", if (read) 1 else 0)
            put("m_type", pdu.messageType)
            put("v", pdu.version)
            pdu.messageId?.let { put("m_id", it) }
            pdu.transactionId?.let { put("tr_id", it) }
            pdu.subject?.let { put("sub", it); put("sub_cs", Mms.CHARSET_UTF8) }
            put("ct_t", pdu.contentType ?: Mms.CT_MULTIPART_RELATED)
            put("m_cls", pdu.messageClass ?: "personal")
            put("pri", if (pdu.priority != 0) pdu.priority else 0x81)
            put("rr", if (pdu.readReport != 0) pdu.readReport else Mms.NO)
            put("d_rpt", if (pdu.deliveryReport != 0) pdu.deliveryReport else Mms.NO)
            put("m_size", size)
            put("sub_id", subId)
            put("text_only", if (media.isEmpty()) 1 else 0)
            if (pdu.retrieveStatus != 0) put("retr_st", pdu.retrieveStatus)
        }
        val boxUri = when (box) {
            Telephony.Mms.MESSAGE_BOX_INBOX -> Telephony.Mms.Inbox.CONTENT_URI
            Telephony.Mms.MESSAGE_BOX_SENT -> Telephony.Mms.Sent.CONTENT_URI
            Telephony.Mms.MESSAGE_BOX_OUTBOX -> Telephony.Mms.Outbox.CONTENT_URI
            Telephony.Mms.MESSAGE_BOX_DRAFTS -> Telephony.Mms.Draft.CONTENT_URI
            else -> Telephony.Mms.CONTENT_URI
        }
        val uri = cr.insert(boxUri, v) ?: return null
        val id = ContentUris.parseId(uri)
        try {
            writeParts(context, id, pdu)
            writeAddresses(context, id, pdu)
        } catch (e: Exception) {
            cr.delete(uri, null, null)
            throw e
        }
        return uri
    }

    private fun writeParts(context: Context, id: Long, pdu: Pdu) {
        val cr = context.contentResolver
        val partUri = Uri.parse("content://mms/$id/part")
        for (p in pdu.parts) {
            val textLike = p.isText || p.isSmil || p.contentType.equals("text/html", true)
            val pv = ContentValues().apply {
                put("mid", id)
                put("seq", if (p.isSmil) -1 else 0)
                put("ct", p.contentType.lowercase())
                p.name?.let { put("name", it) }
                if (p.charset != 0) put("chset", p.charset) else if (textLike) put("chset", Mms.CHARSET_UTF8)
                p.filename?.let { put("fn", it) }
                p.contentId?.let { put("cid", it) }
                p.contentLocation?.let { put("cl", it) }
                if (textLike) put("text", p.text())
            }
            val u = cr.insert(partUri, pv)
            if (!textLike && u != null) {
                cr.openOutputStream(u)?.use { it.write(p.data) }
            }
        }
    }

    private fun writeAddresses(context: Context, id: Long, pdu: Pdu) {
        val cr = context.contentResolver
        val addrUri = Uri.parse("content://mms/$id/addr")
        fun add(address: String, type: Int) {
            cr.insert(addrUri, ContentValues().apply { put("address", address); put("type", type); put("charset", Mms.CHARSET_UTF8) })
        }
        add(pdu.from ?: "insert-address-token", Mms.ADDR_FROM)
        pdu.to.forEach { add(it, Mms.ADDR_TO) }
        pdu.cc.forEach { add(it, Mms.ADDR_CC) }
        pdu.bcc.forEach { add(it, Mms.ADDR_BCC) }
    }

    /** Persist an m-notification-ind so the user sees "downloading…" (or can retry). */
    fun insertMmsNotification(context: Context, pdu: Pdu, threadId: Long, subId: Int): Uri? {
        val now = System.currentTimeMillis() / 1000
        val v = ContentValues().apply {
            put("thread_id", threadId)
            put("date", now)
            put("msg_box", Telephony.Mms.MESSAGE_BOX_INBOX)
            put("read", 0); put("seen", 0)
            put("m_type", Mms.TYPE_NOTIFICATION_IND)
            put("v", pdu.version)
            pdu.transactionId?.let { put("tr_id", it) }
            pdu.contentLocation?.let { put("ct_l", it) }
            pdu.subject?.let { put("sub", it); put("sub_cs", Mms.CHARSET_UTF8) }
            put("m_cls", pdu.messageClass ?: "personal")
            put("m_size", pdu.messageSize)
            put("exp", if (pdu.expiryRelative) now + pdu.expiry else pdu.expiry)
            put("sub_id", subId)
            put("ct_t", Mms.CT_MULTIPART_RELATED)
        }
        val uri = context.contentResolver.insert(Telephony.Mms.Inbox.CONTENT_URI, v) ?: return null
        val id = ContentUris.parseId(uri)
        pdu.from?.let {
            context.contentResolver.insert(Uri.parse("content://mms/$id/addr"), ContentValues().apply {
                put("address", it); put("type", Mms.ADDR_FROM); put("charset", Mms.CHARSET_UTF8)
            })
        }
        return uri
    }

    data class PendingMms(val id: Long, val contentLocation: String, val transactionId: String?, val subId: Int, val from: String?)

    fun pendingMms(context: Context, mmsId: Long): PendingMms? {
        context.contentResolver.query(
            ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, mmsId),
            arrayOf("_id", "ct_l", "tr_id", "sub_id"), null, null, null,
        )?.use { c ->
            if (!c.moveToFirst()) return null
            val loc = c.strOrNull("ct_l") ?: return null
            val from = SelfNumbers.addresses(context, mmsId).firstOrNull { it.second == Mms.ADDR_FROM }?.first
            return PendingMms(mmsId, loc, c.strOrNull("tr_id"), c.int("sub_id"), from)
        }
        return null
    }

    fun setMmsBox(context: Context, uri: Uri, box: Int, messageId: String? = null, responseStatus: Int = 0) {
        val v = ContentValues().apply {
            put("msg_box", box)
            messageId?.let { put("m_id", it) }
            if (responseStatus != 0) put("resp_st", responseStatus)
        }
        context.contentResolver.update(uri, v, null, null)
    }

    /** Marks the newest received message in these threads unread, so the chat shows as unread again. */
    fun markUnread(context: Context, threadIds: List<Long>) {
        if (threadIds.isEmpty()) return
        val cr = context.contentResolver
        val inThreads = "thread_id IN (${threadIds.joinToString(",")})"
        var best: android.net.Uri? = null
        var bestDate = Long.MIN_VALUE
        try {
            cr.query(Telephony.Sms.CONTENT_URI, arrayOf("_id", "date"), "$inThreads AND type = 1", null, "date DESC LIMIT 1")?.use { c ->
                if (c.moveToFirst() && c.getLong(1) > bestDate) {
                    bestDate = c.getLong(1); best = ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, c.getLong(0))
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("QuietSMS", "unread lookup (sms) failed", e)
        }
        try {
            cr.query(Telephony.Mms.CONTENT_URI, arrayOf("_id", "date"), "$inThreads AND msg_box = 1", null, "date DESC LIMIT 1")?.use { c ->
                // MMS dates are in seconds.
                if (c.moveToFirst() && c.getLong(1) * 1000 > bestDate) {
                    bestDate = c.getLong(1) * 1000; best = ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, c.getLong(0))
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("QuietSMS", "unread lookup (mms) failed", e)
        }
        val target = best ?: return
        try {
            cr.update(target, ContentValues().apply { put("read", 0) }, null, null)
        } catch (e: Exception) {
            android.util.Log.w("QuietSMS", "mark-unread failed for $target", e)
        }
    }

    /** Marks every message in these threads read. Falls back to one-by-one updates if a bulk update is refused. */
    fun markRead(context: Context, threadIds: List<Long>) {
        if (threadIds.isEmpty()) return
        val cr = context.contentResolver
        val sel = "thread_id IN (${threadIds.joinToString(",")}) AND (read = 0 OR seen = 0)"
        val v = ContentValues().apply { put("read", 1); put("seen", 1) }
        for (base in listOf(Telephony.Sms.CONTENT_URI, Telephony.Mms.CONTENT_URI)) {
            try {
                cr.update(base, v, sel, null)
            } catch (e: Exception) {
                android.util.Log.w("QuietSMS", "bulk mark-read failed on $base", e)
            }
            // Anything still unread (bulk update refused or partially applied): update each row by id.
            try {
                val left = ArrayList<Long>()
                cr.query(base, arrayOf("_id"), "thread_id IN (${threadIds.joinToString(",")}) AND read = 0", null, null)?.use { c ->
                    while (c.moveToNext()) left += c.getLong(0)
                }
                for (id in left) {
                    try {
                        cr.update(ContentUris.withAppendedId(base, id), v, null, null)
                    } catch (e: Exception) {
                        android.util.Log.w("QuietSMS", "mark-read failed for $base/$id", e)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("QuietSMS", "unread lookup failed on $base", e)
            }
        }
    }

    fun deleteThreads(context: Context, threadIds: List<Long>) {
        for (t in threadIds) {
            try {
                context.contentResolver.delete(ContentUris.withAppendedId(Telephony.Threads.CONTENT_URI, t), null, null)
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    fun deleteMessage(context: Context, m: Message) {
        val uri = if (m.isMms) ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, m.id)
        else ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, m.id)
        try {
            context.contentResolver.delete(uri, null, null)
        } catch (e: Exception) {
            // ignore
        }
        if (m.isMms) QuietDb.get(context).clearDownloadState(m.id)
    }

    fun smsUri(id: Long): Uri = ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, id)
    fun mmsUri(id: Long): Uri = ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, id)
}
