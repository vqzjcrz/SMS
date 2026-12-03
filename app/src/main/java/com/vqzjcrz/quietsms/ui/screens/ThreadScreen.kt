package com.vqzjcrz.quietsms.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.SmsMessage
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.vqzjcrz.quietsms.core.Addresses
import com.vqzjcrz.quietsms.data.Attachment
import com.vqzjcrz.quietsms.data.Contacts
import com.vqzjcrz.quietsms.data.Message
import com.vqzjcrz.quietsms.data.MsgStatus
import com.vqzjcrz.quietsms.ui.AppViewModel
import com.vqzjcrz.quietsms.ui.Screen
import com.vqzjcrz.quietsms.ui.theme.LocalPalette
import com.vqzjcrz.quietsms.ui.theme.Ty
import kotlinx.coroutines.delay
import java.io.File

private sealed interface Row2 {
    val id: String
    data class Day(val ms: Long) : Row2 { override val id = "day$ms" }
    data class Bubble(
        val m: Message,
        val senderLabel: String?,
        val showAvatar: Boolean,
        val showStatus: Boolean,
        val startsRun: Boolean,
        val endsRun: Boolean,
    ) : Row2 { override val id = m.uid }
}

@Composable
fun ThreadScreen(vm: AppViewModel, screen: Screen.Thread, snackbar: SnackbarHostState) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val key = screen.key
    DisposableEffect(key) {
        vm.openThread(key)
        onDispose { vm.closeThread(key) }
    }
    val conv = vm.conversationFor(key)
    val participants = conv?.c?.participants ?: screen.participants
    val isGroup = participants.size > 1
    val fallbackTitle = remember(participants) { vm.titleFor(participants) }
    val title = conv?.title ?: fallbackTitle

    var text by rememberSaveable(key) { mutableStateOf(screen.draft.ifEmpty { vm.draft(key) }) }
    val attachments = remember(key) { mutableStateListOf<Uri>().apply { addAll(screen.attachments) } }
    var sending by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // Set when I tap send, so the next new message (mine) always scrolls into view.
    var followNext by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<Attachment?>(null) }
    var menu by remember { mutableStateOf(false) }
    var showPeople by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }

    LaunchedEffect(text) {
        delay(400)
        vm.saveDraft(key, text)
    }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris -> attachments.addAll(uris) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> attachments.addAll(uris) }

    Scaffold(
        containerColor = p.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column(Modifier.background(p.bg).statusBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", { vm.pop() }, tint = p.text)
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(enabled = isGroup, role = Role.Button) { showPeople = true }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(title, key, conv?.photo, isGroup, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(title, style = Ty.headline, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = when {
                                isGroup -> participants.joinToString(", ") { vm.firstName(it) }
                                Contacts.lookup(ctx, participants.first()) != null -> vm.norm.display(participants.first())
                                else -> null
                            }
                            if (sub != null) Text(sub, style = Ty.caption, color = p.sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (!isGroup && Addresses.isPhoneLike(participants.first()) && !Addresses.isShortCode(participants.first())) {
                        RoundButton(Icons.Outlined.Call, "Call", {
                            ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + participants.first())))
                        })
                    }
                    Box {
                        RoundButton(Icons.Filled.MoreVert, "More options", { menu = true })
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (isGroup) DropdownMenuItem(
                                text = { Text("People") }, leadingIcon = { Icon(Icons.Filled.Group, null) },
                                onClick = { menu = false; showPeople = true },
                            )
                            DropdownMenuItem(
                                text = { Text(if (conv?.c?.pinned == true) "Unpin" else "Pin") }, leadingIcon = { Icon(Icons.Filled.PushPin, null) },
                                onClick = { menu = false; vm.togglePin(key) },
                            )
                            if (conv != null && !conv.automated) DropdownMenuItem(
                                text = { Text(if (conv.c.favorite) "Remove from favorites" else "Add to favorites") },
                                leadingIcon = { Icon(Icons.Filled.Star, null) },
                                onClick = { menu = false; vm.toggleFavorite(key) },
                            )
                            DropdownMenuItem(
                                text = { Text(if (conv?.c?.muted == true) "Unmute" else "Mute notifications") }, leadingIcon = { Icon(Icons.Filled.NotificationsOff, null) },
                                onClick = { menu = false; vm.toggleMute(key) },
                            )
                            if (!isGroup) DropdownMenuItem(
                                text = { Text("Block number") }, leadingIcon = { Icon(Icons.Filled.Block, null) },
                                onClick = { menu = false; confirmBlock = true },
                            )
                            if (conv != null) DropdownMenuItem(
                                text = { Text("Delete conversation") }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
                                onClick = { menu = false; confirmDelete = true },
                            )
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
            }
        },
        bottomBar = {
            Composer(
                text = text,
                onText = { text = it },
                attachments = attachments,
                onRemove = { attachments.remove(it) },
                mms = isGroup || attachments.isNotEmpty(),
                sending = sending,
                onAttachMedia = {
                    pickMedia.launch(PickVisualMediaRequest.Builder().setMediaType(ActivityResultContracts.PickVisualMedia.ImageAndVideo).build())
                },
                onAttachFile = { pickFiles.launch(arrayOf("*/*")) },
                onSend = {
                    sending = true
                    followNext = true
                    vm.send(participants, text, attachments.toList()) { ok ->
                        if (ok) {
                            text = ""
                            attachments.clear()
                            vm.saveDraft(key, "")
                        }
                        sending = false
                    }
                },
            )
        },
    ) { padding ->
        val rows = remember(vm.messages, isGroup) { buildRows(vm, vm.messages, isGroup) }
        // Follow the newest message. Keyed on the newest row, not the count, and done with
        // requestScrollToItem: a plain scroll here runs before the list has measured the new
        // row, sees "already at the bottom" and does nothing, then the list keeps the old
        // bottom message anchored and the new one ends up hidden under the composer.
        val newest = rows.lastOrNull()
        LaunchedEffect(newest?.id) {
            if (newest == null) return@LaunchedEffect
            val mine = (newest as? Row2.Bubble)?.m?.outgoing == true
            val nearBottom = listState.firstVisibleItemIndex <= 2
            if (mine || followNext || nearBottom) {
                if (mine) followNext = false
                listState.requestScrollToItem(0)
                withFrameNanos { }
                if (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0) {
                    listState.animateScrollToItem(0)
                }
            }
        }
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (!vm.threadLoaded && conv != null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = p.accent, strokeWidth = 2.5.dp)
            } else if (rows.isEmpty()) {
                Text(
                    if (isGroup) "Start a group MMS with ${participants.size} people" else "No messages yet",
                    style = Ty.bodySmall, color = p.sub, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            }
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                items(rows.asReversed(), key = { it.id }) { row ->
                    when (row) {
                        is Row2.Day -> Text(
                            formatDay(ctx, row.ms) + " · " + formatTime(ctx, row.ms),
                            style = Ty.caption, color = p.sub, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp),
                        )
                        is Row2.Bubble -> MessageBubble(
                            vm = vm,
                            m = row.m,
                            group = isGroup,
                            senderLabel = row.senderLabel,
                            showAvatar = row.showAvatar,
                            startsRun = row.startsRun,
                            endsRun = row.endsRun,
                            showStatus = row.showStatus,
                            onOpen = { a -> if (a.isImage) viewer = a else openAttachment(ctx, a) },
                            onRetry = { vm.retry(row.m, participants) },
                            onDownload = { vm.download(row.m) },
                            onDelete = { vm.deleteMessage(row.m) },
                        )
                    }
                }
            }
        }
    }

    viewer?.let { a ->
        Dialog(onDismissRequest = { viewer = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { viewer = null }) {
                val bmp = rememberBitmap(a.uri, 2048)
                if (bmp != null) Image(bmp, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                else CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp)) {
                    TextButton(onClick = { openAttachment(ctx, a) }) { Text("Open with…", color = Color.White) }
                    IconButton(onClick = { viewer = null }) { Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White) }
                }
            }
        }
    }

    if (showPeople) {
        AlertDialog(
            onDismissRequest = { showPeople = false },
            containerColor = p.surface,
            title = { Text("${participants.size} people", color = p.text) },
            text = {
                LazyColumn {
                    items(participants) { n ->
                        val c = Contacts.lookup(ctx, n)
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { showPeople = false; vm.openWith(listOf(n)) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(c?.name ?: n, n, c?.photoUri, false, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(c?.name ?: vm.norm.display(n), style = Ty.item, color = p.text)
                                if (c != null) Text(vm.norm.display(n), style = Ty.bodySmall, color = p.sub)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPeople = false }) { Text("Close") } },
        )
    }

    if (confirmDelete && conv != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete conversation?") },
            text = { Text("All messages with $title will be permanently deleted.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteConversation(conv.c); vm.pop() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    if (confirmBlock) {
        AlertDialog(
            onDismissRequest = { confirmBlock = false },
            title = { Text("Block ${vm.norm.display(participants.first())}?") },
            text = { Text("New texts from this number will go straight to Spam without a notification. You can undo this under Spam protection → Blocked numbers.") },
            confirmButton = { TextButton(onClick = { confirmBlock = false; vm.blockSender(participants.first()) }) { Text("Block") } },
            dismissButton = { TextButton(onClick = { confirmBlock = false }) { Text("Cancel") } },
        )
    }
}

private fun buildRows(vm: AppViewModel, messages: List<Message>, isGroup: Boolean): List<Row2> {
    val out = ArrayList<Row2>()
    val lastOutgoing = messages.lastOrNull { it.outgoing }
    val names = HashMap<String, String>()
    fun sameRun(a: Message?, b: Message?): Boolean =
        a != null && b != null && a.outgoing == b.outgoing && (a.outgoing || a.sender == b.sender) &&
            sameDay(a.date, b.date) && kotlin.math.abs(b.date - a.date) < 10 * 60_000
    messages.forEachIndexed { i, m ->
        val prev = messages.getOrNull(i - 1)
        val next = messages.getOrNull(i + 1)
        if (prev == null || !sameDay(prev.date, m.date)) out += Row2.Day(m.date)
        val startsRun = !sameRun(prev, m)
        val endsRun = !sameRun(m, next)
        val label = if (isGroup && !m.outgoing && m.sender != null && startsRun) {
            names.getOrPut(m.sender) { vm.titleFor(listOf(m.sender)) }
        } else null
        val showStatus = m == lastOutgoing || m.status == MsgStatus.FAILED || m.status == MsgStatus.SENDING
        out += Row2.Bubble(m, label, isGroup && !m.outgoing && endsRun, showStatus, startsRun, endsRun)
    }
    return out
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    vm: AppViewModel,
    m: Message,
    group: Boolean,
    senderLabel: String?,
    showAvatar: Boolean,
    showStatus: Boolean,
    startsRun: Boolean,
    endsRun: Boolean,
    onOpen: (Attachment) -> Unit,
    onRetry: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val out = m.outgoing
    val bubbleColor = if (out) p.accent else p.inBubble
    val textColor = if (out) p.onAccent else p.text
    // Round outer corners; tighter corners where bubbles of one run touch.
    val big = 18.dp
    val small = 6.dp
    val shape = if (out) {
        RoundedCornerShape(topStart = big, topEnd = if (startsRun) big else small, bottomEnd = if (endsRun) big else small, bottomStart = big)
    } else {
        RoundedCornerShape(topStart = if (startsRun) big else small, topEnd = big, bottomEnd = big, bottomStart = if (endsRun) big else small)
    }
    val avatarGutter = if (group && !out) 36.dp else 0.dp

    Column(
        Modifier.fillMaxWidth().padding(top = if (startsRun) 12.dp else 2.dp),
        horizontalAlignment = if (out) Alignment.End else Alignment.Start,
    ) {
        if (senderLabel != null) {
            Text(
                senderLabel, style = Ty.caption, color = p.sub,
                modifier = Modifier.padding(start = avatarGutter + 12.dp, bottom = 4.dp),
            )
        }
        Row(verticalAlignment = Alignment.Bottom) {
            if (group && !out) {
                if (showAvatar && m.sender != null) {
                    val c = remember(m.sender) { Contacts.lookup(ctx, m.sender) }
                    Avatar(c?.name ?: m.sender, m.sender, c?.photoUri, false, 28.dp)
                } else {
                    Spacer(Modifier.width(28.dp))
                }
                Spacer(Modifier.width(8.dp))
            }
            Box {
                Column(
                    horizontalAlignment = if (out) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.widthIn(max = 280.dp).combinedClickable(
                        onClick = { if (m.status == MsgStatus.FAILED) onRetry() },
                        onLongClick = { menu = true },
                    ),
                ) {
                    when (m.status) {
                        MsgStatus.NOT_DOWNLOADED, MsgStatus.DOWNLOADING, MsgStatus.DOWNLOAD_FAILED -> {
                            Row(
                                Modifier.clip(shape).background(bubbleColor).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f, fill = false)) {
                                    Text("Multimedia message", style = Ty.body.copy(fontWeight = FontWeight.Medium), color = textColor)
                                    val sizeLabel = if (m.sizeBytes > 0) " · ${m.sizeBytes / 1024} KB" else ""
                                    Text(
                                        when (m.status) {
                                            MsgStatus.DOWNLOADING -> "Downloading…$sizeLabel"
                                            MsgStatus.DOWNLOAD_FAILED -> "Download failed$sizeLabel"
                                            else -> "Not downloaded$sizeLabel"
                                        },
                                        style = Ty.caption, color = textColor,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                if (m.status == MsgStatus.DOWNLOADING) {
                                    CircularProgressIndicator(Modifier.padding(10.dp).size(24.dp), strokeWidth = 2.dp, color = textColor)
                                } else {
                                    IconButton(onClick = onDownload) { Icon(Icons.Filled.Download, contentDescription = "Download", tint = textColor) }
                                }
                            }
                        }
                        else -> {
                            m.attachments.forEach { a ->
                                if (a.isImage) {
                                    val bmp = rememberBitmap(a.uri, 1080)
                                    Box(
                                        Modifier.clip(shape).background(p.surface2).widthIn(min = 120.dp, max = 250.dp).clickable { onOpen(a) },
                                    ) {
                                        if (bmp != null) {
                                            Image(bmp, contentDescription = "Photo", contentScale = ContentScale.FillWidth, modifier = Modifier.widthIn(max = 250.dp))
                                        } else {
                                            Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Image, null, tint = p.sub) }
                                        }
                                    }
                                } else {
                                    Row(
                                        Modifier.clip(shape).background(bubbleColor).clickable { onOpen(a) }.padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(if (a.isVideo || a.isAudio) Icons.Filled.PlayArrow else Icons.Filled.Description, contentDescription = null, tint = textColor)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            a.name ?: when {
                                                a.isVideo -> "Video"
                                                a.isAudio -> "Audio"
                                                a.mime.contains("vcard") -> "Contact card"
                                                else -> "Attachment"
                                            },
                                            style = Ty.body, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            if (m.text.isNotBlank() || m.subject != null) {
                                Column(Modifier.clip(shape).background(bubbleColor).padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    m.subject?.let { Text(it, style = Ty.body.copy(fontWeight = FontWeight.SemiBold), color = textColor) }
                                    if (m.text.isNotBlank()) Text(linkify(m.text, textColor), style = Ty.body, color = textColor)
                                }
                            }
                        }
                    }
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (m.text.isNotBlank()) DropdownMenuItem(
                        text = { Text("Copy text") }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                        onClick = {
                            menu = false
                            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("message", m.text))
                        },
                    )
                    if (m.status == MsgStatus.FAILED) DropdownMenuItem(
                        text = { Text("Retry") }, leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                        onClick = { menu = false; onRetry() },
                    )
                    if (m.status == MsgStatus.DOWNLOAD_FAILED || m.status == MsgStatus.NOT_DOWNLOADED) DropdownMenuItem(
                        text = { Text("Download") }, leadingIcon = { Icon(Icons.Filled.Download, null) },
                        onClick = { menu = false; onDownload() },
                    )
                    if (!m.outgoing && m.sender != null && !vm.isKnown(m.sender)) DropdownMenuItem(
                        text = { Text("Block sender") }, leadingIcon = { Icon(Icons.Filled.Block, null) },
                        onClick = { menu = false; vm.blockSender(m.sender) },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
        if (showStatus) {
            val status = when (m.status) {
                MsgStatus.SENDING -> "Sending…"
                MsgStatus.FAILED -> "Not sent · tap to retry"
                MsgStatus.DELIVERED -> "Delivered"
                MsgStatus.SENT -> "Sent"
                else -> null
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = avatarGutter + 4.dp, end = 4.dp, top = 4.dp)) {
                if (m.status == MsgStatus.FAILED) {
                    Icon(Icons.Filled.ErrorOutline, null, tint = p.warnText, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    listOfNotNull(status, formatTime(ctx, m.date)).joinToString(" · "),
                    style = Ty.caption, color = if (m.status == MsgStatus.FAILED) p.warnText else p.sub,
                )
                if (m.status == MsgStatus.DELIVERED) {
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Filled.DoneAll, null, tint = p.sub, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

private val URL_RE = Regex("(?i)\\b((https?://|www\\.)[^\\s<>\"]+|[a-z0-9.-]+\\.(com|net|org|io|gov|edu|us|co|me|app|dev|ly)(/[^\\s<>\"]*)?)")
private val PHONE_RE = Regex("(?<!\\w)(\\+?1[ .-]?)?\\(?\\d{3}\\)?[ .-]?\\d{3}[ .-]?\\d{4}(?!\\w)")

private fun linkify(text: String, color: Color): AnnotatedString {
    data class Hit(val range: IntRange, val url: String)
    val hits = ArrayList<Hit>()
    URL_RE.findAll(text).forEach { m ->
        val raw = m.value.trimEnd('.', ',', ')', '!', '?')
        val url = if (raw.startsWith("http", true)) raw else "https://$raw"
        hits += Hit(m.range.first until m.range.first + raw.length, url)
    }
    PHONE_RE.findAll(text).forEach { m ->
        if (hits.none { it.range.first <= m.range.last && m.range.first <= it.range.last }) {
            hits += Hit(m.range, "tel:" + m.value.filter { it.isDigit() || it == '+' })
        }
    }
    if (hits.isEmpty()) return AnnotatedString(text)
    hits.sortBy { it.range.first }
    val style = TextLinkStyles(style = SpanStyle(color = color, textDecoration = TextDecoration.Underline))
    return buildAnnotatedString {
        var i = 0
        for (h in hits) {
            if (h.range.first < i) continue
            append(text.substring(i, h.range.first))
            withLink(LinkAnnotation.Url(h.url, style)) { append(text.substring(h.range.first, h.range.last + 1)) }
            i = h.range.last + 1
        }
        if (i < text.length) append(text.substring(i))
    }
}

/** Copy an MMS part to cache and hand it to another app. */
fun openAttachment(context: Context, a: Attachment) {
    try {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val ext = a.mime.substringAfter('/').substringBefore(';').substringBefore('+').take(5)
        val name = (a.name?.replace(Regex("[^A-Za-z0-9._-]"), "_") ?: "attachment_${a.partId}").let { if (it.contains('.')) it else "$it.$ext" }
        val f = File(dir, name)
        context.contentResolver.openInputStream(a.uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, a.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                null,
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: Exception) {
        // nothing to open with
    }
}

@Composable
private fun Composer(
    text: String,
    onText: (String) -> Unit,
    attachments: List<Uri>,
    onRemove: (Uri) -> Unit,
    mms: Boolean,
    sending: Boolean,
    onAttachMedia: () -> Unit,
    onAttachFile: () -> Unit,
    onSend: () -> Unit,
) {
    val p = LocalPalette.current
    var attachMenu by remember { mutableStateOf(false) }
    Column(Modifier.background(p.bg).navigationBarsPadding().imePadding()) {
        if (attachments.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(attachments.toList()) { uri ->
                    Box(Modifier.size(76.dp)) {
                        val bmp = rememberBitmap(uri, 256)
                        Box(
                            Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(p.surface2),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (bmp != null) Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Icon(Icons.Filled.Description, null, tint = p.sub)
                        }
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(3.dp).size(22.dp).clip(CircleShape).background(p.text)
                                .clickable(role = Role.Button, onClickLabel = "Remove attachment") { onRemove(uri) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove", tint = p.bg, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
            Box {
                RoundButton(Icons.Outlined.AddCircleOutline, "Attach photo or file", { attachMenu = true })
                DropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                    DropdownMenuItem(text = { Text("Photos & videos") }, leadingIcon = { Icon(Icons.Filled.Image, null) }, onClick = { attachMenu = false; onAttachMedia() })
                    DropdownMenuItem(text = { Text("File") }, leadingIcon = { Icon(Icons.Filled.Description, null) }, onClick = { attachMenu = false; onAttachFile() })
                }
            }
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(p.surface2).padding(horizontal = 16.dp, vertical = 13.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) Text(if (mms) "Group message" else "Message", style = Ty.body, color = p.sub)
                BasicTextField(
                    value = text,
                    onValueChange = onText,
                    maxLines = 6,
                    textStyle = Ty.body.copy(color = p.text),
                    cursorBrush = SolidColor(p.accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.width(8.dp))
            val canSend = !sending && (text.isNotBlank() || attachments.isNotEmpty())
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (canSend) p.accent else p.surface2)
                    .clickable(enabled = canSend, role = Role.Button, onClickLabel = "Send", onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                if (sending) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = p.accent)
                else Icon(Icons.Filled.ArrowUpward, contentDescription = "Send", tint = if (canSend) p.onAccent else p.sub, modifier = Modifier.size(22.dp))
            }
        }
        if (!mms && text.length > 60) {
            val info = remember(text) { SmsMessage.calculateLength(text, false) }
            Text(
                "${info[2]} left · ${info[0]} SMS",
                style = Ty.caption, color = p.sub,
                modifier = Modifier.padding(start = 72.dp, bottom = 8.dp),
            )
        }
    }
}
