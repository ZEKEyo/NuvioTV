package com.nuvio.tv.core.sift

import com.nuvio.tv.data.local.SubtitleStyleSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SiftContentClassifierTest {

    @Test
    fun wolfOfWallStreetIsNotAnime() {
        assertFalse(
            SiftContentClassifier.isAnime(
                contentType = "movie",
                videoId = "tt0993846",
                parentMetaId = "tt0993846",
                genres = listOf("Biography", "Comedy", "Crime", "Drama"),
                streamText = "The.Wolf.of.Wall.Street.2013.2160p.BluRay",
                audioLanguages = listOf("en"),
            )
        )
    }

    @Test
    fun narutoWithJapaneseTrackOrDualAudioIsAnime() {
        assertTrue(
            SiftContentClassifier.isAnime(
                contentType = "series",
                videoId = "tt0409591:1:48",
                parentMetaId = "tt0409591",
                streamText = "[Judas] Naruto - 048 [Dual Audio]",
                audioLanguages = listOf("jpn", "eng"),
            )
        )
        assertTrue(
            SiftContentClassifier.isAnime(
                contentType = "series",
                videoId = "kitsu:11:48",
            )
        )
    }

    @Test
    fun subtitleStyleEffectiveHelpersRespectAnimeToggles() {
        val style = SubtitleStyleSettings(
            cleanSwears = true,
            siftDisableProfanityForAnime = true,
            siftDubtitles = true,
            siftDubtitlesAnimeOnly = true,
        )
        assertTrue(style.effectiveCleanProfanity(isAnime = false))
        assertFalse(style.effectiveDubtitles(isAnime = false))
        assertFalse(style.effectiveCleanProfanity(isAnime = true))
        assertTrue(style.effectiveDubtitles(isAnime = true))
        assertTrue(style.showOnlyPreferredLanguages)
    }
}
