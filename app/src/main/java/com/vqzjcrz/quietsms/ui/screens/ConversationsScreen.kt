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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vqzjcrz.quietsms.spam.Protection
import com.vqzjcrz.quietsms.ui.AppViewModel
import com.vqzjcrz.quietsms.ui.ConversationUi
import com.vqzjcrz.quietsms.ui.Screen
import com.vqzjcrz.quietsms.ui.theme.LocalPalette
import com.vqzjcrz.quietsms.ui.theme.Ty

@Composable
fun ConversationsScreen(vm: AppViewModel, snackbar: SnackbarHostState) {
    val p = LocalPalette.current
    var query by remember { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(0) } // 0 = People, 1 = Alerts
    var confirmDelete by remember { mutableStateOf<ConversationUi?>(null) }
    // People: pinned, then favorites, then contacts and groups, then everyone else.
    val peopleAll = vm.conversations.filterNot { it.automated }
    var drag by remember { mutableStateOf<DragState?>(null) }
    // Your own order first; newly pinned/favorited chats go on top until you move them.
    fun ordered(list: List<ConversationUi>, order: List<String>, favorites: Boolean): List<ConversationUi> {
        val d = drag
        if (d != null && d.favorites == favorites) {
            val byKey = list.associateBy { it.c.key }
            return d.keys.mapNotNull { byKey[it] } + list.filter { it.c.key !in d.keys }
        }
        val rank = order.withIndex().associate { it.value to it.index }
        return list.sortedWith(compareBy<ConversationUi> { rank[it.c.key] ?: -1 }.thenByDescending { it.c.date })
    }
    val pinned = ordered(peopleAll.filter { it.c.pinned }, vm.pinnedOrder, favorites = false)
    val favorites = ordered(peopleAll.filter { it.c.favorite && !it.c.pinned }, vm.favoritesOrder, favorites = true)
    val others = peopleAll.filter { !it.c.pinned && !it.c.favorite }
        .sortedWith(compareByDescending<ConversationUi> { it.hasContact || it.c.isGroup }.thenByDescending { it.c.date })
    val people = pinned + favorites + others
    val alerts = vm.conversations.filter { it.automated }
        .sortedWith(compareByDescending<ConversationUi> { it.c.pinned }.thenByDescending { it.c.date })
    val peopleUnread = people.count { it.c.unread }
    val alertsUnread = alerts.count { it.c.unread }

    Scaffold(
        containerColor = p.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            Row(
                Modifier.navigationBarsPadding().height(56.dp).shadow(4.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp))
                    .background(p.accentContainer).clickable(role = Role.Button) { vm.push(Screen.NewMessage()) }
                    .padding(start = 16.dp, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = null, tint = p.onAccentContainer, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Text("New chat", style = Ty.button.copy(fontSize = Ty.body.fontSize, fontWeight = FontWeight.SemiBold), color = p.onAccentContainer)
            }
        },
    ) { padding ->
        val list = (if (query.isBlank()) (if (tab == 0) people else alerts) else people + alerts).let { l ->
            if (query.isBlank()) l else {
                val q = query.trim().lowercase()
                l.filter { c -> c.title.lowercase().contains(q) || c.c.snippet.lowercase().contains(q) || c.c.participants.any { it.contains(q) } }
            }
        }
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                item("header") {
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 16.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Messages", style = Ty.display, color = p.text, modifier = Modifier.weight(1f))
                        RoundButton(Icons.Outlined.Shield, "Spam protection", { vm.push(Screen.Protection) }, badge = vm.spamUnseen > 0)
                        RoundButton(Icons.Outlined.Settings, "Settings", { vm.push(Screen.Settings) })
                    }
                }
                item("search") {
                    PillField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "Search",
                        leading = Icons.Outlined.Search,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                        trailing = if (query.isNotEmpty()) {
                            { RoundButton(Icons.Filled.Close, "Clear search", { query = "" }, size = 40.dp) }
                        } else null,
                    )
                }
                item("tabs") {
                    Spacer(Modifier.height(8.dp))
                    UnderlineTabs(listOf("People" to peopleUnread, "Alerts" to alertsUnread), tab) { tab = it }
                    Spacer(Modifier.height(4.dp))
                }
                if (query.isBlank() && tab == 0) {
                    item("spam-row") { SpamNotice(vm) }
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
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(28.dp), color = p.accent, strokeWidth = 2.5.dp)
                        }
                    }
                } else if (list.isEmpty()) {
                    item("empty") {
                        Text(
                            when {
                                query.isNotBlank() -> "No matches"
                                tab == 1 -> "Codes and alerts from short numbers and services show up here."
                                else -> "No conversations yet"
                            },
                            style = Ty.bodySmall, color = p.sub,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
                        )
                    }
                }
                val sectioned = query.isBlank() && tab == 0 && (pinned.isNotEmpty() || favorites.isNotEmpty())
                val sections = if (sectioned) {
                    listOf("Pinned" to pinned, "Favorites" to favorites, "Conversations" to others).filter { it.second.isNotEmpty() }
                } else {
                    listOf("" to list)
                }
                sections.forEach { (header, convs) ->
                    if (header.isNotEmpty()) {
                        item("header-$header") { SectionLabel(header) }
                    }
                    val reorderable = header == "Pinned" || header == "Favorites"
                    val isFav = header == "Favorites"
                    items(convs, key = { it.c.key }) { conv ->
                        val dragging = drag?.key == conv.c.key
                        val reorder = if (!reorderable) null else Reorder(
                            dragging = dragging,
                            offset = if (dragging) drag?.offset ?: 0f else 0f,
                            onStart = { drag = DragState(isFav, convs.map { it.c.key }, conv.c.key, 0f, false) },
                            onDrag = { dy, rowPx ->
                                drag = drag?.let { d -> step(d, dy, rowPx) }
                            },
                            onEnd = { openMenu ->
                                val d = drag
                                drag = null
                                if (d != null && d.moved) vm.saveOrder(d.favorites, d.keys)
                                d != null && !d.moved && openMenu
                            },
                        )
                        Box(if (dragging) Modifier.zIndex(1f) else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                            ConversationItem(vm, conv, reorder) { confirmDelete = conv }
                        }
                    }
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

/** Live state of a press-and-drag reorder in the Pinned or Favorites section. */
private data class DragState(val favorites: Boolean, val keys: List<String>, val key: String, val offset: Float, val moved: Boolean)

/** Move the dragged row; swap with a neighbour once it's dragged past half a row. */
private fun step(d: DragState, dy: Float, rowPx: Float): DragState {
    var offset = d.offset + dy
    val keys = d.keys.toMutableList()
    var i = keys.indexOf(d.key)
    while (offset > rowPx / 2 && i < keys.lastIndex) {
        java.util.Collections.swap(keys, i, i + 1); i++; offset -= rowPx
    }
    while (offset < -rowPx / 2 && i > 0) {
        java.util.Collections.swap(keys, i, i - 1); i--; offset += rowPx
    }
    return d.copy(keys = keys, offset = offset, moved = d.moved || kotlin.math.abs(d.offset + dy) > 12f || keys != d.keys)
}

private class Reorder(
    val dragging: Boolean,
    val offset: Float,
    val onStart: () -> Unit,
    val onDrag: (dy: Float, rowPx: Float) -> Unit,
    /** Returns true when the press didn't move, so the row should open its menu instead. */
    val onEnd: (openMenu: Boolean) -> Boolean,
)

@Composable
private fun ConversationItem(vm: AppViewModel, conv: ConversationUi, reorder: Reorder?, onDelete: () -> Unit) {
    ConversationRow(
        conv,
        reorder = reorder,
        onCopyCode = { vm.copyCode(it) },
        onClick = { vm.push(Screen.Thread(conv.c.key, conv.c.participants)) },
        onPin = { vm.togglePin(conv.c.key) },
        onFavorite = if (conv.automated) null else ({ vm.toggleFavorite(conv.c.key) }),
        onMute = { vm.toggleMute(conv.c.key) },
        onRead = { vm.markRead(conv.c) },
        onDelete = onDelete,
    )
}

/** One quiet line about spam protection, only when there's something to say. */
@Composable
private fun SpamNotice(vm: AppViewModel) {
    val p = LocalPalette.current
    val off = vm.protection == Protection.OFF
    if (!off && vm.blockedThisWeek == 0) return
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { vm.push(Screen.Protection) }
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
            Icon(
                if (off) Icons.Outlined.Shield else Icons.Outlined.GppGood, contentDescription = null,
                tint = if (off) p.warnText else p.sub, modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Text(
            if (off) "Spam protection is off" else "${vm.blockedThisWeek} spam text${if (vm.blockedThisWeek == 1) "" else "s"} blocked this week",
            style = Ty.bodySmall, color = if (off) p.warnText else p.sub, modifier = Modifier.weight(1f),
        )
        Text(if (off) "Turn on" else "Review", style = Ty.button, color = p.accentText)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conv: ConversationUi,
    reorder: Reorder?,
    onCopyCode: (String) -> Unit,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onFavorite: (() -> Unit)?,
    onMute: () -> Unit,
    onRead: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val c = conv.c
    val haptics = LocalHapticFeedback.current
    var rowPx by remember { mutableStateOf(1f) }
    val current by rememberUpdatedState(reorder)
    val gestures = if (reorder == null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = { menu = true })
    } else {
        // Hold to pick the chat up and drag it; hold and let go without moving to open the menu.
        Modifier
            .pointerInput(c.key) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        current?.onStart?.invoke()
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        current?.onDrag?.invoke(amount.y, rowPx)
                    },
                    onDragEnd = { if (current?.onEnd?.invoke(true) == true) menu = true },
                    onDragCancel = { current?.onEnd?.invoke(false) },
                )
            }
            .clickable(onClick = onClick)
    }
    Box(
        Modifier
            .onSizeChanged { rowPx = it.height.toFloat().coerceAtLeast(1f) }
            .graphicsLayer { translationY = reorder?.offset ?: 0f }
            .then(if (reorder?.dragging == true) Modifier.shadow(8.dp).background(p.surface) else Modifier),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp)
                .then(gestures)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Avatar(conv.title, c.key, conv.photo, c.isGroup)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        conv.title, style = if (c.unread) Ty.headline else Ty.item, color = p.text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (c.muted) Icon(Icons.Filled.NotificationsOff, contentDescription = "Muted", tint = p.sub, modifier = Modifier.padding(start = 8.dp).size(16.dp))
                    if (c.pinned) Icon(Icons.Filled.PushPin, contentDescription = "Pinned", tint = p.sub, modifier = Modifier.padding(start = 8.dp).size(16.dp))
                    else if (c.favorite) Icon(Icons.Filled.Star, contentDescription = "Favorite", tint = p.sub, modifier = Modifier.padding(start = 8.dp).size(16.dp))
                    Text(
                        formatListTime(ctx, c.date),
                        style = if (c.unread) Ty.caption.copy(fontWeight = FontWeight.SemiBold) else Ty.caption,
                        color = if (c.unread) p.accentText else p.sub,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Text(
                        c.snippet.ifBlank { "Multimedia message" }, style = Ty.bodySmall,
                        color = if (c.unread) p.text else p.sub,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    if (c.unread) {
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.size(10.dp).clip(CircleShape).background(p.accent))
                    }
                }
                conv.otp?.let { code ->
                    Row(
                        Modifier.padding(top = 8.dp).height(32.dp).clip(RoundedCornerShape(8.dp)).background(p.accentContainer)
                            .clickable(role = Role.Button, onClickLabel = "Copy code $code") { onCopyCode(code) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, tint = p.onAccentContainer, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Copy $code", style = Ty.label, color = p.onAccentContainer)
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
            if (onFavorite != null) DropdownMenuItem(
                text = { Text(if (c.favorite) "Remove from favorites" else "Add to favorites") },
                leadingIcon = { Icon(if (c.favorite) Icons.Outlined.StarBorder else Icons.Filled.Star, contentDescription = null) },
                onClick = { menu = false; onFavorite() },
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
