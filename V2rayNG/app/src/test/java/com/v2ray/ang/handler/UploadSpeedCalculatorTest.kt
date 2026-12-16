package com.v2ray.ang.handler

import com.v2ray.ang.dto.UploadSpeedTestResult
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Locale
import kotlin.concurrent.thread

class UploadSpeedCalculatorTest {

    @Test
    fun averageSpeedCalculationsHandleValidAndInvalidDurations() {
        val twoThousandKbBytes = 2000L * 1024L
        val speed = UploadSpeedCalculator.computeAverageBytesPerSecond(
            bytesUploaded = twoThousandKbBytes,
            elapsedNanos = 2_000_000_000L,
        )
        assertEquals(1_024_000.0, speed, 0.01)
        assertEquals(8.192, UploadSpeedCalculator.toMbps(speed), 0.0001)
        assertEquals("8.19 Mbps", UploadSpeedCalculator.formatMbps(speed, Locale.US))
        assertEquals("10.0 Mbps", UploadSpeedCalculator.formatMbps(1_250_000.0, Locale.US))
        assertEquals(2000L, UploadSpeedCalculator.bytesToKb(twoThousandKbBytes))

        assertEquals(-1.0, UploadSpeedCalculator.computeAverageBytesPerSecond(0L, 1_000_000L))
        assertEquals(-1.0, UploadSpeedCalculator.computeAverageBytesPerSecond(1024L, 0L))
        assertEquals(0.0, UploadSpeedCalculator.toMbps(-1.0))
    }

    @Test
    fun formatBytesPerSecondMatchesTrafficUnits() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            assertEquals("0.0 B/s", UploadSpeedCalculator.formatBytesPerSecond(0.0))
            assertEquals("500.0 B/s", UploadSpeedCalculator.formatBytesPerSecond(500.0))
            assertEquals("1.0 KB/s", UploadSpeedCalculator.formatBytesPerSecond(1024.0))
            assertEquals("1.5 MB/s", UploadSpeedCalculator.formatBytesPerSecond(1_572_864.0))
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun uploadTestSettingsClampToValidRangesAndDefaults() {
        assertEquals(2000, SettingsManager.clampUploadTestSizeKb(null))
        assertEquals(2000, SettingsManager.clampUploadTestSizeKb(""))
        assertEquals(2000, SettingsManager.clampUploadTestSizeKb("abc"))
        assertEquals(1, SettingsManager.clampUploadTestSizeKb("0"))
        assertEquals(1, SettingsManager.clampUploadTestSizeKb("-50"))
        assertEquals(2000, SettingsManager.clampUploadTestSizeKb(" 2000 "))
        assertEquals(51200, SettingsManager.clampUploadTestSizeKb("999999"))

        assertEquals(30, SettingsManager.clampUploadTestTimeoutSeconds(null))
        assertEquals(30, SettingsManager.clampUploadTestTimeoutSeconds("invalid"))
        assertEquals(1, SettingsManager.clampUploadTestTimeoutSeconds("0"))
        assertEquals(45, SettingsManager.clampUploadTestTimeoutSeconds(" 45 "))
        assertEquals(300, SettingsManager.clampUploadTestTimeoutSeconds("9999"))
    }

    @Test
    fun streamingPayloadWritesExactNonZeroLengthAndAbortsOnCancel() {
        val sizeBytes = 40_000L
        var starts = 0
        val body = RandomPayloadRequestBody(
            totalBytes = sizeBytes,
            isActive = { true },
            onWriteStart = { starts++ },
        )
        assertEquals(sizeBytes, body.contentLength())
        assertTrue(body.isOneShot())

        val sink = Buffer()
        body.writeTo(sink)
        assertEquals(1, starts)
        assertEquals(sizeBytes, sink.size)
        val sample = sink.readByteArray()
        assertTrue(sample.any { it.toInt() != 0 })

        var writes = 0
        val cancellingBody = RandomPayloadRequestBody(
            totalBytes = 100_000L,
            isActive = { writes++ < 1 },
        )
        assertThrows(CancellationException::class.java) {
            cancellingBody.writeTo(Buffer())
        }
    }

    @Test
    fun resultSuccessReflectsErrorAndPositiveMeasurements() {
        val ok = UploadSpeedTestResult("g1", "srv", 2048000L, 2048000L, 1000L, 2048000.0)
        assertTrue(ok.isSuccess)
        assertFalse(ok.copy(errorMessage = "timeout").isSuccess)
        assertFalse(ok.copy(speedBytesPerSecond = -1.0).isSuccess)
        assertFalse(ok.copy(elapsedMillis = 0L).isSuccess)
    }

    @Test
    fun executeUploadStreamsExactBytesAndHandlesHttpFailure() {
        val payloadBytes = 32 * 1024L
        var observedBodyBytes = 0L
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val thread = thread(isDaemon = true) {
                repeat(2) { index ->
                    server.accept().use { socket ->
                        val input = BufferedInputStream(socket.getInputStream())
                        val headers = StringBuilder()
                        while (true) {
                            val ch = input.read()
                            if (ch == -1) break
                            headers.append(ch.toChar())
                            if (headers.endsWith("\r\n\r\n")) break
                        }
                        val contentLength = Regex("Content-Length:\\s*(\\d+)", RegexOption.IGNORE_CASE)
                            .find(headers.toString())
                            ?.groupValues?.get(1)?.toLong() ?: 0L
                        val buf = ByteArray(4096)
                        var remaining = contentLength
                        var readTotal = 0L
                        while (remaining > 0) {
                            val read = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                            if (read < 0) break
                            remaining -= read
                            readTotal += read
                        }
                        if (index == 0) {
                            observedBodyBytes = readTotal
                            socket.getOutputStream().write(
                                "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray()
                            )
                        } else {
                            socket.getOutputStream().write(
                                "HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()
                            )
                        }
                        socket.getOutputStream().flush()
                    }
                }
            }

            val client = OkHttpClient()
            val url = "http://127.0.0.1:${server.localPort}/__up"
            val success = UploadSpeedTester.executeUpload(
                client = client,
                guid = "guid-1",
                serverName = "TestServer",
                targetBytes = payloadBytes,
                url = url,
                isActive = { true },
            )
            assertTrue(success is LocalSocksProbeResult.Success)
            val result = (success as LocalSocksProbeResult.Success).value
            assertTrue(result.isSuccess)
            assertEquals(payloadBytes, observedBodyBytes)
            assertEquals(payloadBytes, result.bytesUploaded)
            assertTrue(result.speedBytesPerSecond > 0.0)

            val failure = UploadSpeedTester.executeUpload(
                client = client,
                guid = "guid-1",
                serverName = "TestServer",
                targetBytes = payloadBytes,
                url = url,
                isActive = { true },
            )
            assertTrue(failure is LocalSocksProbeResult.Failure)
            assertEquals("HTTP 503", (failure as LocalSocksProbeResult.Failure).reason)

            thread.join(3000)
        }
    }
}
