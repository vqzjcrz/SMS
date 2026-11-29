package com.vqzjcrz.quietsms.data

import android.net.Uri

data class Conversation(
    /** Canonical participant key, e.g. "+15552223333|+15554445555". Stable across thread splits. */
    val key: String,
    val participants: List<String>,
    /** Every system thread that belongs to these participants (usually 1; more if it was split). */
    val threadIds: List<Long>,
    val primaryThreadId: Long,
    val date: Long,
    val snippet: String,
    val unread: Boolean,
    val unreadCount: Int,
    val messageCount: Int,
    val pinned: Boolean,
    val muted: Boolean,
    val favorite: Boolean = false,
) {
    val isGroup: Boolean get() = participants.size > 1
    val wasSplit: Boolean get() = threadIds.size > 1
}

enum class MsgStatus { RECEIVED, SENT, DELIVERED, SENDING, FAILED, DRAFT, NOT_DOWNLOADED, DOWNLOADING, DOWNLOAD_FAILED }

data class Attachment(val partId: Long, val mime: String, val name: String?) {
    val uri: Uri get() = Uri.parse("content://mms/part/$partId")
    val isImage: Boolean get() = mime.startsWith("image/")
    val isVideo: Boolean get() = mime.startsWith("video/")
    val isAudio: Boolean get() = mime.startsWith("audio/")
}

data class Message(
    val id: Long,
    val isMms: Boolean,
    val threadId: Long,
    /** Milliseconds. */
    val date: Long,
    val status: MsgStatus,
    val sender: String?,
    val text: String,
    val subject: String?,
    val attachments: List<Attachment>,
    val read: Boolean,
    val subId: Int,
    val sizeBytes: Long = 0,
) {
    val outgoing: Boolean get() = status in OUTGOING
    val uid: String get() = (if (isMms) "m" else "s") + id

    companion object {
        private val OUTGOING = setOf(MsgStatus.SENT, MsgStatus.DELIVERED, MsgStatus.SENDING, MsgStatus.FAILED, MsgStatus.DRAFT)
    }
}
