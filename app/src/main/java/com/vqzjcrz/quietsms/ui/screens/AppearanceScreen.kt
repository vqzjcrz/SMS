package com.vqzjcrz.quietsms.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vqzjcrz.quietsms.ui.AppViewModel
import com.vqzjcrz.quietsms.ui.theme.LocalPalette
import com.vqzjcrz.quietsms.ui.theme.Palette
import com.vqzjcrz.quietsms.ui.theme.Themes

@Composable
fun AppearanceScreen(vm: AppViewModel) {
    val p = LocalPalette.current
    Scaffold(containerColor = p.bg) { padding ->
        Column(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding()).verticalScroll(rememberScrollState())) {
            ScreenHeader("Appearance", { vm.pop() })
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(24.dp)).background(p.surface).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Ooh, which theme are you going with?", color = p.text, fontSize = 15.sp, lineHeight = 21.sp,
                    modifier = Modifier.widthIn(max = 240.dp).clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)).background(p.surface2).padding(horizontal = 14.dp, vertical = 10.dp),
                )
                Text(
                    "${p.name}, obviously", color = p.onAccent, fontSize = 15.sp,
                    modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).background(p.accent).padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            SectionLabel("Theme")
            Themes.all.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { t ->
                        ThemeCard(t, selected = !vm.followSystem && vm.themeId == t.id, modifier = Modifier.weight(1f)) { vm.setTheme(t.id) }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(10.dp))
            QCard {
                ToggleRow("Switch with system dark mode", "Daylight by day, Midnight at night", vm.followSystem, divider = false) { vm.setFollow(it) }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun ThemeCard(t: Palette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier
            .border(if (selected) 3.dp else 1.dp, if (selected) p.accent else p.surface2, RoundedCornerShape(22.dp))
            .padding(if (selected) 3.dp else 1.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(t.surface)
            .clickable(role = Role.RadioButton, onClickLabel = "Use ${t.name} theme", onClick = onClick),
    ) {
        Column(
            Modifier.fillMaxWidth().height(76.dp).background(t.bg).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.width(64.dp).height(18.dp).clip(RoundedCornerShape(9.dp, 9.dp, 9.dp, 3.dp)).background(t.inBubble.takeIf { it != t.bg && it != t.surface } ?: t.surface2))
            Box(Modifier.align(Alignment.End).width(80.dp).height(18.dp).clip(RoundedCornerShape(9.dp, 9.dp, 3.dp, 9.dp)).background(t.accent))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t.name, color = t.text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            if (selected) Icon(Icons.Filled.Check, contentDescription = "Selected", tint = t.accent, modifier = Modifier.size(18.dp))
        }
    }
}
