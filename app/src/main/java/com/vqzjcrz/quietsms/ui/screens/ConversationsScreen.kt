package com.vqzjcrz.quietsms.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vqzjcrz.quietsms.spam.Protection
import com.vqzjcrz.quietsms.ui.AppViewModel
import com.vqzjcrz.quietsms.ui.ConversationUi
import com.vqzjcrz.quietsms.ui.Screen
import com.vqzjcrz.quietsms.ui.theme.LocalPalette
import com.vqzjcrz.quietsms.ui.theme.Manrope

private enum class InboxTab { PEOPLE, ALERTS }

@Composable
fun ConversationsScreen(vm: AppViewModel, snackbar: SnackbarHostState) {
    val p = LocalPalette.current
    var query by remember { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(InboxTab.PEOPLE) }
    var confirmDelete by remember { mutableStateOf<ConversationUi?>(null) }
    val people = vm.conversations.filterNot { it.automated }
        .sortedWith(
            compareByDescending<ConversationUi> { it.c.pinned }
                .thenByDescending { it.hasContact || it.c.isGroup }
                .thenByDescending { it.c.date },
        )
    val alerts = vm.conversations.filter { it.automated }
        .sortedWith(compareByDescending<ConversationUi> { it.c.pinned }.thenByDescending { it.c.date })
    val peopleUnread = people.count { it.c.unread }
    val alertsUnread = alerts.count { it.c.unread }

    Scaffold(
        containerColor = p.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            Row(
                Modifier.navigationBarsPadding().height(58.dp).shadow(10.dp, RoundedCornerShape(20.dp)).clip(RoundedCornerShape(20.dp))
                    .background(p.accent).clickable(role = Role.Button) { vm.push(Screen.NewMessage()) }.padding(start = 18.dp, end = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Edit, contentDescription = null, tint = p.onAccent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("New chat", color = p.onAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        },
    ) { padding ->
        val list = (if (query.isBlank()) (if (tab == InboxTab.PEOPLE) people else alerts) else people + alerts).let { l ->
            if (query.isBlank()) l else {
                val q = query.trim().lowercase()
                l.filter { it.title.lowercase().contains(q) || it.c.snippet.lowercase().contains(q) || it.c.participants.any { p -> p.contains(q) } }
            }
        }
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp)) {
                item("header") {
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Messages", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, color = p.text, modifier = Modifier.weight(1f))
                        RoundButton(Icons.Outlined.Shield, "Spam protection", { vm.push(Screen.Protection) }, badge = vm.spamUnseen > 0)
                        RoundButton(Icons.Filled.Settings, "Settings", { vm.push(Screen.Settings) })
                    }
                }
                item("search") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(48.dp).clip(RoundedCornerShape(24.dp))
                            .background(p.surface2).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = p.sub, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) Text("Search conversations", color = p.sub, fontSize = 15.sp)
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(color = p.text, fontSize = 15.sp, fontFamily = Manrope),
                                cursorBrush = SolidColor(p.accent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (query.isNotEmpty()) {
                            Icon(
                                Icons.Filled.Close, contentDescription = "Clear search", tint = p.sub,
                                modifier = Modifier.size(20.dp).clip(CircleShape).clickable(role = Role.Button) { query = "" },
                            )
                        }
                    }
                }
                item("filters") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterPill(if (peopleUnread > 0) "People · $peopleUnread" else "People", tab == InboxTab.PEOPLE) { tab = InboxTab.PEOPLE } }
                        item { FilterPill(if (alertsUnread > 0) "Alerts · $alertsUnread" else "Alerts", tab == InboxTab.ALERTS) { tab = InboxTab.ALERTS } }
                    }
                }
                if (query.isBlank() && tab == InboxTab.PEOPLE) {
                    item("spam-card") { SpamSummaryCard(vm) }
                    vm.selfSuggestion?.let { s ->
                        item("self") {
                            Banner(
                                "Is ${vm.norm.display(s)} your number? Confirming it keeps group chats from splitting.",
                                listOf("Not mine" to { vm.rejectSuggestion() }, "Yes, it's me" to { vm.addSelfNumber(s) }),
                            )
                        }
                    }
                    if (vm.selfSuggestion == null && vm.loaded && vm.selfNumbers.isEmpty() && vm.conversations.any { it.c.isGroup }) {
                        item("self-missing") {
                            Banner(
                                "Your SIM didn't share your number. Add it so group chats stay together.",
                                listOf("Add number" to { vm.push(Screen.Settings) }),
                            )
                        }
                    }
                    if (vm.splitCount > 0) {
                        item("split") {
                            Banner(
                                "${vm.splitCount} chat${if (vm.splitCount == 1) " was" else "s were"} split into duplicates by another app. They're shown merged here.",
                                listOf("Fix permanently" to { vm.repairThreads() }),
                            )
                        }
                    }
                }
                if (!vm.loaded) {
                    item("loading") {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = p.accent) }
                    }
                } else if (list.isEmpty()) {
                    item("empty") {
                        Text(
                            when {
                                query.isNotBlank() -> "No matches"
                                tab == InboxTab.ALERTS -> "Codes and alerts from short numbers and services show up here"
                                else -> "No conversations yet"
                            },
                            color = p.sub, fontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth().padding(48.dp),
                        )
                    }
                }
                items(list, key = { it.c.key }) { conv ->
                    ConversationRow(
                        conv,
                        onCopyCode = { vm.copyCode(it) },
                        onClick = { vm.push(Screen.Thread(conv.c.key, conv.c.participants)) },
                        onPin = { vm.togglePin(conv.c.key) },
                        onMute = { vm.toggleMute(conv.c.key) },
                        onRead = { vm.markRead(conv.c) },
                        onDelete = { confirmDelete = conv },
                    )
                }
            }
            vm.busy?.let { BusyOverlay(it) }
        }
    }

    confirmDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete conversation?") },
            text = { Text("All messages with ${c.title} will be permanently deleted.") },
            confirmButton = { TextButton(onClick = { vm.deleteConversation(c.c); confirmDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SpamSummaryCard(vm: AppViewModel) {
    val p = LocalPalette.current
    val off = vm.protection == Protection.OFF
    if (!off && vm.blockedThisWeek == 0) return
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp).clip(RoundedCornerShape(18.dp))
            .background(if (off) p.warnBg else p.chip).clickable(role = Role.Button) { vm.push(Screen.Protection) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (off) p.warnText else p.chipText
        Icon(Icons.Outlined.Shield, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            if (off) "Spam protection is off" else "${vm.blockedThisWeek} spam text${if (vm.blockedThisWeek == 1) "" else "s"} blocked this week",
            color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
        )
        Text(if (off) "Turn on" else "Review", color = fg, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conv: ConversationUi,
    onCopyCode: (String) -> Unit,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onMute: () -> Unit,
    onRead: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val c = conv.c
    Box(Modifier.padding(horizontal = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(conv.title, c.key, conv.photo, c.isGroup)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        conv.title, color = p.text, fontSize = 16.sp,
                        fontWeight = if (c.unread) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (c.muted) Icon(Icons.Filled.NotificationsOff, contentDescription = "Muted", tint = p.sub, modifier = Modifier.padding(start = 6.dp).size(14.dp))
                    Text(
                        formatListTime(ctx, c.date), fontSize = 12.sp,
                        fontWeight = if (c.unread) FontWeight.Bold else FontWeight.Medium,
                        color = if (c.unread) p.accentText else p.sub,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                    Text(
                        c.snippet.ifBlank { "Multimedia message" },
                        color = if (c.unread) p.text else p.sub, fontSize = 14.sp,
                        fontWeight = if (c.unread) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (c.unread) {
                        Box(
                            Modifier.padding(start = 8.dp).defaultMinSize(minWidth = 20.dp).height(20.dp).clip(RoundedCornerShape(10.dp))
                                .background(p.accent).padding(horizontal = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (c.unreadCount > 0) c.unreadCount.toString() else "", color = p.onAccent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    if (c.pinned) Icon(Icons.Filled.PushPin, contentDescription = "Pinned", tint = p.sub, modifier = Modifier.padding(start = 8.dp).size(16.dp))
                }
                conv.otp?.let { code ->
                    Row(
                        Modifier.padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(p.chip)
                            .clickable(role = Role.Button, onClickLabel = "Copy code $code") { onCopyCode(code) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, tint = p.chipText, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Copy $code", color = p.chipText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
                    }
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(if (c.pinned) "Unpin" else "Pin") },
                leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                onClick = { menu = false; onPin() },
            )
            DropdownMenuItem(
                text = { Text(if (c.muted) "Unmute" else "Mute") },
                leadingIcon = { Icon(Icons.Filled.NotificationsOff, contentDescription = null) },
                onClick = { menu = false; onMute() },
            )
            if (c.unread) DropdownMenuItem(
                text = { Text("Mark as read") },
                leadingIcon = { Icon(Icons.Filled.DoneAll, contentDescription = null) },
                onClick = { menu = false; onRead() },
            )
            DropdownMenuItem(
                text = { Text("Delete") },
                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                onClick = { menu = false; onDelete() },
            )
        }
    }
}
