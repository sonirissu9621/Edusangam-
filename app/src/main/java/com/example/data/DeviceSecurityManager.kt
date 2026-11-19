package com.example.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import java.security.MessageDigest

data class DeviceIdentity(
    val deviceIdHash: String,
    val deviceDisplayName: String,
    val shortFingerprint: String
)

object DeviceSecurityManager {

    /**
     * Builds a deterministic hardware-backed SHA-256 device fingerprint that survives app reinstalls
     * on Android 8+ (SSAID scoped to signing key + device hardware attributes).
     * Never depends on editable client preferences that could be cleared on reinstall.
     */
    @SuppressLint("HardwareIds")
    fun resolveDeviceIdentity(context: Context): DeviceIdentity {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()

        val hardwareTuple = listOf(
            androidId,
            Build.MANUFACTURER.orEmpty(),
            Build.BRAND.orEmpty(),
            Build.MODEL.orEmpty(),
            Build.DEVICE.orEmpty(),
            Build.BOARD.orEmpty(),
            Build.HARDWARE.orEmpty()
        ).joinToString("|")

        val sha256 = sha256Hex("EDUSANGAM_DEVICE_V1::$hardwareTuple")
        val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        val displayName = buildString {
            if (manufacturer.isNotBlank() && !model.startsWith(manufacturer, ignoreCase = true)) {
                append(manufacturer).append(" ")
            }
            append(model.ifBlank { "Android Device" })
            append(" (Android ${Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT})")
        }.take(110)

        return DeviceIdentity(
            deviceIdHash = "dev_${sha256.take(40)}",
            deviceDisplayName = displayName,
            shortFingerprint = sha256.take(10).uppercase()
        )
    }

    fun sha256Hex(input: String): String = sha256Hex(input.toByteArray(Charsets.UTF_8))

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
