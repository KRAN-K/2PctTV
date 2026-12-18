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

    @Test
    fun malformedVersionSegmentsAreRejectedInsteadOfSilentlyDropped() {
        assertFalse(isRemoteVersionNewer("1.7.37", "1.foo.38"))
        assertFalse(isRemoteVersionNewer("1.7.37", "1..38"))
        assertFalse(isRemoteVersionNewer("1.foo.37", "1.7.38"))
        assertFalse(isRemoteVersionNewer("1.7.37", ""))
    }

    @Test
    fun prereleaseIdentifiersAreComparedInSemverOrder() {
        assertTrue(isRemoteVersionNewer("1.7.38-rc1", "1.7.38-rc2"))
        assertTrue(isRemoteVersionNewer("1.7.38-alpha.2", "1.7.38-alpha.10"))
        assertFalse(isRemoteVersionNewer("1.7.38-alpha.10", "1.7.38-alpha.2"))
        assertFalse(isRemoteVersionNewer("1.7.38", "1.7.38-rc2"))
    }

    @Test
    fun buildMetadataDoesNotChangeReleasePrecedence() {
        assertFalse(isRemoteVersionNewer("1.7.38+phone", "1.7.38+desktop"))
        assertTrue(isRemoteVersionNewer("1.7.37+build5", "1.7.38+build1"))
    }

    @Test
    fun stableSuffixRemainsAStableRelease() {
        assertFalse(isRemoteVersionNewer("1.7.38", "1.7.38-stable"))
        assertTrue(isRemoteVersionNewer("1.7.38-rc1", "1.7.38-stable"))
    }

    @Test
    fun malformedBuildMetadataIsRejected() {
        assertFalse(isRemoteVersionNewer("1.7.37", "1.7.38+"))
        assertFalse(isRemoteVersionNewer("1.7.37", "1.7.38+build..two"))
        assertFalse(isRemoteVersionNewer("1.7.37", "1.7.38+build!"))
        assertFalse(isRemoteVersionNewer("1.7.37", "1.7.38+build+extra"))
    }
    @Test
    fun legacyCompressedInstalledVersionDoesNotBlockCurrentRelease() {
        assertTrue(isRemoteVersionNewer("1.737", "v1.7.39"))
        assertTrue(isRemoteVersionNewer("1.737", "v1.7.41"))
        assertFalse(isRemoteVersionNewer("1.737", "v1.7.37"))
        assertFalse(isRemoteVersionNewer("1.737", "v1.7.36"))
    }

    @Test
    fun legacyCompressedVersionIsComparedAgainstSamePatchAndNextPatch() {
        assertFalse(isRemoteVersionNewer("1.737", "v1.7.37"))
        assertTrue(isRemoteVersionNewer("1.737", "v1.7.38"))
    }

    @Test
    fun ordinaryTwoPartVersionsKeepTheirNormalMeaning() {
        assertTrue(isRemoteVersionNewer("1.7", "1.7.39"))
    }

}
