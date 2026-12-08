package com.euthopiar.app

import org.junit.Assert.assertEquals
import org.junit.Test

class DevicePerformanceProfileTest {
    @Test
    fun shieldUsesTvTunedProfile() {
        val profile = DevicePerformanceProfile.from(
            isTv = true, isShield = true, isPi = false, lowRam = false
        )
        assertEquals(0.20, profile.imageMemoryCachePercent, 0.001)
        assertEquals(48, profile.imageMaxRequests)
        assertEquals(80, profile.httpMaxRequests)
        assertEquals(160, profile.imageCrossfadeMs)
    }

    @Test
    fun lowRamPiAndroidGetsConservativeProfile() {
        val profile = DevicePerformanceProfile.from(
            isTv = false, isShield = false, isPi = true, lowRam = true
        )
        assertEquals(0.12, profile.imageMemoryCachePercent, 0.001)
        assertEquals(20, profile.imageMaxRequests)
        assertEquals(32, profile.httpMaxRequests)
        assertEquals(100, profile.imageCrossfadeMs)
        assertEquals(true, profile.isRaspberryPiAndroid)
    }

    @Test
    fun standardAndroidGetsBalancedProfile() {
        val profile = DevicePerformanceProfile.from(
            isTv = false, isShield = false, isPi = false, lowRam = false
        )
        assertEquals(0.18, profile.imageMemoryCachePercent, 0.001)
        assertEquals(40, profile.imageMaxRequests)
    }
}
