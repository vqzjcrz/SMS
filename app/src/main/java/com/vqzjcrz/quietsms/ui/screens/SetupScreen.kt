package com.vqzjcrz.quietsms.ui.screens

import android.Manifest
import android.app.role.RoleManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.GppGood
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vqzjcrz.quietsms.ui.AppViewModel
import com.vqzjcrz.quietsms.ui.theme.LocalPalette

@Composable
fun SetupScreen(vm: AppViewModel) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.checkDefault() }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.checkDefault()
        val perms = mutableListOf(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        permissions.launch(perms.toTypedArray())
    }

    Column(
        Modifier.fillMaxSize().background(p.bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(p.accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.GppGood, contentDescription = null, tint = p.onAccent, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(24.dp))
        Text("QuietSMS", color = p.text, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp)
        Spacer(Modifier.height(6.dp))
        Text("Texting without the spam.", color = p.sub, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(32.dp))
        Feature(Icons.Outlined.GppGood, "Spam blocked by default", "Scam texts, links from strangers and email spam go to Spam quietly. People you know always get through.")
        Feature(Icons.Filled.Group, "Group chats that stay together", "Chats are matched by who's in them, so groups don't split into duplicates.")
        Feature(Icons.Filled.Lock, "Nothing leaves your phone", "No internet permission. MMS goes through your carrier like any texting app.")
        Spacer(Modifier.height(32.dp))
        PrimaryButton(
            "Set as default SMS app",
            {
                val rm = ctx.getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS)) role.launch(rm.createRequestRoleIntent(RoleManager.ROLE_SMS))
            },
            Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Android only lets the default SMS app send and receive texts. You can switch back any time; your messages stay on your phone.",
            color = p.sub, fontSize = 13.sp, lineHeight = 18.sp,
        )
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    val p = LocalPalette.current
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(p.chip), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = p.chipText, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.fillMaxWidth()) {
            Text(title, color = p.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Text(body, color = p.sub, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
