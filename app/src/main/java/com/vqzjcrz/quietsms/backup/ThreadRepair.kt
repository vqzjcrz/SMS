package com.vqzjcrz.quietsms.backup

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.Telephony
import com.vqzjcrz.quietsms.data.Conversation
import com.vqzjcrz.quietsms.data.SmsStore

/**
 * QuietSMS already shows split threads as one conversation. This goes further and
 * rewrites the system database so every app (and future backups) sees one
 * thread per group: messages from duplicate threads are moved into a single
 * thread whose recipients exclude your own number.
 */
object ThreadRepair {

    data class Report(val conversations: Int, val threadsMerged: Int, val smsMoved: Int, val mmsMoved: Int, val mmsStuck: Int)

    fun splitConversations(context: Context): List<Conversation> =
        SmsStore.loadIndex(context).conversations.filter { it.wasSplit }

    fun repair(context: Context, onProgress: (Int, Int) -> Unit = { _, _ -> }): Report {
        val cr = context.contentResolver
        val index = SmsStore.loadIndex(context)
        val split = index.conversations.filter { it.wasSplit }
        var merged = 0
        var sms = 0
        var mms = 0
        var stuck = 0
        split.forEachIndexed { i, c ->
            onProgress(i, split.size)
            var target = c.primaryThreadId
            if (index.threadMembers[target] != c.participants) {
                target = Telephony.Threads.getOrCreateThreadId(context, c.participants.toSet())
            }
            val others = c.threadIds.filter { it != target }
            if (others.isEmpty()) return@forEachIndexed
            val sel = "thread_id IN (${others.joinToString(",")})"
            val v = ContentValues().apply { put("thread_id", target) }
            val mmsBefore = count(context, Telephony.Mms.CONTENT_URI, sel)
            sms += try { cr.update(Telephony.Sms.CONTENT_URI, v, sel, null) } catch (e: Exception) { 0 }
            val movedMms = try { cr.update(Telephony.Mms.CONTENT_URI, v, sel, null) } catch (e: Exception) { 0 }
            mms += movedMms
            stuck += (mmsBefore - movedMms).coerceAtLeast(0)
            merged += others.size
            touch(context, target)
        }
        try {
            cr.delete(Uri.parse("content://mms-sms/conversations/obsolete"), null, null)
        } catch (e: Exception) {
            // ignore
        }
        onProgress(split.size, split.size)
        return Report(split.size, merged, sms, mms, stuck)
    }

    private fun count(context: Context, uri: Uri, sel: String): Int = try {
        context.contentResolver.query(uri, arrayOf("_id"), sel, null, null)?.use { it.count } ?: 0
    } catch (e: Exception) {
        0
    }

    /** Re-save the newest message so the provider recomputes the thread's snippet, date and count. */
    private fun touch(context: Context, threadId: Long) {
        val cr = context.contentResolver
        try {
            cr.query(Telephony.Sms.CONTENT_URI, arrayOf("_id", "date"), "thread_id = $threadId", null, "date DESC")?.use { c ->
                if (c.moveToFirst()) {
                    cr.update(SmsStore.smsUri(c.getLong(0)), ContentValues().apply { put("date", c.getLong(1)) }, null, null)
                }
            }
            cr.query(Telephony.Mms.CONTENT_URI, arrayOf("_id", "msg_box"), "thread_id = $threadId", null, "date DESC")?.use { c ->
                if (c.moveToFirst()) {
                    cr.update(SmsStore.mmsUri(c.getLong(0)), ContentValues().apply { put("msg_box", c.getInt(1)) }, null, null)
                }
            }
        } catch (e: Exception) {
            // ignore
        }
    }
}
