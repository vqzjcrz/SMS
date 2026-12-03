package com.vqzjcrz.quietsms.ui

import android.Manifest
import android.app.Application
import android.app.role.RoleManager
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vqzjcrz.quietsms.backup.Backup
import com.vqzjcrz.quietsms.backup.ThreadRepair
import com.vqzjcrz.quietsms.core.AddressCanon
import com.vqzjcrz.quietsms.core.Addresses
import com.vqzjcrz.quietsms.core.Otp
import com.vqzjcrz.quietsms.core.Bg
import com.vqzjcrz.quietsms.data.Contacts
import com.vqzjcrz.quietsms.data.Conversation
import com.vqzjcrz.quietsms.data.Message
import com.vqzjcrz.quietsms.data.PhoneNorm
import com.vqzjcrz.quietsms.data.Prefs
import com.vqzjcrz.quietsms.data.SelfNumbers
import com.vqzjcrz.quietsms.data.QuietDb
import com.vqzjcrz.quietsms.data.SmsStore
import com.vqzjcrz.quietsms.data.SpamItem
import com.vqzjcrz.quietsms.notify.ActiveConversation
import com.vqzjcrz.quietsms.notify.Notifier
import com.vqzjcrz.quietsms.receive.Incoming
import com.vqzjcrz.quietsms.send.Outgoing
import com.vqzjcrz.quietsms.send.Sender
import com.vqzjcrz.quietsms.spam.SpamFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ListKind(val title: String, val hint: String, val empty: String) {
    BLOCKED_NUMBERS("Blocked numbers", "Phone number", "Texts from these numbers always go to Spam."),
    BLOCKED_WORDS("Blocked words", "Word or phrase", "Texts from strangers containing these go to Spam. People you know are never affected."),
    ALLOWED_NUMBERS("Always allow", "Phone number", "Texts from these numbers always reach your inbox."),
}

sealed interface Screen {
    data object Conversations : Screen
    data class Thread(val key: String, val participants: List<String>, val draft: String = "", val attachments: List<Uri> = emptyList()) : Screen
    data class NewMessage(val draft: String = "", val attachments: List<Uri> = emptyList()) : Screen
    data object Protection : Screen
    data object Blocked : Screen
    data class SpamList(val kind: ListKind) : Screen
    data object Appearance : Screen
    data object Settings : Screen
}

data class ConversationUi(
    val c: Conversation,
    val title: String,
    val photo: String?,
    /** At least one participant is in your contacts. */
    val hasContact: Boolean,
    /** A service sender (short code, named sender, toll-free) rather than a person: goes to the Alerts tab. */
    val automated: Boolean,
    /** One-time code found in the latest message, for one-tap copy. */
    val otp: String?,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Application get() = getApplication()
    val prefs = Prefs(app)
    val norm = PhoneNorm(app)

    // ---------------------------------------------------------------- navigation
    val stack = mutableStateListOf<Screen>(Screen.Conversations)
    val current: Screen get() = stack.last()
    fun push(s: Screen) { stack.add(s) }
    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }
    fun replaceTop(s: Screen) { stack[stack.lastIndex] = s }

    // ---------------------------------------------------------------- state
    var isDefault by mutableStateOf(false); private set
    var conversations by mutableStateOf<List<ConversationUi>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set
    var splitCount by mutableStateOf(0); private set
    var selfNumbers by mutableStateOf<List<String>>(emptyList()); private set
    var selfSuggestion by mutableStateOf<String?>(null); private set
    var spamUnseen by mutableStateOf(0); private set
    var spamItems by mutableStateOf<List<SpamItem>>(emptyList()); private set
    var themeId by mutableStateOf(prefs.theme); private set
    var followSystem by mutableStateOf(prefs.followSystem); private set
    var protection by mutableStateOf(prefs.protection); private set
    var allowCodes by mutableStateOf(prefs.allowCodes); private set
    var silentBlocking by mutableStateOf(prefs.silentBlocking); private set
    var retentionDays by mutableStateOf(prefs.spamRetentionDays); private set
    var blockedNumbers by mutableStateOf(prefs.blockedNumbers.sorted()); private set
    var blockedWords by mutableStateOf(prefs.blockedWords.sorted()); private set
    var allowedNumbers by mutableStateOf(prefs.allowedNumbers.sorted()); private set
    var blockedThisWeek by mutableStateOf(0); private set
    var pinnedOrder by mutableStateOf(prefs.pinnedOrder); private set
    var favoritesOrder by mutableStateOf(prefs.favoritesOrder); private set
    var messages by mutableStateOf<List<Message>>(emptyList()); private set
    var threadLoaded by mutableStateOf(false); private set
    var busy by mutableStateOf<String?>(null); private set
    val events = MutableSharedFlow<String>(extraBufferCapacity = 8)

    private var openKey: String? = null
    /** True only while the app is actually on screen (between onStart and onStop). */
    @Volatile private var visible = false
    private var refreshJob: Job? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    init {
        checkDefault()
        try {
            ctx.contentResolver.registerContentObserver(SmsStore.OBSERVE_URI, true, observer)
        } catch (e: Exception) {
            // ignore
        }
    }

    override fun onCleared() {
        ctx.contentResolver.unregisterContentObserver(observer)
    }

    fun toast(msg: String) { events.tryEmit(msg) }

    fun checkDefault() {
        val was = isDefault
        isDefault = ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_SMS) == true &&
            ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        if (isDefault) {
            if (!was) {
                Contacts.invalidate()
                viewModelScope.launch(Dispatchers.IO) {
                    SelfNumbers.scanProvider(ctx)
                    retryFailedDownloads()
                    refresh()
                }
            }
            refresh()
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            delay(120)
            if (!isDefault) return@launch
            val result = withContext(Dispatchers.IO) { loadConversations() }
            conversations = result.first
            splitCount = result.first.count { it.c.wasSplit }
            selfSuggestion = result.second
            selfNumbers = withContext(Dispatchers.IO) { SelfNumbers.all(ctx) }
            spamUnseen = withContext(Dispatchers.IO) { QuietDb.get(ctx).unseenSpamCount() }
            blockedThisWeek = withContext(Dispatchers.IO) { QuietDb.get(ctx).spamCountSince(System.currentTimeMillis() - 7L * 24 * 3600_000) }
            loaded = true
            openKey?.let { loadThread(it) }
        }
    }

    private fun loadConversations(): Pair<List<ConversationUi>, String?> {
        val index = SmsStore.loadIndex(ctx)
        val list = index.conversations.map { c ->
            val contacts = c.participants.map { Contacts.lookup(ctx, it) }
            val names = c.participants.mapIndexed { i, n -> contacts[i]?.name ?: norm.display(n) }
            val photo = if (c.participants.size == 1) contacts[0]?.photoUri else null
            val hasContact = contacts.any { it != null }
            val automated = !c.isGroup && !hasContact && Addresses.isAutomatedSender(c.participants[0])
            ConversationUi(c, names.joinToString(", "), photo, hasContact, automated, if (automated) Otp.find(c.snippet) else null)
        }
        var suggestion: String? = null
        if (index.selves.isEmpty()) {
            val groups = index.conversations.filter { it.isGroup || (index.threadMembers[it.primaryThreadId]?.size ?: 0) > 1 }
                .mapNotNull { index.threadMembers[it.primaryThreadId] }
            suggestion = SelfNumbers.suggestFromGroups(groups)?.takeIf { it !in prefs.rejectedSelfNumbers }
        }
        return list to suggestion
    }

    private fun retryFailedDownloads() {
        val db = QuietDb.get(ctx)
        db.downloadStates().filter { it.value == QuietDb.DL_FAILED && db.downloadAttempts(it.key) < 3 }.keys.forEach {
            Incoming.retryDownload(ctx, it)
        }
    }

    // ---------------------------------------------------------------- thread

    fun conversationFor(key: String): ConversationUi? = conversations.firstOrNull { it.c.key == key }

    fun copyCode(code: String) {
        val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
        cm.setPrimaryClip(android.content.ClipData.newPlainText("code", code))
        if (android.os.Build.VERSION.SDK_INT < 33) toast("Copied $code")
    }

    fun firstName(number: String): String =
        Contacts.lookup(ctx, number)?.name?.substringBefore(' ')?.takeIf { it.isNotBlank() } ?: norm.display(number)

    fun isKnown(number: String): Boolean = Contacts.lookup(ctx, number) != null

    fun titleFor(participants: List<String>): String =
        participants.joinToString(", ") { Contacts.lookup(ctx, it)?.name ?: norm.display(it) }

    fun openThread(key: String) {
        openKey = key
        ActiveConversation.key = key
        threadLoaded = false
        messages = emptyList()
        loadThread(key)
        Notifier.cancel(ctx, key)
    }

    fun closeThread(key: String) {
        if (openKey == key) {
            openKey = null
            ActiveConversation.key = null
        }
    }

    fun onAppVisible(visible: Boolean) {
        this.visible = visible
        ActiveConversation.key = if (visible) openKey else null
        if (visible) checkDefault()
    }

    private fun loadThread(key: String) {
        viewModelScope.launch {
            val threads = withContext(Dispatchers.IO) { SmsStore.loadIndex(ctx).byKey[key]?.threadIds.orEmpty() }
            val msgs = withContext(Dispatchers.IO) { SmsStore.messages(ctx, threads) }
            if (openKey != key) return@launch
            messages = msgs
            threadLoaded = true
            // The chat stays "open" while the app sits in the background, and new messages
            // still trigger a reload. Only mark read / clear the notification when the chat
            // is really on screen, otherwise a fresh notification vanishes right after it
            // pops up. onAppVisible(true) refreshes, which lands back here once it's seen.
            if (!visible) return@launch
            // Always mark the whole conversation read when it's on screen, not only
            // when an unread message happens to be among the loaded ones.
            val stillUnread = conversations.firstOrNull { it.c.key == key }?.c?.unread == true
            if (stillUnread || msgs.any { !it.read && !it.outgoing }) {
                withContext(Dispatchers.IO) { SmsStore.markRead(ctx, threads) }
            }
            if (visible && openKey == key) Notifier.cancel(ctx, key)
        }
    }

    fun send(participants: List<String>, text: String, attachments: List<Uri>, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = try {
                withContext(Dispatchers.IO) { Bg.call { Sender.send(ctx, Outgoing(participants, text, attachments)) } }
                true
            } catch (e: Exception) {
                toast(e.cause?.message ?: e.message ?: "Couldn't send")
                false
            }
            onDone(ok)
        }
    }

    fun retry(m: Message, participants: List<String>) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { Bg.call { Sender.retry(ctx, m, participants) } }
            } catch (e: Exception) {
                toast(e.cause?.message ?: e.message ?: "Couldn't send")
            }
        }
    }

    fun download(m: Message) {
        viewModelScope.launch(Dispatchers.IO) { Incoming.retryDownload(ctx, m.id); refresh() }
    }

    fun deleteMessage(m: Message) {
        viewModelScope.launch(Dispatchers.IO) { SmsStore.deleteMessage(ctx, m) }
    }

    fun deleteConversation(c: Conversation) {
        viewModelScope.launch(Dispatchers.IO) {
            SmsStore.deleteThreads(ctx, c.threadIds)
            prefs.pinned = prefs.pinned - c.key
        }
    }

    fun markRead(c: Conversation) = setRead(c, true)

    /** Mark a whole chat read or unread. The list updates right away; the provider catches up behind it. */
    fun setRead(c: Conversation, read: Boolean) {
        conversations = conversations.map {
            if (it.c.key != c.key) it
            else it.copy(c = it.c.copy(unread = !read, unreadCount = if (read) 0 else maxOf(1, it.c.unreadCount)))
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (read) {
                SmsStore.markRead(ctx, c.threadIds)
                Notifier.cancel(ctx, c.key)
            } else {
                SmsStore.markUnread(ctx, c.threadIds)
            }
        }
    }

    fun togglePin(key: String) {
        prefs.pinned = if (key in prefs.pinned) prefs.pinned - key else prefs.pinned + key
        refresh()
    }

    /** Save a new order after a drag in the Pinned or Favorites section. */
    fun saveOrder(favorites: Boolean, keys: List<String>) {
        if (favorites) {
            prefs.favoritesOrder = keys
            favoritesOrder = keys
        } else {
            prefs.pinnedOrder = keys
            pinnedOrder = keys
        }
    }

    fun toggleFavorite(key: String) {
        prefs.favorites = if (key in prefs.favorites) prefs.favorites - key else prefs.favorites + key
        refresh()
    }

    fun toggleMute(key: String) {
        prefs.muted = if (key in prefs.muted) prefs.muted - key else prefs.muted + key
        refresh()
    }

    fun draft(key: String) = prefs.draftFor(key)
    fun saveDraft(key: String, text: String) = prefs.setDraft(key, text)

    /** Open (or start) a conversation with these people. */
    fun openWith(recipients: List<String>, draft: String = "", attachments: List<Uri> = emptyList(), replace: Boolean = false) {
        viewModelScope.launch {
            val (key, participants) = withContext(Dispatchers.IO) {
                val index = SmsStore.loadIndex(ctx)
                val p = index.participantsFor(recipients)
                AddressCanon.keyOf(p) to p
            }
            if (participants.isEmpty()) return@launch
            val s = Screen.Thread(key, participants, draft, attachments)
            if (replace) replaceTop(s) else push(s)
        }
    }

    fun blockSender(number: String) {
        addToList(ListKind.BLOCKED_NUMBERS, number)
        toast("Texts from ${norm.display(number)} will go to Spam")
    }

    // ---------------------------------------------------------------- spam

    fun loadSpam(markSeen: Boolean = true) {
        viewModelScope.launch {
            spamItems = withContext(Dispatchers.IO) { QuietDb.get(ctx).spam() }
            if (markSeen) {
                withContext(Dispatchers.IO) { QuietDb.get(ctx).markSpamSeen() }
                spamUnseen = 0
            }
        }
    }

    /** Restore a caught message; "Not spam" also puts the sender on the allow list. */
    fun restoreSpam(item: SpamItem, allowSender: Boolean) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { Bg.call { SpamFilter.restore(ctx, item) } }
            if (ok && allowSender && item.address.isNotBlank()) addToList(ListKind.ALLOWED_NUMBERS, item.address)
            toast(if (ok) "Moved to your inbox" else "Couldn't restore this message")
            loadSpam(markSeen = false)
            refresh()
        }
    }

    fun deleteSpam(item: SpamItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { SpamFilter.delete(ctx, item) }
            loadSpam(markSeen = false)
            refresh()
        }
    }

    fun deleteAllSpam() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { QuietDb.get(ctx).spam().forEach { SpamFilter.delete(ctx, it) } }
            loadSpam(markSeen = false)
            refresh()
        }
    }

    fun setProtectionLevel(p: com.vqzjcrz.quietsms.spam.Protection) { prefs.protection = p; protection = p }
    fun setAllowCodesOn(v: Boolean) { prefs.allowCodes = v; allowCodes = v }
    fun setSilent(v: Boolean) { prefs.silentBlocking = v; silentBlocking = v }
    fun setRetention(days: Int) { prefs.spamRetentionDays = days; retentionDays = days }

    fun listFor(kind: ListKind): List<String> = when (kind) {
        ListKind.BLOCKED_NUMBERS -> blockedNumbers
        ListKind.BLOCKED_WORDS -> blockedWords
        ListKind.ALLOWED_NUMBERS -> allowedNumbers
    }

    fun addToList(kind: ListKind, raw: String) {
        val v = raw.trim()
        if (v.isEmpty()) return
        when (kind) {
            ListKind.BLOCKED_WORDS -> {
                if (prefs.blockedWords.none { it.equals(v, true) }) prefs.blockedWords = prefs.blockedWords + v
            }
            ListKind.BLOCKED_NUMBERS -> {
                val n = norm.normalize(v)
                prefs.blockedNumbers = prefs.blockedNumbers.filterNot { com.vqzjcrz.quietsms.spam.SpamEngine.sameSender(it, n) }.toSet() + n
                prefs.allowedNumbers = prefs.allowedNumbers.filterNot { com.vqzjcrz.quietsms.spam.SpamEngine.sameSender(it, n) }.toSet()
            }
            ListKind.ALLOWED_NUMBERS -> {
                val n = norm.normalize(v)
                prefs.allowedNumbers = prefs.allowedNumbers.filterNot { com.vqzjcrz.quietsms.spam.SpamEngine.sameSender(it, n) }.toSet() + n
                prefs.blockedNumbers = prefs.blockedNumbers.filterNot { com.vqzjcrz.quietsms.spam.SpamEngine.sameSender(it, n) }.toSet()
            }
        }
        syncLists()
    }

    fun removeFromList(kind: ListKind, value: String) {
        when (kind) {
            ListKind.BLOCKED_WORDS -> prefs.blockedWords = prefs.blockedWords - value
            ListKind.BLOCKED_NUMBERS -> prefs.blockedNumbers = prefs.blockedNumbers - value
            ListKind.ALLOWED_NUMBERS -> prefs.allowedNumbers = prefs.allowedNumbers - value
        }
        syncLists()
    }

    private fun syncLists() {
        blockedNumbers = prefs.blockedNumbers.sorted()
        blockedWords = prefs.blockedWords.sortedBy { it.lowercase() }
        allowedNumbers = prefs.allowedNumbers.sorted()
    }

    // ---------------------------------------------------------------- settings

    fun setTheme(id: String) { prefs.theme = id; themeId = id; if (followSystem) setFollow(false) }
    fun setFollow(v: Boolean) { prefs.followSystem = v; followSystem = v }

    fun addSelfNumber(n: String) {
        val v = norm.normalize(n)
        if (v.isEmpty()) return
        prefs.userSelfNumbers = prefs.userSelfNumbers + v
        prefs.rejectedSelfNumbers = prefs.rejectedSelfNumbers - v
        selfSuggestion = null
        refresh()
    }

    fun removeSelfNumber(n: String) {
        val v = norm.normalize(n)
        prefs.userSelfNumbers = prefs.userSelfNumbers.filterNot { norm.normalize(it) == v }.toSet()
        prefs.learnedSelfNumbers = prefs.learnedSelfNumbers.filterNot { norm.normalize(it) == v }.toSet()
        prefs.rejectedSelfNumbers = prefs.rejectedSelfNumbers + v
        refresh()
    }

    fun rejectSuggestion() {
        selfSuggestion?.let { prefs.rejectedSelfNumbers = prefs.rejectedSelfNumbers + it }
        selfSuggestion = null
    }

    fun rescanSelf() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { SelfNumbers.scanProvider(ctx, 2000) }
            refresh()
            toast("Scanned your MMS history")
        }
    }

    fun repairThreads() {
        viewModelScope.launch {
            busy = "Repairing split conversations…"
            try {
                val r = withContext(Dispatchers.IO) {
                    Bg.call { ThreadRepair.repair(ctx) { i, n -> busy = "Repairing split conversations… $i/$n" } }
                }
                val extra = if (r.mmsStuck > 0) " (${r.mmsStuck} MMS couldn't be moved; QuietSMS still shows them together)" else ""
                toast("Merged ${r.threadsMerged} duplicate threads across ${r.conversations} conversations$extra")
            } catch (e: Exception) {
                toast("Repair failed: ${e.message}")
            } finally {
                busy = null
                refresh()
            }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            busy = "Importing…"
            try {
                val r = withContext(Dispatchers.IO) {
                    Bg.call { Backup.import(ctx, uri) { p -> busy = "${p.stage}… ${if (p.done > 0) p.done else ""}" } }
                }
                toast("Imported ${r.sms} texts and ${r.mms} MMS · ${r.skippedDuplicates} duplicates skipped" + if (r.failed > 0) " · ${r.failed} failed" else "")
            } catch (e: Exception) {
                toast("Import failed: ${e.message}")
            } finally {
                busy = null
                refresh()
            }
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            busy = "Exporting…"
            try {
                val r = withContext(Dispatchers.IO) {
                    Backup.export(ctx, uri) { p -> busy = "Exporting ${p.stage.lowercase()}… ${p.done}/${p.total}" }
                }
                toast("Exported ${r.sms} texts and ${r.mms} MMS")
            } catch (e: Exception) {
                toast("Export failed: ${e.message}")
            } finally {
                busy = null
            }
        }
    }
}
