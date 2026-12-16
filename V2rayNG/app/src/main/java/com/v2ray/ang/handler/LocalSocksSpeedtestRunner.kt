package com.v2ray.ang.handler

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.v2ray.ang.AppConfig
import com.v2ray.ang.core.CoreConfigManager
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.service.RealPingExecutionLimiter
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import libv2ray.CoreCallbackHandler
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

internal sealed interface LocalSocksProbeResult<out T> {
    data class Success<T>(val value: T) : LocalSocksProbeResult<T>
    data class Failure(val reason: String) : LocalSocksProbeResult<Nothing>
}

/**
 * Runs an HTTP measurement against a temporary Xray core instance listening on a local SOCKS port.
 *
 * Shared by both [DownloadTimeTester] and [UploadSpeedTester] so inbound rewriting, core
 * lifecycle cleanup, custom-profile serialization, and OkHttp proxy configuration are never duplicated.
 */
internal object LocalSocksSpeedtestRunner {

    suspend fun <T> run(
        context: Context,
        guid: String,
        inboundTag: String,
        timeoutMillis: Long,
        block: (client: OkHttpClient, isActive: () -> Boolean) -> LocalSocksProbeResult<T>,
    ): LocalSocksProbeResult<T> {
        val job = currentCoroutineContext()[Job]
        val configResult = CoreConfigManager.getV2rayConfig4Speedtest(context, guid)
        if (!configResult.status) {
            return LocalSocksProbeResult.Failure(configResult.errorMessage.ifBlank { "Invalid config" })
        }

        val configType = MmkvManager.decodeServerConfig(guid)?.configType ?: EConfigType.VMESS
        val port = findFreePort() ?: return LocalSocksProbeResult.Failure("No free local port available")
        val config = withLocalInbound(configResult.content, inboundTag, port)
            ?: return LocalSocksProbeResult.Failure("Failed to parse config JSON")

        return RealPingExecutionLimiter.run(configType) {
            val controller = CoreNativeManager.newCoreController(NoopCoreCallback)
            try {
                controller.startLoop(config, 0)
                val client = OkHttpClient.Builder()
                    .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port)))
                    .connectTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
                    .readTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
                    .writeTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
                    .callTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
                    .retryOnConnectionFailure(false)
                    .build()
                block(client) { job?.isActive != false }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                LogUtil.w(AppConfig.TAG, "Local SOCKS probe ($inboundTag) failed for $guid: $detail")
                LocalSocksProbeResult.Failure(detail)
            } finally {
                runCatching { controller.stopLoop() }
            }
        }
    }

    /** Replaces the config's inbounds with a single local SOCKS inbound on [port]. */
    private fun withLocalInbound(configJson: String, inboundTag: String, port: Int): String? {
        val root = JsonUtil.parseString(configJson) ?: return null
        val inbound = JsonObject().apply {
            addProperty("tag", inboundTag)
            addProperty("listen", "127.0.0.1")
            addProperty("port", port)
            addProperty("protocol", "socks")
            add("settings", JsonObject().apply {
                addProperty("auth", "noauth")
                addProperty("udp", false)
            })
        }
        root.add("inbounds", JsonArray().apply { add(inbound) })
        return root.toString()
    }

    private fun findFreePort(): Int? = try {
        ServerSocket(0).use { it.localPort }
    } catch (_: Exception) {
        null
    }

    private object NoopCoreCallback : CoreCallbackHandler {
        override fun startup(): Long = 0
        override fun shutdown(): Long = 0
        override fun onEmitStatus(l: Long, s: String?): Long = 0
    }
}
