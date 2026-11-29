package com.vqzjcrz.quietsms.send

import android.app.Activity
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SmsMessage
import com.vqzjcrz.quietsms.core.Bg
import com.vqzjcrz.quietsms.data.SmsStore
import com.vqzjcrz.quietsms.mms.pdu.Mms
import com.vqzjcrz.quietsms.mms.pdu.PduParser
import com.vqzjcrz.quietsms.notify.Notifier
import java.io.File

class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.getStringExtra(Sender.EXTRA_URI)?.let(Uri::parse) ?: return
        val result = resultCode
        val pending = goAsync()
        Bg.run {
            try {
                if (intent.action == Sender.ACTION_SMS_DELIVERED) {
                    val pdu = intent.getByteArrayExtra("pdu")
                    val format = intent.getStringExtra("format")
                    val status = if (pdu != null) SmsMessage.createFromPdu(pdu, format)?.status ?: 0 else 0
                    val st = when {
                        status == 0 -> Telephony.Sms.STATUS_COMPLETE
                        status >= 0x40 -> Telephony.Sms.STATUS_FAILED
                        else -> Telephony.Sms.STATUS_PENDING
                    }
                    SmsStore.setSmsStatus(context, uri, st)
                } else if (result == Activity.RESULT_OK) {
                    if (currentType(context, uri) != Telephony.Sms.MESSAGE_TYPE_FAILED) {
                        SmsStore.setSmsType(context, uri, Telephony.Sms.MESSAGE_TYPE_SENT)
                    }
                } else {
                    SmsStore.setSmsType(context, uri, Telephony.Sms.MESSAGE_TYPE_FAILED, intent.getIntExtra("errorCode", result))
                    Notifier.sendFailed(context, uri)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun currentType(context: Context, uri: Uri): Int =
        context.contentResolver.query(uri, arrayOf("type"), null, null, null)?.use { if (it.moveToFirst()) it.getInt(0) else 0 } ?: 0
}

class MmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = resultCode
        val pending = goAsync()
        Bg.run {
            try {
                intent.getStringExtra(Sender.EXTRA_FILE)?.let { File(it).delete() }
                if (intent.getBooleanExtra(Sender.EXTRA_ACK, false)) return@run
                val uri = intent.getStringExtra(Sender.EXTRA_URI)?.let(Uri::parse) ?: return@run
                if (result == Activity.RESULT_OK) {
                    val conf = intent.getByteArrayExtra(SmsManager.EXTRA_MMS_DATA)?.let {
                        try { PduParser.parse(it) } catch (e: Exception) { null }
                    }
                    val ok = conf == null || conf.responseStatus == 0 || conf.responseStatus == Mms.RESPONSE_OK
                    SmsStore.setMmsBox(
                        context, uri,
                        if (ok) Telephony.Mms.MESSAGE_BOX_SENT else Telephony.Mms.MESSAGE_BOX_FAILED,
                        conf?.messageId, conf?.responseStatus ?: 0,
                    )
                    if (!ok) Notifier.sendFailed(context, uri)
                } else {
                    SmsStore.setMmsBox(context, uri, Telephony.Mms.MESSAGE_BOX_FAILED)
                    Notifier.sendFailed(context, uri)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** "Respond via message" from the incoming-call screen. Required for the default SMS role. */
class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != "android.intent.action.RESPOND_VIA_MESSAGE") {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val recipients = recipientsFrom(intent.data)
        if (text.isNullOrBlank() || recipients.isEmpty()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val app = applicationContext
        Bg.run {
            try {
                Sender.send(app, Outgoing(recipients, text))
            } finally {
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    companion object {
        fun recipientsFrom(data: Uri?): List<String> {
            val ssp = data?.schemeSpecificPart ?: return emptyList()
            return Uri.decode(ssp).substringBefore('?').split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        }
    }
}
