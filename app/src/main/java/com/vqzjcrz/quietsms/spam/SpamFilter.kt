package com.vqzjcrz.quietsms.spam

import android.content.Context
import android.provider.Telephony
import com.vqzjcrz.quietsms.data.ConversationIndex
import com.vqzjcrz.quietsms.data.Contacts
import com.vqzjcrz.quietsms.data.Prefs
import com.vqzjcrz.quietsms.data.QuietDb
import com.vqzjcrz.quietsms.data.SmsStore
import com.vqzjcrz.quietsms.data.SpamItem
import com.vqzjcrz.quietsms.mms.pdu.Pdu
import com.vqzjcrz.quietsms.mms.pdu.PduParser
import java.io.File

/** Android glue around [SpamEngine]: builds context, quarantines, restores. */
object SpamFilter {

    fun check(
        context: Context,
        sender: String,
        body: String,
        index: ConversationIndex,
        extraThreadIds: List<Long> = emptyList(),
    ): Verdict {
        if (sender.isBlank()) return Verdict.INBOX
        val isContact = Contacts.isContact(context, sender)
        val conv = index.byKey[index.keyFor(listOf(sender))]
        val threads = (conv?.threadIds.orEmpty() + extraThreadIds).distinct()
        val before = !isContact && threads.isNotEmpty() && SmsStore.hasOutgoing(context, threads)
        return SpamEngine.evaluate(IncomingMessage(sender, body, isContact, before), Prefs(context).spamSettings())
    }

    fun quarantineSms(context: Context, address: String, body: String, date: Long, subId: Int, verdict: Verdict) {
        QuietDb.get(context).insertSpam(
            SpamItem(kind = "sms", address = address, body = body, date = date, subId = subId, reason = verdict.reason, ruleId = null, pduPath = null),
        )
    }

    fun quarantineMms(context: Context, rawPdu: ByteArray, pdu: Pdu, subId: Int, verdict: Verdict) {
        val dir = File(context.filesDir, "spam").apply { mkdirs() }
        val f = File(dir, "mms_${System.currentTimeMillis()}.pdu")
        f.writeBytes(rawPdu)
        QuietDb.get(context).insertSpam(
            SpamItem(
                kind = "mms", address = pdu.from ?: "", body = pdu.bodyText(), date = System.currentTimeMillis(), subId = subId,
                reason = verdict.reason, ruleId = null, pduPath = f.absolutePath, attachments = pdu.mediaParts().size,
            ),
        )
    }

    /** Move a quarantined message into the real inbox. */
    fun restore(context: Context, item: SpamItem): Boolean {
        val index = SmsStore.loadIndex(context)
        val ok = if (item.kind == "mms" && item.pduPath != null) {
            val f = File(item.pduPath)
            if (!f.exists()) return false
            val pdu = PduParser.parse(f.readBytes())
            val all = listOfNotNull(pdu.from) + pdu.to + pdu.cc
            val threadId = SmsStore.resolveThreadId(context, all, index)
            val uri = SmsStore.insertMms(context, pdu, Telephony.Mms.MESSAGE_BOX_INBOX, threadId, item.subId, read = true, dateSeconds = item.date / 1000)
            if (uri != null) f.delete()
            uri != null
        } else {
            val threadId = SmsStore.resolveThreadId(context, listOf(item.address), index)
            SmsStore.insertInboxSms(context, item.address, item.body, item.date, item.subId, threadId, read = true) != null
        }
        if (ok) QuietDb.get(context).deleteSpam(item.id)
        return ok
    }

    fun delete(context: Context, item: SpamItem) {
        item.pduPath?.let { File(it).delete() }
        QuietDb.get(context).deleteSpam(item.id)
    }

    fun purgeOld(context: Context) {
        val days = Prefs(context).spamRetentionDays
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days * 24L * 3600_000L
        QuietDb.get(context).spamOlderThan(cutoff).forEach { delete(context, it) }
    }
}
