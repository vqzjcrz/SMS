package com.vqzjcrz.quietsms.data

import android.content.Context
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import com.vqzjcrz.quietsms.core.AddressCanon
import com.vqzjcrz.quietsms.core.Addresses
import java.util.Locale

/** Android-aware number normalization (uses libphonenumber via PhoneNumberUtils). */
class PhoneNorm(context: Context) {
    val countryIso: String = detectIso(context)
    private val callingCode: String = CALLING_CODES[countryIso] ?: "1"

    fun normalize(raw: String): String {
        val a = Addresses.stripMmsType(raw)
        if (a.isEmpty()) return ""
        if (Addresses.isEmail(a) || !Addresses.isPhoneLike(a)) return Addresses.normalize(a, callingCode)
        if (Addresses.digitsOnly(a).length <= 6 && !a.startsWith("+")) return Addresses.digitsOnly(a)
        val e164 = try {
            PhoneNumberUtils.formatNumberToE164(a, countryIso.uppercase(Locale.ROOT))
        } catch (e: Exception) {
            null
        }
        return e164 ?: Addresses.normalize(a, callingCode)
    }

    fun newCanon(): AddressCanon = AddressCanon { normalize(it) }

    /** Pretty format for display. */
    fun display(raw: String): String {
        val a = Addresses.stripMmsType(raw)
        if (!Addresses.isPhoneLike(a) || Addresses.isShortCode(a)) return a
        return try {
            PhoneNumberUtils.formatNumber(normalize(a), countryIso.uppercase(Locale.ROOT)) ?: a
        } catch (e: Exception) {
            a
        }
    }

    companion object {
        private fun detectIso(context: Context): String {
            val tm = context.getSystemService(TelephonyManager::class.java)
            val iso = listOfNotNull(tm?.simCountryIso, tm?.networkCountryIso, Locale.getDefault().country)
                .firstOrNull { it.length == 2 }
            return (iso ?: "us").lowercase(Locale.ROOT)
        }

        private val CALLING_CODES = mapOf(
            "us" to "1", "ca" to "1", "pr" to "1", "gu" to "1", "vi" to "1", "gb" to "44", "ie" to "353",
            "de" to "49", "fr" to "33", "it" to "39", "es" to "34", "pt" to "351", "nl" to "31", "be" to "32",
            "ch" to "41", "at" to "43", "se" to "46", "no" to "47", "dk" to "45", "fi" to "358", "pl" to "48",
            "mx" to "52", "br" to "55", "ar" to "54", "co" to "57", "jp" to "81", "kr" to "82", "cn" to "86",
            "in" to "91", "ph" to "63", "au" to "61", "nz" to "64", "za" to "27", "il" to "972", "ae" to "971",
        )
    }
}
