package com.v2ray.ang.handler

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UploadSpeedTestResult
import com.v2ray.ang.extension.toSpeedString
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.util.Locale
import kotlin.math.roundToLong

/** Pure speed calculation and formatting helpers for upload speed tests. */
internal object UploadSpeedCalculator {
    /**
     * Computes average upload speed in bytes/sec from uploaded byte count and duration in nanoseconds.
     * Returns `-1.0` when inputs are non-positive.
     */
    fun computeAverageBytesPerSecond(bytesUploaded: Long, elapsedNanos: Long): Double {
        if (bytesUploaded <= 0L || elapsedNanos <= 0L) return -1.0
        return bytesUploaded.toDouble() * 1_000_000_000.0 / elapsedNanos.toDouble()
    }

    fun toMbps(bytesPerSecond: Double): Double {
        if (bytesPerSecond <= 0.0) return 0.0
        return (bytesPerSecond * 8.0) / 1_000_000.0
    }

    fun formatBytesPerSecond(bytesPerSecond: Double): String {
        if (bytesPerSecond <= 0.0) return 0L.toSpeedString()
        return bytesPerSecond.roundToLong().coerceAtLeast(1L).toSpeedString()
    }

    fun formatMbps(bytesPerSecond: Double, locale: Locale = Locale.getDefault()): String {
        val mbps = toMbps(bytesPerSecond)
        val pattern = if (mbps < 10.0) "%.2f Mbps" else "%.1f Mbps"
        return String.format(locale, pattern, mbps)
    }

    /** Formats bytes uploaded back into KB (minimum 1 KB for display consistency with settings). */
    fun bytesToKb(bytes: Long): Long = if (bytes <= 0L) 0L else (bytes / 1024L).coerceAtLeast(1L)
}

/**
 * Streaming request body that writes [totalBytes] of incompressible pseudo-random data in small
 * reusable chunks without allocating the full upload payload in memory.
 */
internal class RandomPayloadRequestBody(
    private val totalBytes: Long,
    private val isActive: () -> Boolean,
    private val onWriteStart: () -> Unit = {},
) : RequestBody() {
    override fun contentType(): MediaType = CONTENT_TYPE

    override fun contentLength(): Long = totalBytes

    override fun isOneShot(): Boolean = true

    override fun writeTo(sink: BufferedSink) {
        onWriteStart()
        val buffer = createPseudoRandomChunk()
        var remaining = totalBytes
        while (remaining > 0L) {
            if (!isActive()) throw CancellationException("Upload cancelled")
            val chunkSize = minOf(buffer.size.toLong(), remaining).toInt()
            sink.write(buffer, 0, chunkSize)
            remaining -= chunkSize
        }
        sink.flush()
    }

    private companion object {
        val CONTENT_TYPE = "application/octet-stream".toMediaType()
        const val CHUNK_SIZE = 16 * 1024

        fun createPseudoRandomChunk(): ByteArray {
            val data = ByteArray(CHUNK_SIZE)
            var state = 0x5A17C39B
            for (i in data.indices) {
                state = state xor (state shl 13)
                state = state xor (state ushr 17)
                state = state xor (state shl 5)
                data[i] = state.toByte()
            }
            return data
        }
    }
}

/**
 * "Upload speed test (selected)": uploads a user-configured volume through a temporary Xray core
 * instance for the selected config and computes the average upload speed over that volume.
 */
object UploadSpeedTester {
    private const val INBOUND_TAG = "upload-test-in"

    suspend fun measure(context: Context, guid: String): UploadSpeedTestResult {
        val profile = MmkvManager.decodeServerConfig(guid)
        val serverName = profile?.remarks.orEmpty()
        val sizeKb = SettingsManager.getUploadTestSizeKb()
        val targetBytes = sizeKb * 1024L
        val timeoutMillis = SettingsManager.getUploadTestTimeoutSeconds() * 1000L

        if (profile == null) {
            return failureResult(guid, serverName, targetBytes, "Config not found")
        }

        val outcome = LocalSocksSpeedtestRunner.run(context, guid, INBOUND_TAG, timeoutMillis) { client, isActive ->
            executeUpload(client, guid, serverName, targetBytes, isActive = isActive)
        }
        return when (outcome) {
            is LocalSocksProbeResult.Success -> outcome.value
            is LocalSocksProbeResult.Failure -> failureResult(guid, serverName, targetBytes, outcome.reason)
        }
    }

    internal fun executeUpload(
        client: OkHttpClient,
        guid: String,
        serverName: String,
        targetBytes: Long,
        url: String = AppConfig.UPLOAD_TEST_URL,
        isActive: () -> Boolean,
    ): LocalSocksProbeResult<UploadSpeedTestResult> {
        var writeStartNanos = 0L
        val body = RandomPayloadRequestBody(targetBytes, isActive) {
            if (writeStartNanos == 0L) {
                writeStartNanos = System.nanoTime()
            }
        }
        val request = Request.Builder()
            .url(url)
            .post(body)
            .header("Cache-Control", "no-cache")
            .build()

        val callStartNanos = System.nanoTime()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                return LocalSocksProbeResult.Failure("HTTP ${response.code}")
            }
            response.body?.bytes()
        }
        val endNanos = System.nanoTime()
        val startNanos = writeStartNanos.takeIf { it > 0L } ?: callStartNanos
        val elapsedNanos = (endNanos - startNanos).coerceAtLeast(1_000_000L)
        val elapsedMillis = (elapsedNanos / 1_000_000L).coerceAtLeast(1L)
        val speed = UploadSpeedCalculator.computeAverageBytesPerSecond(targetBytes, elapsedNanos)
        if (speed <= 0.0) {
            return LocalSocksProbeResult.Failure("Invalid upload measurement")
        }
        return LocalSocksProbeResult.Success(
            UploadSpeedTestResult(
                guid = guid,
                serverName = serverName,
                targetBytes = targetBytes,
                bytesUploaded = targetBytes,
                elapsedMillis = elapsedMillis,
                speedBytesPerSecond = speed,
            )
        )
    }

    private fun failureResult(
        guid: String,
        serverName: String,
        targetBytes: Long,
        errorMessage: String,
    ) = UploadSpeedTestResult(
        guid = guid,
        serverName = serverName,
        targetBytes = targetBytes,
        bytesUploaded = 0L,
        elapsedMillis = 0L,
        speedBytesPerSecond = -1.0,
        errorMessage = errorMessage,
    )
}
