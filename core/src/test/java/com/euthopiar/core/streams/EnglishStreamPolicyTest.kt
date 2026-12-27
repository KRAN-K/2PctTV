package com.euthopiar.core.streams

import org.junit.Assert.*
import org.junit.Test

class EnglishStreamPolicyTest {
    private fun stream(name: String, languages: List<String> = emptyList()) = StreamItem(
        name = name, audioLanguages = languages, addonName = "test", addonId = "test"
    )

    @Test fun englishMetadataIsKept() {
        assertTrue(EnglishStreamPolicy.isEnglishCompatible(stream("Movie ENG 1080p")))
        assertTrue(EnglishStreamPolicy.isEnglishCompatible(stream("Movie", listOf("ENG"))))
    }

    @Test fun knownNonEnglishOnlyMetadataIsFiltered() {
        assertFalse(EnglishStreamPolicy.isEnglishCompatible(stream("Movie HINDI")))
        assertFalse(EnglishStreamPolicy.isEnglishCompatible(stream("Movie", listOf("JPN"))))
    }

    @Test fun dualAudioAndMultiLanguageAreKept() {
        assertTrue(EnglishStreamPolicy.isEnglishCompatible(stream("Movie DUAL")))
        assertTrue(EnglishStreamPolicy.isEnglishCompatible(stream("Movie", listOf("JPN", "ENG"))))
    }

    @Test fun unknownLanguageIsKeptForPlayerInspection() {
        assertTrue(EnglishStreamPolicy.isEnglishCompatible(stream("Movie 1080p")))
        assertTrue(EnglishStreamPolicy.isEnglishCompatible(stream("Movie", listOf("UND"))))
    }

    @Test fun unknownAndRegionalLanguageTagsAreNotAccidentallyRejected() {
        assertTrue(EnglishStreamPolicy.isEnglishCompatible(stream("Movie", listOf("en-US"))))
        assertTrue(EnglishStreamPolicy.isEnglishCompatible(stream("Movie", listOf("xx-custom"))))
    }

    @Test fun commonIsoLanguageCodesAreFiltered() {
        assertFalse(EnglishStreamPolicy.isEnglishCompatible(stream("Movie", listOf("FRA"))))
        assertFalse(EnglishStreamPolicy.isEnglishCompatible(stream("Movie", listOf("SPA"))))
    }

    @Test fun disabledPolicyReturnsAllStreams() {
        val streams = listOf(stream("Movie HINDI"), stream("Movie ENG"))
        assertEquals(streams, EnglishStreamPolicy.filter(streams, enabled = false))
    }
}
