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
import androidx.compose.foundation.shape.CircleShape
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
import com.vqzjcrz.quietsms.ui.theme.Ty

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
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(p.accent), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.GppGood, contentDescription = null, tint = p.onAccent, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(24.dp))
        Text("QuietSMS", style = Ty.display.copy(fontSize = 34.sp, lineHeight = 40.sp), color = p.text)
        Spacer(Modifier.height(6.dp))
        Text("Texting without the spam.", style = Ty.body.copy(fontSize = 17.sp, lineHeight = 24.sp), color = p.sub)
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
            style = Ty.bodySmall, color = p.sub,
        )
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    val p = LocalPalette.current
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(p.accentContainer), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = p.onAccentContainer, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.fillMaxWidth()) {
            Text(title, style = Ty.headline, color = p.text)
            Text(body, style = Ty.bodySmall, color = p.sub, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
