package com.euthopiar.data.tuneup

import com.euthopiar.core.network.BandwidthEstimator
import com.euthopiar.core.network.DohDns
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request

/** Downloads up to 25 MB for up to 8 seconds and says how fast it went, in Mbps. */
class SpeedTest(
    private val url: String = "https://speed.cloudflare.com/__down?bytes=$MAX_BYTES",
    private val client: OkHttpClient = DohDns.createOkHttpClient(10, 10).newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
) {
    suspend fun run(): Double? = runInterruptible(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val source = response.body?.byteStream() ?: return@use null
                val buffer = ByteArray(64 * 1024)
                val start = System.nanoTime()
                var bytes = 0L
                // A connection speeds up during its first moments, which would make a fast one look slow.
                var countFrom = start
                var warmUp = 0L
                while (System.nanoTime() - start < 8_000_000_000L) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    bytes += read
                    if (warmUp == 0L && bytes >= WARM_UP) { warmUp = bytes; countFrom = System.nanoTime() }
                }
                var counted = bytes - warmUp
                var nanos = System.nanoTime() - countFrom
                if (counted < WARM_UP) { counted = bytes; nanos = System.nanoTime() - start }
                if (counted < 32 * 1024 || nanos <= 0) return@use null
                BandwidthEstimator.Default.recordThroughputSample(counted, nanos / 1_000_000)
                counted * 8_000.0 / nanos
            }
        } catch (_: IOException) {
            null
        }
    }

    private companion object {
        const val MAX_BYTES = 25_000_000L
        const val WARM_UP = 1_000_000L
    }
}
