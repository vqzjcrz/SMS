package com.vqzjcrz.quietsms

import android.app.Application
import android.app.role.RoleManager
import com.vqzjcrz.quietsms.core.Bg
import com.vqzjcrz.quietsms.data.Prefs
import com.vqzjcrz.quietsms.data.SelfNumbers
import com.vqzjcrz.quietsms.data.QuietDb
import com.vqzjcrz.quietsms.notify.Notifier
import com.vqzjcrz.quietsms.spam.SpamFilter

class QuietApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        Bg.run {
            QuietDb.get(this)
            SpamFilter.purgeOld(this)
            val prefs = Prefs(this)
            if (isDefaultSmsApp() && System.currentTimeMillis() - prefs.lastSelfScan > 7L * 24 * 3600_000) {
                SelfNumbers.scanProvider(this)
            }
        }
    }

    fun isDefaultSmsApp(): Boolean =
        getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_SMS) == true
}
