package com.v2ray.ang.dto

import java.io.Serializable

/** Result of measuring average upload speed for the currently selected server config. */
data class UploadSpeedTestResult(
    val guid: String,
    val serverName: String,
    val targetBytes: Long,
    val bytesUploaded: Long,
    val elapsedMillis: Long,
    val speedBytesPerSecond: Double,
    val errorMessage: String = "",
) : Serializable {
    val isSuccess: Boolean
        get() = errorMessage.isEmpty() && speedBytesPerSecond > 0.0 && elapsedMillis > 0L
}
