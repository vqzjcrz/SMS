package com.vqzjcrz.quietsms.core

import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Single background thread for everything that writes to the message store.
 * Serializing writes means two messages arriving at once for a brand-new
 * group can never race each other into two separate threads.
 */
object Bg {
    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "quietsms-bg").apply { isDaemon = true } }
    private val requestCodes = AtomicInteger((System.currentTimeMillis() % 100_000).toInt())

    fun run(block: () -> Unit) {
        exec.execute {
            try {
                block()
            } catch (t: Throwable) {
                Log.e("QuietSMS", "background task failed", t)
            }
        }
    }

    fun <T> call(block: () -> T): T = exec.submit(block).get()

    fun nextRequestCode(): Int = requestCodes.incrementAndGet()
}
