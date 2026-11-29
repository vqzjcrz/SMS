package com.vqzjcrz.quietsms.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.vqzjcrz.quietsms.notify.Notifier
import com.vqzjcrz.quietsms.send.HeadlessSmsSendService
import com.vqzjcrz.quietsms.ui.screens.ConversationsScreen
import com.vqzjcrz.quietsms.ui.screens.NewMessageScreen
import com.vqzjcrz.quietsms.ui.screens.AppearanceScreen
import com.vqzjcrz.quietsms.ui.screens.BlockedScreen
import com.vqzjcrz.quietsms.ui.screens.ProtectionScreen
import com.vqzjcrz.quietsms.ui.screens.SpamListScreen
import com.vqzjcrz.quietsms.ui.screens.SettingsScreen
import com.vqzjcrz.quietsms.ui.screens.SetupScreen
import com.vqzjcrz.quietsms.ui.screens.ThreadScreen
import com.vqzjcrz.quietsms.ui.theme.QuietTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            QuietTheme(vm.themeId, vm.followSystem) {
                val snackbar = remember { SnackbarHostState() }
                LaunchedEffect(Unit) { vm.events.collect { snackbar.showSnackbar(it) } }
                if (!vm.isDefault) {
                    SetupScreen(vm)
                } else {
                    BackHandler(enabled = vm.stack.size > 1) { vm.pop() }
                    when (val s = vm.current) {
                        Screen.Conversations -> ConversationsScreen(vm, snackbar)
                        is Screen.Thread -> ThreadScreen(vm, s, snackbar)
                        is Screen.NewMessage -> NewMessageScreen(vm, s)
                        Screen.Protection -> ProtectionScreen(vm, snackbar)
                        Screen.Blocked -> BlockedScreen(vm, snackbar)
                        is Screen.SpamList -> SpamListScreen(vm, s.kind)
                        Screen.Appearance -> AppearanceScreen(vm)
                        Screen.Settings -> SettingsScreen(vm, snackbar)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        vm.onAppVisible(true)
    }

    override fun onStop() {
        super.onStop()
        vm.onAppVisible(false)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Notifier.ACTION_OPEN -> {
                val key = intent.getStringExtra(Notifier.EXTRA_KEY) ?: return
                val participants = intent.getStringArrayListExtra(Notifier.EXTRA_PARTICIPANTS)?.toList().orEmpty()
                if (participants.isEmpty()) return
                val top = vm.current
                if (top is Screen.Thread && top.key == key) return
                vm.push(Screen.Thread(key, participants))
            }
            Notifier.ACTION_OPEN_SPAM -> vm.push(Screen.Blocked)
            Intent.ACTION_SENDTO, Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                if (data.scheme !in setOf("sms", "smsto", "mms", "mmsto")) return
                val recipients = HeadlessSmsSendService.recipientsFrom(data)
                val body = intent.getStringExtra("sms_body") ?: intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: data.getQueryParameterSafe("body") ?: ""
                if (recipients.isEmpty()) vm.push(Screen.NewMessage(body)) else vm.openWith(recipients, body)
            }
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: ""
                val streams = streamsOf(intent)
                val data = intent.data
                if (data != null && data.scheme in setOf("sms", "smsto", "mms", "mmsto")) {
                    vm.openWith(HeadlessSmsSendService.recipientsFrom(data), text, streams)
                } else {
                    vm.push(Screen.NewMessage(text, streams))
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun streamsOf(intent: Intent): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM),
        )
        Intent.ACTION_SEND_MULTIPLE -> (
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
            )?.toList().orEmpty()
        else -> emptyList()
    }

    private fun Uri.getQueryParameterSafe(name: String): String? = try {
        if (isHierarchical) getQueryParameter(name) else Uri.parse("x://h/?" + (schemeSpecificPart.substringAfter('?', ""))).getQueryParameter(name)
    } catch (e: Exception) {
        null
    }
}
