package com.euthopiar.core.trailer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InAppYouTubeExtractorTrackPairTest {
    private val extractor = InAppYouTubeExtractor()

    private fun candidate(client: String, priority: Int, score: Double, ext: String = "mp4") =
        StreamCandidate(
            client = client,
            priority = priority,
            url = "https://$client.example/stream",
            score = score,
            hasN = false,
            height = 1080,
            fps = 30,
            ext = ext,
        )

    @Test
    fun prefersPreferredClientWhenBothTracksExist() {
        val video = listOf(candidate("android", 1, 900.0), candidate("visionos", 0, 700.0))
        val audio = listOf(candidate("android", 1, 300.0, "m4a"), candidate("visionos", 0, 200.0, "m4a"))

        val (selectedVideo, selectedAudio) = extractor.selectAdaptiveTrackPair(video, audio, "visionos")

        assertEquals("visionos", selectedVideo?.client)
        assertEquals("visionos", selectedAudio?.client)
    }

    @Test
    fun neverMixesVideoAndAudioFromDifferentClients() {
        val video = listOf(candidate("visionos", 0, 900.0))
        val audio = listOf(candidate("android", 1, 300.0, "m4a"))

        val (selectedVideo, selectedAudio) = extractor.selectAdaptiveTrackPair(video, audio, "visionos")

        assertNull(selectedVideo)
        assertNull(selectedAudio)
    }

    @Test
    fun choosesBestSharedClientWhenPreferredClientHasNoCompletePair() {
        val video = listOf(candidate("visionos", 0, 900.0), candidate("android", 1, 800.0))
        val audio = listOf(candidate("ios", 2, 400.0, "m4a"), candidate("android", 1, 350.0, "m4a"))

        val (selectedVideo, selectedAudio) = extractor.selectAdaptiveTrackPair(video, audio, "visionos")

        assertEquals("android", selectedVideo?.client)
        assertEquals("android", selectedAudio?.client)
    }
}
