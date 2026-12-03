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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.outlined.Delete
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
import com.vqzjcrz.quietsms.ui.theme.Ty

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
                QCard {
                    LEVELS.forEachIndexed { i, l -> LevelRow(l, vm.protection == l.level, divider = i < LEVELS.lastIndex) { vm.setProtectionLevel(l.level) } }
                }
            }
            item {
                Spacer(Modifier.height(16.dp))
                QCard {
                    ToggleRow("Allow verification codes", "Short codes from banks, logins and deliveries", vm.allowCodes) { vm.setAllowCodesOn(it) }
                    ToggleRow("Block silently", "No notification for blocked texts", vm.silentBlocking, divider = false) { vm.setSilent(it) }
                }
            }
            item {
                Spacer(Modifier.height(16.dp))
                QCard {
                    NavRow("Blocked numbers", value = vm.blockedNumbers.size.toString()) { vm.push(Screen.SpamList(ListKind.BLOCKED_NUMBERS)) }
                    NavRow("Blocked words", value = vm.blockedWords.size.toString()) { vm.push(Screen.SpamList(ListKind.BLOCKED_WORDS)) }
                    NavRow("Always allow", value = vm.allowedNumbers.size.toString(), divider = false) { vm.push(Screen.SpamList(ListKind.ALLOWED_NUMBERS)) }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.Bottom) {
                    SectionLabel("Recently blocked", Modifier.weight(1f))
                    if (vm.spamItems.isNotEmpty()) {
                        Box(Modifier.padding(bottom = 2.dp)) { QTextButton("See all ${vm.spamItems.size}", { vm.push(Screen.Blocked) }) }
                    }
                }
            }
            item {
                if (vm.spamItems.isEmpty()) {
                    Text(
                        "Nothing caught yet. Blocked texts land here quietly.",
                        style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(horizontal = 16.dp),
                    )
                } else {
                    QCard {
                        val shown = vm.spamItems.take(3)
                        shown.forEachIndexed { i, s -> CaughtRow(vm, s, divider = i < shown.lastIndex) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hero(vm: AppViewModel) {
    val p = LocalPalette.current
    val on = vm.protection != Protection.OFF
    val total = vm.spamItems.size
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp)).background(p.surface2).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (on) p.accentContainer else p.warnBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (on) Icons.Outlined.GppGood else Icons.Outlined.Shield, contentDescription = null,
                tint = if (on) p.onAccentContainer else p.warnText, modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(
                when (vm.protection) {
                    Protection.OFF -> "Protection is off"
                    Protection.STANDARD -> "Protection is on"
                    Protection.STRICT -> "Strict protection"
                },
                style = Ty.headline, color = p.text,
            )
            Text(
                when (vm.protection) {
                    Protection.OFF -> "Spam will reach your inbox"
                    Protection.STANDARD -> "Standard · ${vm.blockedThisWeek} blocked this week" + if (total > 0) ", $total in Spam" else ""
                    Protection.STRICT -> "Only people you know get through"
                },
                style = Ty.bodySmall, color = p.sub,
            )
        }
    }
}

@Composable
private fun LevelRow(l: Level, selected: Boolean, divider: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.RadioButton, onClick = onClick).padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(Modifier.padding(top = 1.dp)) { QRadio(selected) }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(if (l.recommended) "${l.name} (recommended)" else l.name, style = Ty.item, color = p.text)
                Text(l.desc, style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (divider) Divider()
    }
}

@Composable
internal fun CaughtRow(vm: AppViewModel, s: SpamItem, divider: Boolean) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val name = remember(s.address) { Contacts.lookup(ctx, s.address)?.name }
    Column {
        Column(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name ?: vm.norm.display(s.address).ifBlank { "Unknown sender" },
                    style = Ty.body.copy(fontWeight = FontWeight.Medium), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(formatListTime(ctx, s.date), style = Ty.caption, color = p.sub, modifier = Modifier.padding(start = 8.dp))
            }
            Text(
                s.body.ifBlank { if (s.attachments > 0) "${s.attachments} attachment(s)" else "(empty)" },
                style = Ty.bodySmall, color = p.sub,
                maxLines = if (expanded) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                Tag(s.reason, warn = true)
                Spacer(Modifier.weight(1f))
                QTextButton("Delete", { vm.deleteSpam(s) }, color = p.sub)
                Spacer(Modifier.width(4.dp))
                QOutlinedButton("Not spam") { vm.restoreSpam(s, allowSender = true) }
            }
        }
        if (divider) Divider()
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
                    if (vm.spamItems.isNotEmpty()) RoundButton(Icons.Outlined.Delete, "Delete all", { confirmAll = true })
                }
            }
            item {
                Text(
                    if (vm.retentionDays > 0) "Caught texts are deleted after ${vm.retentionDays} days." else "Caught texts are kept until you delete them.",
                    style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                )
            }
            item {
                if (vm.spamItems.isEmpty()) {
                    Text("Nothing here", style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(16.dp))
                } else {
                    QCard {
                        vm.spamItems.forEachIndexed { i, s -> CaughtRow(vm, s, divider = i < vm.spamItems.lastIndex) }
                    }
                }
            }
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
                Text(kind.empty, style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
            }
            item {
                PillField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = kind.hint,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = if (isNumber) KeyboardType.Phone else KeyboardType.Text, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    trailing = {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(if (input.isNotBlank()) p.accent else p.surface2)
                                .clickable(enabled = input.isNotBlank(), role = Role.Button, onClickLabel = "Add") { add() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add", tint = if (input.isNotBlank()) p.onAccent else p.sub)
                        }
                    },
                )
                Spacer(Modifier.height(16.dp))
            }
            item {
                if (values.isEmpty()) {
                    Text("Nothing added yet", style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(16.dp))
                } else {
                    val ctx = LocalContext.current
                    QCard {
                        values.forEachIndexed { i, v ->
                            val name = if (isNumber) Contacts.lookup(ctx, v)?.name else null
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                    Text(name ?: if (isNumber) vm.norm.display(v) else v, style = Ty.item.copy(fontWeight = FontWeight.Normal), color = p.text)
                                    if (name != null) Text(vm.norm.display(v), style = Ty.bodySmall, color = p.sub)
                                }
                                RoundButton(Icons.Filled.Close, "Remove", { vm.removeFromList(kind, v) })
                            }
                            if (i < values.lastIndex) Divider()
                        }
                    }
                }
            }
        }
    }
}
