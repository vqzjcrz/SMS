package com.vqzjcrz.quietsms.mms

import android.os.Bundle
import android.telephony.SmsManager

/**
 * "High-quality media": when we fetch an MMS, the carrier's MMSC looks at the
 * User-Agent and the UAProf (x-wap-profile) we send to decide how hard to
 * shrink pictures and video for this phone. Phones it doesn't recognise as
 * capable often get 3GP. We describe ourselves with Apple's published profile
 * (1 MB messages, video/mp4 accepted), which MMSCs serve MP4 to.
 *
 * Experimental per carrier; if a fetch with this profile fails, Incoming retries
 * once with the carrier's own settings.
 */
object MediaProfile {
    private const val USER_AGENT = "iPhone OS/18.2 (22C152)"
    private const val UA_PROF_URL = "http://www.apple.com/mms/uaprof.rdf"

    @Suppress("DEPRECATION")
    fun overrides(): Bundle = Bundle().apply {
        putString(SmsManager.MMS_CONFIG_USER_AGENT, USER_AGENT)
        putString(SmsManager.MMS_CONFIG_UA_PROF_URL, UA_PROF_URL)
    }
}
