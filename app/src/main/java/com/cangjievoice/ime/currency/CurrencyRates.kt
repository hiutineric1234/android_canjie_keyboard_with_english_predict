package com.cangjievoice.ime.currency

import android.content.Context
import android.os.Looper
import com.cangjievoice.ime.offlineBuild
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Network access exists only behind an explicit refresh from the currency panel. */
internal class CurrencyRates(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ecb_daily", Context.MODE_PRIVATE)

    fun current(): RateTable = try {
        RateTable.cached(prefs.getString(CACHE_KEY, null))
    } catch (_: RuntimeException) {
        RateTable.bundled
    }

    fun refresh(): RateTable {
        check(!offlineBuild && Looper.myLooper() != Looper.getMainLooper())
        val feed = download()
        // Another panel can finish a newer request first. Compare against the latest
        // saved snapshot under one lock, without serializing network requests.
        return synchronized(updateLock) {
            val previous = current()
            val next = EcbDaily.parse(feed, previous)
            if (next != previous) {
                // A failed SharedPreferences commit can still publish the edit to memory.
                var saved = false
                try {
                    saved = prefs.edit().putString(CACHE_KEY, next.encode()).commit()
                    check(saved)
                } finally {
                    if (!saved) prefs.edit().putString(CACHE_KEY, previous.encode()).apply()
                }
            }
            next
        }
    }

    private fun download(): String {
        val started = System.nanoTime()
        val connection = URL(ECB_DAILY).openConnection() as HttpsURLConnection
        try {
            connection.requestMethod = "GET"
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 3500
            connection.readTimeout = 4000
            connection.setRequestProperty("Accept-Encoding", "identity")
            check(connection.responseCode == HttpURLConnection.HTTP_OK)
            val size = connection.contentLengthLong
            check(size == -1L || size in 1L..EcbDaily.MAX_BYTES.toLong())
            return connection.inputStream.use { EcbDaily.read(it, started) }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val CACHE_KEY = "rates_v1"
        val updateLock = Any()
    }
}
