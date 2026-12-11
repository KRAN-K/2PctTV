package com.euthopiar.core.trailer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrailerPlaybackSourceSelectionTest {

    @Test
    fun usesSeparateAdaptiveTracksWhenBothAreAvailable() {
        val source = selectTrailerPlaybackSource(
            separatedVideoUrl = "https://video.example/track",
            separatedAudioUrl = "https://audio.example/track",
            combinedUrl = "https://combined.example/trailer",
        )
        assertEquals("https://video.example/track", source?.videoUrl)
        assertEquals("https://audio.example/track", source?.audioUrl)
    }

    @Test
    fun fallsBackToCombinedStreamWhenAdaptiveAudioIsUnavailable() {
        val source = selectTrailerPlaybackSource(
            separatedVideoUrl = "https://video.example/track",
            separatedAudioUrl = null,
            combinedUrl = "https://combined.example/trailer",
        )
        assertEquals("https://combined.example/trailer", source?.videoUrl)
        assertNull(source?.audioUrl)
    }

    @Test
    fun fallsBackToCombinedStreamWhenAdaptiveVideoIsUnavailable() {
        val source = selectTrailerPlaybackSource(
            separatedVideoUrl = null,
            separatedAudioUrl = "https://audio.example/track",
            combinedUrl = "https://combined.example/trailer",
        )
        assertEquals("https://combined.example/trailer", source?.videoUrl)
        assertNull(source?.audioUrl)
    }

    @Test
    fun usesVideoOnlyAsLastResortWhenNoCombinedStreamExists() {
        val source = selectTrailerPlaybackSource(
            separatedVideoUrl = "https://video.example/track",
            separatedAudioUrl = null,
            combinedUrl = null,
        )
        assertEquals("https://video.example/track", source?.videoUrl)
        assertNull(source?.audioUrl)
    }

    @Test
    fun returnsNullWhenNoPlayableUrlExists() {
        assertNull(
            selectTrailerPlaybackSource(
                separatedVideoUrl = null,
                separatedAudioUrl = null,
                combinedUrl = null,
            )
        )
    }
}
