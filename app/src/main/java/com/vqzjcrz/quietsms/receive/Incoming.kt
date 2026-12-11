package com.vqzjcrz.quietsms.receive

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.vqzjcrz.quietsms.core.AddressCanon
import com.vqzjcrz.quietsms.core.Bg
import com.vqzjcrz.quietsms.data.Prefs
import com.vqzjcrz.quietsms.data.SelfNumbers
import com.vqzjcrz.quietsms.data.QuietDb
import com.vqzjcrz.quietsms.data.SmsStore
import com.vqzjcrz.quietsms.mms.MediaProfile
import com.vqzjcrz.quietsms.mms.MmsFileProvider
import com.vqzjcrz.quietsms.mms.pdu.Mms
import com.vqzjcrz.quietsms.mms.pdu.PduParser
import com.vqzjcrz.quietsms.notify.Notifier
import com.vqzjcrz.quietsms.send.Sender
import com.vqzjcrz.quietsms.spam.SpamFilter
import java.io.File

/** SMS_DELIVER: only the default SMS app gets this, and it must save the message itself. */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val pending = goAsync()
        Bg.run {
            try {
                Incoming.onSms(context.applicationContext, intent)
            } finally {
                pending.finish()
            }
        }
    }
}

/** WAP_PUSH_DELIVER: an MMS notification; we fetch the real message from the MMSC. */
class MmsWapPushReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val pending = goAsync()
        Bg.run {
            try {
                Incoming.onWapPush(context.applicationContext, intent)
            } finally {
                pending.finish()
            }
        }
    }
}

class MmsDownloadedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = resultCode
        val pending = goAsync()
        Bg.run {
            try {
                Incoming.onMmsDownloaded(context.applicationContext, intent, result)
            } finally {
                pending.finish()
            }
        }
    }
}

object Incoming {
    private const val TAG = "SiftIncoming"
    const val EXTRA_MMS_ID = "mms_id"
    const val EXTRA_SUB = "sub_id"
    const val EXTRA_HQ = "hq_media"

    fun subIdFrom(intent: Intent): Int =
        intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", intent.getIntExtra("subscription", -1))

    fun onSms(context: Context, intent: Intent) {
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (msgs.isNullOrEmpty()) return
        val first = msgs[0] ?: return
        val address = first.displayOriginatingAddress ?: first.originatingAddress ?: return
        val body = msgs.filterNotNull().joinToString("") { it.displayMessageBody ?: "" }
        val subId = subIdFrom(intent)
        val index = SmsStore.loadIndex(context)

        val verdict = SpamFilter.check(context, address, body, index)
        if (verdict.blocked) {
            SpamFilter.quarantineSms(context, address, body, System.currentTimeMillis(), subId, verdict)
            Notifier.spamBlocked(context, address, verdict.reason)
            return
        }

        val participants = index.participantsFor(listOf(address))
        val key = AddressCanon.keyOf(participants)
        val existing = index.byKey[key]
        val threadId = existing?.primaryThreadId ?: Telephony.Threads.getOrCreateThreadId(context, participants.toSet())
        SmsStore.insertInboxSms(context, address, body, first.timestampMillis, subId, threadId)
        Notifier.notifyConversation(context, key, participants, (existing?.threadIds.orEmpty() + threadId).distinct())
    }

    fun onWapPush(context: Context, intent: Intent) {
        val data = intent.getByteArrayExtra("data") ?: return
        val pdu = try {
            PduParser.parse(data)
        } catch (e: Exception) {
            Log.w(TAG, "Unparseable WAP push", e)
            return
        }
        if (pdu.messageType != Mms.TYPE_NOTIFICATION_IND) return // delivery/read reports: ignore
        val location = pdu.contentLocation ?: return
        val subId = subIdFrom(intent)

        // Carriers re-send notifications when they don't get an ack in time; don't duplicate.
        if (alreadyHave(context, pdu.transactionId, location)) return

        val index = SmsStore.loadIndex(context)
        val from = pdu.from ?: "Unknown"
        val threadId = SmsStore.resolveThreadId(context, listOf(from), index)
        val uri = SmsStore.insertMmsNotification(context, pdu, threadId, subId) ?: return
        val mmsId = ContentUris.parseId(uri)
        if (Prefs(context).autoDownloadMms) {
            download(context, mmsId, location, subId)
        } else {
            val participants = index.participantsFor(listOf(from))
            Notifier.notifyConversation(context, AddressCanon.keyOf(participants), participants, listOf(threadId))
        }
    }

    private fun alreadyHave(context: Context, transactionId: String?, location: String): Boolean {
        val (sel, args) = if (transactionId != null) "tr_id = ? OR ct_l = ?" to arrayOf(transactionId, location)
        else "ct_l = ?" to arrayOf(location)
        return try {
            context.contentResolver.query(Telephony.Mms.CONTENT_URI, arrayOf("_id"), sel, args, null)?.use { it.count > 0 } ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun download(context: Context, mmsId: Long, location: String, subId: Int, hq: Boolean = Prefs(context).hqMedia) {
        val db = QuietDb.get(context)
        val file = File(MmsFileProvider.dir(context), "dl_$mmsId.pdu")
        file.delete()
        val pi = PendingIntent.getBroadcast(
            context, Bg.nextRequestCode(),
            Intent(context, MmsDownloadedReceiver::class.java)
                .putExtra(EXTRA_MMS_ID, mmsId).putExtra(Sender.EXTRA_FILE, file.absolutePath).putExtra(EXTRA_SUB, subId)
                .putExtra(EXTRA_HQ, hq),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        db.setDownloadState(mmsId, QuietDb.DL_DOWNLOADING, incrementAttempts = true)
        try {
            Sender.smsManager(context, subId).downloadMultimediaMessage(
                context, location, MmsFileProvider.uriFor(context, file), if (hq) MediaProfile.overrides() else null, pi,
            )
        } catch (e: Exception) {
            Log.w(TAG, "download failed to start", e)
            db.setDownloadState(mmsId, QuietDb.DL_FAILED)
        }
    }

    /** Manual (re)download from the conversation screen. */
    fun retryDownload(context: Context, mmsId: Long) {
        val p = SmsStore.pendingMms(context, mmsId) ?: return
        download(context, mmsId, p.contentLocation, p.subId)
    }

    fun onMmsDownloaded(context: Context, intent: Intent, resultCode: Int) {
        val db = QuietDb.get(context)
        val mmsId = intent.getLongExtra(EXTRA_MMS_ID, -1)
        val subId = intent.getIntExtra(EXTRA_SUB, -1)
        val file = intent.getStringExtra(Sender.EXTRA_FILE)?.let(::File)
        val bytes = if (resultCode == Activity.RESULT_OK && file != null && file.exists()) file.readBytes() else null
        file?.delete()
        if (mmsId < 0) return
        val pending = SmsStore.pendingMms(context, mmsId)

        val pdu = try {
            if (bytes == null || bytes.isEmpty()) null else PduParser.parse(bytes)
        } catch (e: Exception) {
            Log.w(TAG, "Unparseable retrieve-conf", e)
            null
        }
        if (bytes == null || pdu == null || pdu.messageType != Mms.TYPE_RETRIEVE_CONF ||
            (pdu.retrieveStatus != 0 && pdu.retrieveStatus != Mms.RETRIEVE_OK)
        ) {
            if (intent.getBooleanExtra(EXTRA_HQ, false) && pending != null) {
                // The carrier didn't like the high-quality profile; fetch it the normal way.
                Log.w(TAG, "HQ fetch failed (result $resultCode), retrying with carrier defaults")
                download(context, mmsId, pending.contentLocation, pending.subId, hq = false)
                return
            }
            db.setDownloadState(mmsId, QuietDb.DL_FAILED)
            if (pending != null) Notifier.downloadFailed(context, pending.from)
            return
        }
        if (pdu.from == null) pdu.from = pending?.from
        if (pdu.transactionId == null) pdu.transactionId = pending?.transactionId
        SelfNumbers.learnFromIncoming(context, pdu.from, pdu.to)

        val index = SmsStore.loadIndex(context)
        val everyone = listOfNotNull(pdu.from) + pdu.to + pdu.cc
        val participants = index.participantsFor(everyone)
        val key = AddressCanon.keyOf(participants)
        val existing = index.byKey[key]

        val verdict = SpamFilter.check(context, pdu.from ?: "", pdu.bodyText(), index, existing?.threadIds.orEmpty())
        val ackId = pending?.transactionId ?: pdu.transactionId

        if (verdict.blocked) {
            SpamFilter.quarantineMms(context, bytes, pdu, subId, verdict)
        } else {
            val threadId = existing?.primaryThreadId ?: Telephony.Threads.getOrCreateThreadId(context, participants.toSet())
            SmsStore.insertMms(context, pdu, Telephony.Mms.MESSAGE_BOX_INBOX, threadId, subId, read = false)
            val threads = (existing?.threadIds.orEmpty() + threadId).distinct()
            context.contentResolver.delete(SmsStore.mmsUri(mmsId), null, null)
            db.clearDownloadState(mmsId)
            Notifier.notifyConversation(context, key, participants, threads)
            if (ackId != null) Sender.sendAcknowledge(context, ackId, subId)
            return
        }
        context.contentResolver.delete(SmsStore.mmsUri(mmsId), null, null)
        db.clearDownloadState(mmsId)
        Notifier.spamBlocked(context, pdu.from ?: "", verdict.reason)
        if (ackId != null) Sender.sendAcknowledge(context, ackId, subId)
    }
}
