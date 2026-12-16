package com.v2ray.ang.handler

import android.content.Context
import com.v2ray.ang.AppConfig
import okhttp3.Request
import java.util.Locale

/**
 * "Download time test": measures how long a config needs to download a fixed amount of data.
 *
 * Each config gets its own short-lived core instance with a local SOCKS inbound on a free port. The
 * test downloads a set number of bytes from a public endpoint through that inbound and reports the
 * whole time (connection set-up included) in milliseconds. It reports -1 when the data did not arrive
 * within the allowed time or the download failed in any other way.
 */
object DownloadTimeTester {
    private const val INBOUND_TAG = "download-test-in"
    private const val READ_BUFFER_SIZE = 16 * 1024
    private const val FAILURE = -1L

    /**
     * @return the time in milliseconds, or -1 on failure or timeout.
     */
    suspend fun measure(context: Context, guid: String): Long {
        val sizeBytes = SettingsManager.getDownloadTestSizeKb() * 1024L
        val timeoutMillis = SettingsManager.getDownloadTestTimeoutSeconds() * 1000L

        val outcome = LocalSocksSpeedtestRunner.run(context, guid, INBOUND_TAG, timeoutMillis) { client, isActive ->
            val request = Request.Builder()
                .url(String.format(Locale.ROOT, AppConfig.DOWNLOAD_TEST_URL, sizeBytes))
                .header("Cache-Control", "no-cache")
                .build()

            val start = System.nanoTime()
            val elapsed = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use FAILURE
                val body = response.body ?: return@use FAILURE
                var received = 0L
                val buffer = ByteArray(READ_BUFFER_SIZE)
                body.byteStream().use { input ->
                    while (received < sizeBytes) {
                        if (!isActive()) return@use FAILURE
                        val read = input.read(buffer)
                        if (read < 0) break
                        received += read
                    }
                }
                if (received < sizeBytes) return@use FAILURE
                ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            }
            LocalSocksProbeResult.Success(elapsed)
        }

        return when (outcome) {
            is LocalSocksProbeResult.Success -> outcome.value
            is LocalSocksProbeResult.Failure -> FAILURE
        }
    }
}
