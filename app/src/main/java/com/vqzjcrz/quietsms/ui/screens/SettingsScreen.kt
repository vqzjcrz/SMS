package com.vqzjcrz.quietsms.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vqzjcrz.quietsms.data.Contacts
import com.vqzjcrz.quietsms.spam.Protection
import com.vqzjcrz.quietsms.ui.AppViewModel
import com.vqzjcrz.quietsms.ui.Screen
import com.vqzjcrz.quietsms.ui.theme.LocalPalette
import com.vqzjcrz.quietsms.ui.theme.Ty
import com.vqzjcrz.quietsms.ui.theme.Themes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(vm: AppViewModel, snackbar: SnackbarHostState) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val prefs = vm.prefs
    var autoMms by remember { mutableStateOf(prefs.autoDownloadMms) }
    var hqMedia by remember { mutableStateOf(prefs.hqMedia) }
    var delivery by remember { mutableStateOf(prefs.deliveryReports) }
    var longMms by remember { mutableStateOf(prefs.longTextAsMmsSegments > 0) }
    var addNumber by remember { mutableStateOf(false) }
    var confirmRepair by remember { mutableStateOf(false) }
    var retentionPicker by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importBackup(uri) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri -> if (uri != null) vm.exportBackup(uri) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refresh() }

    Scaffold(containerColor = p.bg, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding) {
                item { ScreenHeader("Settings", { vm.pop() }) }

                item {
                    QCard(Modifier.padding(top = 8.dp)) {
                        NavRow("Appearance", value = if (vm.followSystem) "System" else Themes.byId(vm.themeId).name) { vm.push(Screen.Appearance) }
                        NavRow(
                            "Spam protection",
                            value = when (vm.protection) {
                                Protection.OFF -> "Off"
                                Protection.STANDARD -> "Standard"
                                Protection.STRICT -> "Strict"
                            },
                            divider = false,
                        ) { vm.push(Screen.Protection) }
                    }
                }

                item { SectionLabel("Messages") }
                item {
                    QCard {
                        ToggleRow("Auto-download MMS", "Fetch pictures and group texts as soon as they arrive", autoMms) { autoMms = it; prefs.autoDownloadMms = it }
                        ToggleRow(
                            "High-quality media (experimental)",
                            "Ask your carrier for full-size pictures and video instead of shrunken 3GP. Falls back automatically if your carrier refuses",
                            hqMedia,
                        ) { hqMedia = it; prefs.hqMedia = it }
                        ToggleRow("Delivery reports", "Show when a text reaches the other phone", delivery) { delivery = it; prefs.deliveryReports = it }
                        ToggleRow("Send long texts as MMS", "Texts longer than 3 SMS go out as one message", longMms) {
                            longMms = it; prefs.longTextAsMmsSegments = if (it) 3 else 0
                        }
                        NavRow(
                            "Keep caught spam",
                            value = if (vm.retentionDays > 0) "${vm.retentionDays} days" else "Forever",
                        ) { retentionPicker = true }
                        NavRow("Notifications", divider = false) {
                            ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }
                    }
                }

                item { SectionLabel("Your number") }
                item {
                    Text(
                        "QuietSMS leaves your own number out of group chats so a group never splits into two threads. It's read from your SIM or learned from your MMS history.",
                        style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    )
                }
                item {
                    QCard {
                        if (vm.selfNumbers.isEmpty()) {
                            Text("Not detected yet", style = Ty.body, color = p.sub, modifier = Modifier.padding(16.dp))
                        }
                        vm.selfNumbers.forEach { n ->
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(vm.norm.display(n), style = Ty.item.copy(fontWeight = FontWeight.Normal), color = p.text, modifier = Modifier.weight(1f))
                                RoundButton(Icons.Filled.Close, "Not my number", { vm.removeSelfNumber(n) })
                            }
                        }
                        NavRow("Add my number", divider = false) { addNumber = true }
                    }
                }
                item {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                        QTextButton("Scan MMS history", { vm.rescanSelf() })
                        val missing = listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS)
                            .filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                        if (missing.isNotEmpty()) {
                            QTextButton("Read from SIM", { permLauncher.launch(missing.toTypedArray()) })
                        }
                    }
                }

                val needContacts = !Contacts.hasPermission(ctx)
                val needNotif = Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                if (needContacts || needNotif) {
                    item { SectionLabel("Permissions") }
                    item {
                        QCard {
                            NavRow("Grant missing permissions", desc = "Contacts (names and spam allow-list) and notifications", divider = false) {
                                val perms = mutableListOf<String>()
                                if (needContacts) perms += Manifest.permission.READ_CONTACTS
                                if (needNotif) perms += Manifest.permission.POST_NOTIFICATIONS
                                permLauncher.launch(perms.toTypedArray())
                            }
                        }
                    }
                }

                item { SectionLabel("Backup & repair") }
                item {
                    QCard {
                        NavRow("Import messages", desc = "SMS Import/Export .zip, Fossify Messages .json, or a QuietSMS backup") {
                            importLauncher.launch(arrayOf("application/zip", "application/json", "application/octet-stream", "*/*"))
                        }
                        NavRow("Export messages", desc = "Zip with attachments, SMS Import/Export format") {
                            exportLauncher.launch("quietsms-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".zip")
                        }
                        NavRow(
                            "Repair split group chats",
                            desc = if (vm.splitCount > 0) "${vm.splitCount} chat(s) are split into duplicate threads" else "Nothing to repair",
                            divider = false,
                        ) { if (vm.splitCount > 0) confirmRepair = true }
                    }
                }

                item { SectionLabel("About") }
                item {
                    val version = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { "?" }
                    QCard {
                        NavRow("QuietSMS $version", desc = "No internet permission. Nothing leaves your phone.", divider = false) {
                            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
            vm.busy?.let { BusyOverlay(it) }
        }
    }

    if (addNumber) {
        var n by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addNumber = false },
            title = { Text("Your phone number") },
            text = {
                OutlinedTextField(n, { n = it }, label = { Text("Number") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            },
            confirmButton = { TextButton(enabled = n.count { it.isDigit() } >= 7, onClick = { vm.addSelfNumber(n); addNumber = false }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { addNumber = false }) { Text("Cancel") } },
        )
    }

    if (retentionPicker) {
        AlertDialog(
            onDismissRequest = { retentionPicker = false },
            title = { Text("Keep caught spam for") },
            text = {
                androidx.compose.foundation.layout.Column {
                    listOf(7 to "7 days", 30 to "30 days", 90 to "90 days", 0 to "Forever").forEach { (d, label) ->
                        TextButton(onClick = { vm.setRetention(d); retentionPicker = false }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                label + if (vm.retentionDays == d) "  ✓" else "",
                                color = if (vm.retentionDays == d) p.accentText else p.text,
                                fontWeight = if (vm.retentionDays == d) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { retentionPicker = false }) { Text("Close") } },
        )
    }

    if (confirmRepair) {
        AlertDialog(
            onDismissRequest = { confirmRepair = false },
            title = { Text("Repair split group chats?") },
            text = {
                Text(
                    "Messages from duplicate threads are moved into one thread per group, without your own number in the recipient list. " +
                        "This edits the shared message database, so other SMS apps will see the fixed threads too. Exporting a backup first is a good idea.",
                )
            },
            confirmButton = { TextButton(onClick = { confirmRepair = false; vm.repairThreads() }) { Text("Repair") } },
            dismissButton = { TextButton(onClick = { confirmRepair = false }) { Text("Cancel") } },
        )
    }
}
