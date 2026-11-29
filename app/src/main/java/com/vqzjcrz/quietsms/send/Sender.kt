package com.vqzjcrz.quietsms.send

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import com.vqzjcrz.quietsms.core.AddressCanon
import com.vqzjcrz.quietsms.core.Bg
import com.vqzjcrz.quietsms.data.Prefs
import com.vqzjcrz.quietsms.data.SmsStore
import com.vqzjcrz.quietsms.mms.MmsFileProvider
import com.vqzjcrz.quietsms.mms.pdu.Mms
import com.vqzjcrz.quietsms.mms.pdu.PduComposer
import com.vqzjcrz.quietsms.mms.pdu.PduParser
import java.io.File

data class Outgoing(
    val recipients: List<String>,
    val text: String,
    val attachments: List<Uri> = emptyList(),
    val subId: Int = -1,
    val subject: String? = null,
    /** Mime types for attachment URIs that can't report one (file:// copies). */
    val mimeTypes: Map<Uri, String> = emptyMap(),
)

object Sender {
    const val EXTRA_URI = "uri"
    const val EXTRA_FILE = "file"
    const val EXTRA_ACK = "ack"
    const val EXTRA_PART = "part"
    const val EXTRA_PARTS = "parts"
    const val ACTION_SMS_SENT = "com.vqzjcrz.quietsms.SMS_SENT"
    const val ACTION_SMS_DELIVERED = "com.vqzjcrz.quietsms.SMS_DELIVERED"

    fun defaultSubId(): Int = SubscriptionManager.getDefaultSmsSubscriptionId()

    @Suppress("DEPRECATION")
    fun smsManager(context: Context, subId: Int): SmsManager {
        val id = if (subId >= 0) subId else defaultSubId()
        return if (Build.VERSION.SDK_INT >= 31) {
            val base = context.getSystemService(SmsManager::class.java)
            if (id >= 0) base.createForSubscriptionId(id) else base
        } else {
            if (id >= 0) SmsManager.getSmsManagerForSubscriptionId(id) else SmsManager.getDefault()
        }
    }

    fun maxMmsBytes(context: Context, subId: Int): Int = try {
        @Suppress("DEPRECATION")
        val v = smsManager(context, subId).carrierConfigValues.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, 600_000)
        if (v in 50_000..5_000_000) v else 600_000
    } catch (e: Exception) {
        600_000
    }

    /** Must be called off the main thread. Throws on failure to queue. */
    fun send(context: Context, out: Outgoing) {
        val text = out.text.trim()
        require(text.isNotEmpty() || out.attachments.isNotEmpty()) { "Nothing to send" }
        val index = SmsStore.loadIndex(context)
        val recipients = index.participantsFor(out.recipients)
        require(recipients.isNotEmpty()) { "No recipients" }
        val subId = if (out.subId >= 0) out.subId else defaultSubId()
        val sm = smsManager(context, subId)
        val longAsMms = Prefs(context).longTextAsMmsSegments
        val segments = if (text.isEmpty()) 0 else sm.divideMessage(text).size
        val useMms = recipients.size > 1 || out.attachments.isNotEmpty() || !out.subject.isNullOrBlank() ||
            (longAsMms in 1 until segments)
        val threadId = index.byKey[AddressCanon.keyOf(recipients)]?.primaryThreadId
            ?: Telephony.Threads.getOrCreateThreadId(context, recipients.toSet())
        if (useMms) sendMms(context, recipients, text, out, subId, threadId) else sendSms(context, recipients[0], text, subId, threadId, sm)
    }

    private fun sendSms(context: Context, to: String, text: String, subId: Int, threadId: Long, sm: SmsManager) {
        val uri = SmsStore.insertOutboxSms(context, to, text, subId, threadId) ?: error("Couldn't save message")
        val parts = sm.divideMessage(text)
        val wantDelivery = Prefs(context).deliveryReports
        val sent = ArrayList<PendingIntent>()
        val delivered = ArrayList<PendingIntent>()
        parts.indices.forEach { i ->
            sent += PendingIntent.getBroadcast(
                context, Bg.nextRequestCode(),
                Intent(context, SmsSentReceiver::class.java).setAction(ACTION_SMS_SENT)
                    .putExtra(EXTRA_URI, uri.toString()).putExtra(EXTRA_PART, i).putExtra(EXTRA_PARTS, parts.size),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            if (wantDelivery) delivered += PendingIntent.getBroadcast(
                context, Bg.nextRequestCode(),
                Intent(context, SmsSentReceiver::class.java).setAction(ACTION_SMS_DELIVERED).putExtra(EXTRA_URI, uri.toString()),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        try {
            if (parts.size <= 1) {
                sm.sendTextMessage(to, null, text, sent.firstOrNull(), delivered.firstOrNull())
            } else {
                sm.sendMultipartTextMessage(to, null, parts, sent, if (wantDelivery) delivered else null)
            }
        } catch (e: Exception) {
            SmsStore.setSmsType(context, uri, Telephony.Sms.MESSAGE_TYPE_FAILED)
            throw e
        }
    }

    private fun sendMms(context: Context, recipients: List<String>, text: String, out: Outgoing, subId: Int, threadId: Long) {
        val max = maxMmsBytes(context, subId)
        val textBytes = text.toByteArray(Charsets.UTF_8).size
        val media = MediaPrep.prepare(context, out.attachments, max - textBytes - 6_000, out.mimeTypes)

        val parts = ArrayList<PduComposer.OutgoingPart>()
        val textLoc = if (text.isNotEmpty()) "text_0.txt" else null
        val smil = PduComposer.smil(textLoc, media.map { it.fileName to it.mime })
        parts += PduComposer.OutgoingPart(Mms.CT_SMIL, smil.toByteArray(Charsets.UTF_8), "smil", "smil.xml", Mms.CHARSET_UTF8)
        if (textLoc != null) parts += PduComposer.OutgoingPart(Mms.CT_TEXT, text.toByteArray(Charsets.UTF_8), "text_0", textLoc, Mms.CHARSET_UTF8)
        media.forEachIndexed { i, m ->
            parts += PduComposer.OutgoingPart(m.mime, m.data, "part_$i", m.fileName, name = m.fileName)
        }
        val txId = "T" + java.lang.Long.toHexString(System.currentTimeMillis()) + Integer.toHexString(Bg.nextRequestCode())
        val bytes = PduComposer.sendReq(recipients, parts, txId, out.subject, requestDeliveryReport = false)

        val pdu = PduParser.parse(bytes)
        pdu.to.clear()
        pdu.to += recipients
        val uri = SmsStore.insertMms(context, pdu, Telephony.Mms.MESSAGE_BOX_OUTBOX, threadId, subId, read = true)
            ?: error("Couldn't save message")

        val file = File(MmsFileProvider.dir(context), "send_${System.nanoTime()}.pdu")
        file.writeBytes(bytes)
        val pi = PendingIntent.getBroadcast(
            context, Bg.nextRequestCode(),
            Intent(context, MmsSentReceiver::class.java).putExtra(EXTRA_URI, uri.toString()).putExtra(EXTRA_FILE, file.absolutePath),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        try {
            smsManager(context, subId).sendMultimediaMessage(context, MmsFileProvider.uriFor(context, file), null, null, pi)
        } catch (e: Exception) {
            file.delete()
            SmsStore.setMmsBox(context, uri, Telephony.Mms.MESSAGE_BOX_FAILED)
            throw e
        }
    }

    /** Tell the MMSC we received a message so it stops re-sending the notification. */
    fun sendAcknowledge(context: Context, transactionId: String, subId: Int) {
        try {
            val file = File(MmsFileProvider.dir(context), "ack_${System.nanoTime()}.pdu")
            file.writeBytes(PduComposer.acknowledgeInd(transactionId))
            val pi = PendingIntent.getBroadcast(
                context, Bg.nextRequestCode(),
                Intent(context, MmsSentReceiver::class.java).putExtra(EXTRA_ACK, true).putExtra(EXTRA_FILE, file.absolutePath),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            smsManager(context, subId).sendMultimediaMessage(context, MmsFileProvider.uriFor(context, file), null, null, pi)
        } catch (e: Exception) {
            // Best effort; the MMSC will just resend the notification.
        }
    }

    /** Re-send a failed message: queue a fresh copy, then remove the failed one. */
    fun retry(context: Context, m: com.vqzjcrz.quietsms.data.Message, recipients: List<String>) {
        if (m.isMms) {
            val dir = File(context.cacheDir, "retry").apply { mkdirs() }
            val mimes = HashMap<Uri, String>()
            val copies = m.attachments.mapIndexed { i, a ->
                val f = File(dir, "${System.nanoTime()}_$i")
                context.contentResolver.openInputStream(a.uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                Uri.fromFile(f).also { mimes[it] = a.mime }
            }
            try {
                send(context, Outgoing(recipients, m.text, copies, m.subId, m.subject, mimes))
            } finally {
                copies.forEach { u -> u.path?.let { File(it).delete() } }
            }
        } else {
            send(context, Outgoing(recipients, m.text, emptyList(), m.subId))
        }
        SmsStore.deleteMessage(context, m)
    }
}
