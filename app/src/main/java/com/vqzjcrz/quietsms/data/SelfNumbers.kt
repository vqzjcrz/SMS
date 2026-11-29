package com.vqzjcrz.quietsms.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.vqzjcrz.quietsms.core.Addresses
import com.vqzjcrz.quietsms.mms.pdu.Mms

/**
 * Figures out which numbers belong to the user. Getting this right is what
 * stops group MMS from splitting: if our own number stays in a group's
 * participant list, the same group shows up as two different threads.
 *
 * Sources, in order: numbers the user entered, the SIM/subscription,
 * and numbers learned from MMS headers (the single "To" of a 1:1 MMS is us).
 */
object SelfNumbers {

    fun all(context: Context): List<String> {
        val prefs = Prefs(context)
        val rejected = prefs.rejectedSelfNumbers
        val out = LinkedHashSet<String>()
        out += prefs.userSelfNumbers
        out += fromSystem(context)
        out += prefs.learnedSelfNumbers
        return out.filter { it.isNotBlank() && it !in rejected }
    }

    @SuppressLint("MissingPermission", "HardwareIds")
    fun fromSystem(context: Context): List<String> {
        val out = ArrayList<String>()
        val hasState = context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val hasNumbers = context.checkSelfPermission(Manifest.permission.READ_PHONE_NUMBERS) == PackageManager.PERMISSION_GRANTED
        try {
            val sm = context.getSystemService(SubscriptionManager::class.java)
            if (sm != null && hasState) {
                for (info in sm.activeSubscriptionInfoList.orEmpty()) {
                    val n = if (Build.VERSION.SDK_INT >= 33 && hasNumbers) {
                        sm.getPhoneNumber(info.subscriptionId)
                    } else {
                        @Suppress("DEPRECATION") info.number
                    }
                    if (!n.isNullOrBlank()) out += n
                }
            }
        } catch (e: Exception) {
            // ignore
        }
        try {
            if (hasNumbers) {
                @Suppress("DEPRECATION")
                val n = context.getSystemService(TelephonyManager::class.java)?.line1Number
                if (!n.isNullOrBlank()) out += n
            }
        } catch (e: Exception) {
            // ignore
        }
        return out.filter { Addresses.digitsOnly(it).length >= 7 }
    }

    /** Learn from a just-received MMS. */
    fun learnFromIncoming(context: Context, from: String?, to: List<String>) {
        if (to.size != 1 || from.isNullOrBlank()) return
        val me = to[0]
        if (!Addresses.isPhoneLike(me) || Addresses.digitsOnly(me).length < 7) return
        if (Addresses.looseEquals(Addresses.normalize(me), Addresses.normalize(from))) return
        add(context, me)
    }

    private fun add(context: Context, number: String) {
        val prefs = Prefs(context)
        val norm = PhoneNorm(context).normalize(number)
        if (norm.isEmpty() || norm in prefs.rejectedSelfNumbers) return
        val learned = prefs.learnedSelfNumbers
        if (learned.any { Addresses.looseEquals(it, norm) }) return
        prefs.learnedSelfNumbers = learned + norm
    }

    /**
     * Scan existing MMS once: every inbox MMS whose To list has exactly one
     * address was addressed to us. Also checks the From of sent MMS.
     */
    fun scanProvider(context: Context, maxMessages: Int = 400) {
        val prefs = Prefs(context)
        val counts = HashMap<String, Int>()
        try {
            val ids = ArrayList<Pair<Long, Int>>()
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI, arrayOf(Telephony.Mms._ID, Telephony.Mms.MESSAGE_BOX),
                "${Telephony.Mms.MESSAGE_BOX} IN (1,2)", null, "${Telephony.Mms.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext() && ids.size < maxMessages) ids += c.getLong(0) to c.getInt(1)
            }
            for ((id, box) in ids) {
                val addrs = addresses(context, id)
                if (box == 1) {
                    val to = addrs.filter { it.second == Mms.ADDR_TO }.map { it.first }
                    val from = addrs.firstOrNull { it.second == Mms.ADDR_FROM }?.first
                    if (to.size == 1 && from != null && !Addresses.looseEquals(Addresses.normalize(to[0]), Addresses.normalize(from))) {
                        counts.merge(to[0], 1, Int::plus)
                    }
                } else {
                    val from = addrs.firstOrNull { it.second == Mms.ADDR_FROM }?.first
                    if (from != null && Addresses.isPhoneLike(from)) counts.merge(from, 1, Int::plus)
                }
            }
        } catch (e: Exception) {
            // ignore
        }
        counts.filter { it.value >= 1 && Addresses.digitsOnly(it.key).length >= 7 }.keys.forEach { add(context, it) }
        prefs.lastSelfScan = System.currentTimeMillis()
    }

    /**
     * Suggest a self number for users whose SIM doesn't report one: the
     * address that appears in the most group threads.
     */
    fun suggestFromGroups(groups: List<List<String>>): String? {
        if (groups.size < 2) return null
        val freq = HashMap<String, Int>()
        groups.forEach { g -> g.toSet().forEach { freq.merge(it, 1, Int::plus) } }
        val best = freq.maxByOrNull { it.value } ?: return null
        return if (best.value >= maxOf(2, (groups.size * 0.8).toInt())) best.key else null
    }

    fun addresses(context: Context, mmsId: Long): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        try {
            context.contentResolver.query(
                Uri.parse("content://mms/$mmsId/addr"), arrayOf("address", "type"), null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val a = c.getString(0) ?: continue
                    if (a == "insert-address-token" || a.isBlank()) continue
                    out += Addresses.stripMmsType(a) to c.getInt(1)
                }
            }
        } catch (e: Exception) {
            // ignore
        }
        return out
    }
}
