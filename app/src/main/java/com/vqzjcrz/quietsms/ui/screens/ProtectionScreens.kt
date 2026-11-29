package com.vqzjcrz.quietsms.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vqzjcrz.quietsms.data.Contacts
import com.vqzjcrz.quietsms.data.SpamItem
import com.vqzjcrz.quietsms.spam.Protection
import com.vqzjcrz.quietsms.ui.AppViewModel
import com.vqzjcrz.quietsms.ui.ListKind
import com.vqzjcrz.quietsms.ui.Screen
import com.vqzjcrz.quietsms.ui.theme.LocalPalette
import com.vqzjcrz.quietsms.ui.theme.Manrope

private data class Level(val level: Protection, val name: String, val desc: String, val recommended: Boolean = false)

private val LEVELS = listOf(
    Level(Protection.OFF, "Off", "Every text goes straight to your inbox."),
    Level(
        Protection.STANDARD, "Standard",
        "Blocks scam patterns (tolls, packages, prizes, fake jobs, bank phishing, loans, crypto), links from strangers and email-to-text spam. People you know always get through.",
        recommended = true,
    ),
    Level(Protection.STRICT, "Strict", "Only contacts, people you've texted and verification codes reach your inbox. Everything else waits in Spam."),
)

@Composable
fun ProtectionScreen(vm: AppViewModel, snackbar: SnackbarHostState) {
    val p = LocalPalette.current
    LaunchedEffect(Unit) { vm.loadSpam() }
    Scaffold(containerColor = p.bg, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { ScreenHeader("Spam protection", { vm.pop() }) }
            item { Hero(vm) }
            item { SectionLabel("Protection level") }
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LEVELS.forEach { l -> LevelCard(l, vm.protection == l.level) { vm.setProtectionLevel(l.level) } }
                }
            }
            item {
                Spacer(Modifier.height(18.dp))
                QCard {
                    ToggleRow("Always allow verification codes", "Banks, logins and deliveries from short codes", vm.allowCodes) { vm.setAllowCodesOn(it) }
                    ToggleRow("Block silently", "No notification when something is caught", vm.silentBlocking, divider = false) { vm.setSilent(it) }
                }
            }
            item {
                Spacer(Modifier.height(12.dp))
                QCard {
                    NavRow("Blocked numbers", value = vm.blockedNumbers.size.toString()) { vm.push(Screen.SpamList(ListKind.BLOCKED_NUMBERS)) }
                    NavRow("Blocked words", value = vm.blockedWords.size.toString()) { vm.push(Screen.SpamList(ListKind.BLOCKED_WORDS)) }
                    NavRow("Always allow", value = vm.allowedNumbers.size.toString(), divider = false) { vm.push(Screen.SpamList(ListKind.ALLOWED_NUMBERS)) }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(end = 24.dp), verticalAlignment = Alignment.Bottom) {
                    SectionLabel("Recently blocked", Modifier.weight(1f))
                    if (vm.spamItems.isNotEmpty()) {
                        Text(
                            "See all ${vm.spamItems.size}", color = p.accentText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(bottom = 10.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { vm.push(Screen.Blocked) }.padding(4.dp),
                        )
                    }
                }
            }
            if (vm.spamItems.isEmpty()) {
                item {
                    Text(
                        "Nothing caught yet. Blocked texts land here quietly.",
                        color = p.sub, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            }
            items(vm.spamItems.take(3), key = { it.id }) { s -> CaughtCard(vm, s) }
        }
    }
}

@Composable
private fun Hero(vm: AppViewModel) {
    val p = LocalPalette.current
    val on = vm.protection != Protection.OFF
    val bg = if (on) p.accent else p.surface
    val fg = if (on) p.onAccent else p.text
    val total = vm.spamItems.size
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(26.dp)).background(bg).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(if (on) Color.White.copy(alpha = 0.18f) else p.surface2),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (on) Icons.Outlined.GppGood else Icons.Outlined.Shield, contentDescription = null, tint = fg, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(
                when (vm.protection) {
                    Protection.OFF -> "Protection is off"
                    Protection.STANDARD -> "You're protected"
                    Protection.STRICT -> "Strict protection"
                },
                color = fg, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold,
            )
            Text(
                when (vm.protection) {
                    Protection.OFF -> "Spam texts will land in your inbox with everything else."
                    Protection.STANDARD -> "Standard · ${vm.blockedThisWeek} blocked this week, $total kept in Spam"
                    Protection.STRICT -> "Only people you know get through · $total in Spam"
                },
                color = fg.copy(alpha = 0.9f), fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun LevelCard(l: Level, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(if (selected) p.surface else Color.Transparent)
            .border(if (selected) 2.dp else 1.dp, if (selected) p.accent else p.surface2, RoundedCornerShape(20.dp))
            .clickable(role = Role.RadioButton, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 1.dp).size(22.dp).clip(CircleShape).border(2.dp, if (selected) p.accent else p.sub, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(p.accent))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(l.name, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                if (l.recommended) {
                    Spacer(Modifier.width(8.dp))
                    Tag("Recommended")
                }
            }
            Text(l.desc, color = p.sub, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun CaughtCard(vm: AppViewModel, s: SpamItem) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val name = remember(s.address) { Contacts.lookup(ctx, s.address)?.name }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(p.surface)
            .clickable { expanded = !expanded }.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                name ?: vm.norm.display(s.address).ifBlank { "Unknown sender" },
                color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Tag(s.reason, warn = true)
        }
        Text(
            s.body.ifBlank { if (s.attachments > 0) "${s.attachments} attachment(s)" else "(empty)" },
            color = p.sub, fontSize = 14.sp, lineHeight = 20.sp,
            maxLines = if (expanded) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Not spam", color = p.accentText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { vm.restoreSpam(s, allowSender = true) }.padding(vertical = 10.dp, horizontal = 2.dp),
            )
            Spacer(Modifier.width(18.dp))
            Text(
                "Delete", color = p.sub, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { vm.deleteSpam(s) }.padding(vertical = 10.dp, horizontal = 2.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(formatListTime(ctx, s.date), color = p.sub, fontSize = 12.sp)
        }
    }
}

@Composable
fun BlockedScreen(vm: AppViewModel, snackbar: SnackbarHostState) {
    val p = LocalPalette.current
    var confirmAll by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.loadSpam() }
    Scaffold(containerColor = p.bg, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                ScreenHeader("Spam", { vm.pop() }) {
                    if (vm.spamItems.isNotEmpty()) RoundButton(Icons.Filled.Delete, "Delete all", { confirmAll = true }, filled = false)
                }
            }
            item {
                Text(
                    if (vm.retentionDays > 0) "Caught texts are deleted after ${vm.retentionDays} days." else "Caught texts are kept until you delete them.",
                    color = p.sub, fontSize = 13.sp, modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                )
            }
            if (vm.spamItems.isEmpty()) {
                item { Text("Nothing here", color = p.sub, fontSize = 15.sp, modifier = Modifier.padding(24.dp)) }
            }
            items(vm.spamItems, key = { it.id }) { s -> CaughtCard(vm, s) }
        }
    }
    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text("Delete all spam?") },
            text = { Text("${vm.spamItems.size} caught texts will be permanently deleted.") },
            confirmButton = { TextButton(onClick = { confirmAll = false; vm.deleteAllSpam() }) { Text("Delete all") } },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun SpamListScreen(vm: AppViewModel, kind: ListKind) {
    val p = LocalPalette.current
    var input by remember { mutableStateOf("") }
    val values = vm.listFor(kind)
    val isNumber = kind != ListKind.BLOCKED_WORDS
    fun add() {
        if (input.isBlank()) return
        vm.addToList(kind, input)
        input = ""
    }
    Scaffold(containerColor = p.bg) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { ScreenHeader(kind.title, { vm.pop() }) }
            item {
                Text(kind.empty, color = p.sub, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp))
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(52.dp).clip(RoundedCornerShape(26.dp)).background(p.surface2)
                        .padding(start = 18.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        if (input.isEmpty()) Text(kind.hint, color = p.sub, fontSize = 15.sp)
                        BasicTextField(
                            value = input,
                            onValueChange = { input = it },
                            singleLine = true,
                            textStyle = TextStyle(color = p.text, fontSize = 15.sp, fontFamily = Manrope),
                            cursorBrush = SolidColor(p.accent),
                            keyboardOptions = KeyboardOptions(keyboardType = if (isNumber) KeyboardType.Phone else KeyboardType.Text, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { add() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(if (input.isNotBlank()) p.accent else p.off)
                            .clickable(enabled = input.isNotBlank(), role = Role.Button, onClickLabel = "Add") { add() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add", tint = if (input.isNotBlank()) p.onAccent else p.sub)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (values.isEmpty()) {
                item { Text("Nothing added yet", color = p.sub, fontSize = 15.sp, modifier = Modifier.padding(24.dp)) }
            }
            items(values, key = { it }) { v ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(p.surface)
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        val ctx = LocalContext.current
                        val name = if (isNumber) remember(v) { Contacts.lookup(ctx, v)?.name } else null
                        Text(name ?: if (isNumber) vm.norm.display(v) else v, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        if (name != null) Text(vm.norm.display(v), color = p.sub, fontSize = 13.sp)
                    }
                    RoundButton(Icons.Filled.Close, "Remove", { vm.removeFromList(kind, v) }, filled = false)
                }
            }
        }
    }
}
