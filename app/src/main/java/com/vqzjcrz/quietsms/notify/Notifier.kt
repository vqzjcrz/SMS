package com.vqzjcrz.quietsms.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import com.vqzjcrz.quietsms.R
import com.vqzjcrz.quietsms.core.Bg
import com.vqzjcrz.quietsms.core.Otp
import com.vqzjcrz.quietsms.data.Contacts
import com.vqzjcrz.quietsms.data.Message
import com.vqzjcrz.quietsms.data.MsgStatus
import com.vqzjcrz.quietsms.data.PhoneNorm
import com.vqzjcrz.quietsms.data.Prefs
import com.vqzjcrz.quietsms.data.SmsStore
import com.vqzjcrz.quietsms.send.Outgoing
import com.vqzjcrz.quietsms.send.Sender
import com.vqzjcrz.quietsms.ui.MainActivity

/** Which conversation is open on screen (no notifications for it). */
object ActiveConversation {
    @Volatile var key: String? = null
}

object Notifier {
    const val CH_MESSAGES = "messages"
    const val CH_FAILED = "failed"
    const val CH_SPAM = "spam"

    const val ACTION_OPEN = "com.vqzjcrz.quietsms.OPEN"
    const val ACTION_OPEN_SPAM = "com.vqzjcrz.quietsms.OPEN_SPAM"
    const val EXTRA_KEY = "key"
    const val EXTRA_PARTICIPANTS = "participants"
    const val EXTRA_THREADS = "threads"
    const val KEY_REPLY = "reply"
    const val EXTRA_CODE = "code"

    private const val ID_SPAM = 0x5157
    private const val ID_FAILED = 0x5158

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "New text and multimedia messages"
        })
        nm.createNotificationChannel(NotificationChannel(CH_FAILED, "Failed messages", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_SPAM, "Blocked spam", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Quiet notice when a message is filtered to Spam"
        })
    }

    fun idFor(key: String) = key.hashCode()

    fun cancel(context: Context, key: String) {
        context.getSystemService(NotificationManager::class.java).cancel(idFor(key))
    }

    fun displayName(context: Context, address: String?, norm: PhoneNorm = PhoneNorm(context)): String {
        if (address.isNullOrBlank()) return "Unknown"
        return Contacts.lookup(context, address)?.name ?: norm.display(address)
    }

    fun preview(m: Message): String = when {
        m.status == MsgStatus.NOT_DOWNLOADED || m.status == MsgStatus.DOWNLOADING || m.status == MsgStatus.DOWNLOAD_FAILED -> "Multimedia message"
        m.text.isNotBlank() -> m.text
        m.attachments.any { it.isImage } -> "📷 Photo"
        m.attachments.any { it.isVideo } -> "🎬 Video"
        m.attachments.any { it.isAudio } -> "🎤 Audio"
        m.attachments.isNotEmpty() -> "📎 Attachment"
        m.subject != null -> m.subject
        else -> "Message"
    }

    fun notifyConversation(context: Context, key: String, participants: List<String>, threadIds: List<Long>) {
        val prefs = Prefs(context)
        if (key in prefs.muted || ActiveConversation.key == key) return
        val unread = SmsStore.unreadMessages(context, threadIds)
        if (unread.isEmpty()) return
        val norm = PhoneNorm(context)
        val title = participants.joinToString(", ") { displayName(context, it, norm) }
        val me = Person.Builder().setName("You").build()
        val style = Notification.MessagingStyle(me)
        if (participants.size > 1) {
            style.conversationTitle = title
            style.isGroupConversation = true
        }
        for (m in unread) {
            val who = m.sender ?: participants.firstOrNull()
            val person = Person.Builder().setName(displayName(context, who, norm)).setKey(who).build()
            style.addMessage(Notification.MessagingStyle.Message(preview(m), m.date, person))
        }

        val open = PendingIntent.getActivity(
            context, idFor(key),
            Intent(context, MainActivity::class.java).setAction(ACTION_OPEN)
                .putExtra(EXTRA_KEY, key)
                .putStringArrayListExtra(EXTRA_PARTICIPANTS, ArrayList(participants))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val base = Intent(context, NotificationActionReceiver::class.java)
            .putExtra(EXTRA_KEY, key)
            .putStringArrayListExtra(EXTRA_PARTICIPANTS, ArrayList(participants))
            .putExtra(EXTRA_THREADS, threadIds.toLongArray())
        val replyPi = PendingIntent.getBroadcast(
            context, idFor(key), Intent(base).setAction(NotificationActionReceiver.ACTION_REPLY),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val readPi = PendingIntent.getBroadcast(
            context, idFor(key) + 1, Intent(base).setAction(NotificationActionReceiver.ACTION_MARK_READ),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val reply = Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_reply), "Reply", replyPi)
            .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Reply").build())
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
            .setAllowGeneratedReplies(true)
            .build()
        val read = Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_check), "Mark read", readPi)
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .build()
        // One-tap copy for verification codes (copies, marks read and clears the notification).
        val code = Otp.find(preview(unread.last()))
        val copy = code?.let {
            val copyPi = PendingIntent.getBroadcast(
                context, idFor(key) + 2,
                Intent(base).setAction(NotificationActionReceiver.ACTION_COPY_CODE).putExtra(EXTRA_CODE, it),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_copy), "Copy $it", copyPi).build()
        }
        val builder = Notification.Builder(context, CH_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setStyle(style)
            .setContentTitle(title)
            .setContentText(preview(unread.last()))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setNumber(unread.size)
        if (copy != null) builder.addAction(copy)
        builder.addAction(reply).addAction(read)
        post(context, idFor(key), builder.build())
    }

    fun spamBlocked(context: Context, sender: String, reason: String) {
        if (Prefs(context).silentBlocking) return
        val open = PendingIntent.getActivity(
            context, ID_SPAM,
            Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_SPAM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(context, CH_SPAM)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("Filtered: ${displayName(context, sender)}")
            .setContentText(reason)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        post(context, ID_SPAM, n)
    }

    fun sendFailed(context: Context, @Suppress("UNUSED_PARAMETER") messageUri: Uri) {
        val n = Notification.Builder(context, CH_FAILED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Message not sent")
            .setContentText("Open QuietSMS to retry")
            .setContentIntent(
                PendingIntent.getActivity(
                    context, ID_FAILED,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setAutoCancel(true)
            .build()
        post(context, ID_FAILED, n)
    }

    fun downloadFailed(context: Context, from: String?) {
        val n = Notification.Builder(context, CH_FAILED)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Couldn't download MMS")
            .setContentText("From ${displayName(context, from)} · open the chat to retry (mobile data must be on)")
            .setContentIntent(
                PendingIntent.getActivity(
                    context, ID_FAILED + 1,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setAutoCancel(true)
            .build()
        post(context, ID_FAILED + 1, n)
    }

    private fun post(context: Context, id: Int, n: Notification) {
        try {
            context.getSystemService(NotificationManager::class.java).notify(id, n)
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS not granted
        }
    }
}

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(Notifier.EXTRA_KEY) ?: return
        val participants = intent.getStringArrayListExtra(Notifier.EXTRA_PARTICIPANTS)?.toList().orEmpty()
        val threads = intent.getLongArrayExtra(Notifier.EXTRA_THREADS)?.toList().orEmpty()
        val replyText = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifier.KEY_REPLY)?.toString()
        if (intent.action == ACTION_COPY_CODE) {
            intent.getStringExtra(Notifier.EXTRA_CODE)?.let { code ->
                context.getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("code", code))
            }
        }
        val app = context.applicationContext
        val pending = goAsync()
        Bg.run {
            try {
                if (intent.action == ACTION_REPLY && !replyText.isNullOrBlank() && participants.isNotEmpty()) {
                    Sender.send(app, Outgoing(participants, replyText))
                }
                SmsStore.markRead(app, threads)
                Notifier.cancel(app, key)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "com.vqzjcrz.quietsms.REPLY"
        const val ACTION_MARK_READ = "com.vqzjcrz.quietsms.MARK_READ"
        const val ACTION_COPY_CODE = "com.vqzjcrz.quietsms.COPY_CODE"
    }
}
