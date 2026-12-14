package com.euthopiar.data.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateVersionComparisonTest {

    @Test
    fun newerPatchReleaseIsDetected() {
        assertTrue(isRemoteVersionNewer("1.7.37", "v1.7.38"))
    }

    @Test
    fun installedCurrentReleaseIsNotReportedAsOutdated() {
        assertFalse(isRemoteVersionNewer("1.7.38", "v1.7.38"))
    }

    @Test
    fun olderPatchReleaseIsNotReportedAsNewer() {
        assertFalse(isRemoteVersionNewer("1.7.38", "v1.7.37"))
    }

    @Test
    fun numericSegmentsAreComparedAsNumbers() {
        assertTrue(isRemoteVersionNewer("1.7.9", "1.7.10"))
        assertFalse(isRemoteVersionNewer("1.7.10", "1.7.9"))
    }

    @Test
    fun stableReleaseSupersedesInstalledPrerelease() {
        assertTrue(isRemoteVersionNewer("1.7.38-rc1", "1.7.38"))
    }
}
