package com.vqzjcrz.quietsms.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vqzjcrz.quietsms.core.Addresses
import com.vqzjcrz.quietsms.data.ContactPick
import com.vqzjcrz.quietsms.data.Contacts
import com.vqzjcrz.quietsms.ui.AppViewModel
import com.vqzjcrz.quietsms.ui.Screen
import com.vqzjcrz.quietsms.ui.theme.LocalPalette
import com.vqzjcrz.quietsms.ui.theme.Manrope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewMessageScreen(vm: AppViewModel, screen: Screen.NewMessage) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val recipients = remember { mutableStateListOf<Pair<String, String>>() } // number to label
    var input by remember { mutableStateOf("") }
    val suggestions by produceState(initialValue = emptyList<ContactPick>(), input) {
        delay(120)
        value = withContext(Dispatchers.IO) { Contacts.search(ctx, input.trim()) }
    }
    val canAddRaw = Addresses.isPhoneLike(input.trim()) || Addresses.isEmail(input.trim())

    fun addRaw() {
        val v = input.trim()
        if (Addresses.isPhoneLike(v) || Addresses.isEmail(v)) {
            recipients += v to vm.norm.display(v)
            input = ""
        }
    }

    Scaffold(
        containerColor = p.bg,
        bottomBar = {
            if (recipients.isNotEmpty()) {
                PrimaryButton(
                    if (recipients.size > 1) "Start group · ${recipients.size} people" else "Start conversation",
                    { vm.openWith(recipients.map { it.first }, screen.draft, screen.attachments, replace = true) },
                    Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp),
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            ScreenHeader("New chat", { vm.pop() })
            if (recipients.isNotEmpty()) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    recipients.forEach { r ->
                        Row(
                            Modifier.clip(RoundedCornerShape(18.dp)).background(p.chip)
                                .clickable(role = Role.Button, onClickLabel = "Remove ${r.second}") { recipients.remove(r) }
                                .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(r.second, color = p.chipText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Filled.Close, contentDescription = null, tint = p.chipText, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(16.dp).height(52.dp).clip(RoundedCornerShape(26.dp)).background(p.surface2)
                    .padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("To", color = p.sub, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (input.isEmpty()) Text("Name or number", color = p.sub, fontSize = 15.sp)
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        singleLine = true,
                        textStyle = TextStyle(color = p.text, fontSize = 15.sp, fontFamily = Manrope),
                        cursorBrush = SolidColor(p.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addRaw() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (canAddRaw) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(p.accent).clickable(role = Role.Button, onClickLabel = "Add") { addRaw() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Add, contentDescription = "Add", tint = p.onAccent) }
                }
            }
            if (!Contacts.hasPermission(ctx)) {
                Text(
                    "Allow contacts access in Settings to search by name.",
                    color = p.sub, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(suggestions, key = { it.name + it.number }) { c ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(18.dp)).clickable {
                            if (recipients.none { Addresses.looseEquals(vm.norm.normalize(it.first), vm.norm.normalize(c.number)) }) {
                                recipients += c.number to c.name
                            }
                            input = ""
                        }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(c.name, c.number, null, false, 44.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(c.name, color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("${c.label} · ${vm.norm.display(c.number)}", color = p.sub, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}
