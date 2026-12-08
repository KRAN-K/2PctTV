package com.euthopiar.app

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Runtime tuning for Android TV boxes and small ARM devices.
 * A Raspberry Pi running Debian is a server host, not an Android app target;
 * this profile applies when Android is installed on Pi hardware.
 */
data class DevicePerformanceProfile(
    val isAndroidTv: Boolean,
    val isNvidiaShield: Boolean,
    val isRaspberryPiAndroid: Boolean,
    val isLowRam: Boolean,
    val imageMemoryCachePercent: Double,
    val imageMaxRequests: Int,
    val imageMaxRequestsPerHost: Int,
    val httpMaxRequests: Int,
    val httpMaxRequestsPerHost: Int,
    val imageCrossfadeMs: Int
) {
    companion object {
        fun detect(context: Context): DevicePerformanceProfile {
            val pm = context.packageManager
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memory = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }
            val totalRamMb = (memory.totalMem / (1024L * 1024L)).toInt()
            val manufacturer = Build.MANUFACTURER.orEmpty()
            val model = Build.MODEL.orEmpty()
            val hardware = Build.HARDWARE.orEmpty()
            val board = Build.BOARD.orEmpty()

            val isTv = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
                pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION)
            val isShield = manufacturer.contains("NVIDIA", ignoreCase = true) ||
                model.contains("SHIELD", ignoreCase = true)
            val isPi = manufacturer.contains("Raspberry Pi", ignoreCase = true) ||
                hardware.contains("bcm", ignoreCase = true) ||
                board.contains("rpi", ignoreCase = true) ||
                board.contains("bcm", ignoreCase = true)
            val lowRam = (am?.isLowRamDevice == true) || totalRamMb in 1..2047

            return from(isTv, isShield, isPi, lowRam)
        }

        internal fun from(
            isTv: Boolean,
            isShield: Boolean,
            isPi: Boolean,
            lowRam: Boolean
        ) = DevicePerformanceProfile(
            isAndroidTv = isTv,
            isNvidiaShield = isShield,
            isRaspberryPiAndroid = isPi,
            isLowRam = lowRam,
            imageMemoryCachePercent = when {
                lowRam -> 0.12
                isTv || isShield -> 0.20
                else -> 0.18
            },
            imageMaxRequests = when {
                lowRam -> 20
                isTv || isShield -> 48
                else -> 40
            },
            imageMaxRequestsPerHost = when {
                lowRam -> 5
                isTv || isShield -> 12
                else -> 10
            },
            httpMaxRequests = when {
                lowRam -> 32
                isTv || isShield -> 80
                else -> 64
            },
            httpMaxRequestsPerHost = when {
                lowRam -> 8
                isTv || isShield -> 20
                else -> 16
            },
            imageCrossfadeMs = when {
                lowRam -> 100
                isTv || isShield -> 160
                else -> 200
            }
        )
    }
}
