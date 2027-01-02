package com.nate.core.data.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SkipSegmentTest {

    @Test
    fun detectFromSubtitlesFindsOpeningThemeBlock() {
        val cues = listOf(
            SubtitleCue(10_000L, 14_000L, "Hello there."),
            SubtitleCue(45_000L, 55_000L, "♪ Opening theme music ♪"),
            SubtitleCue(60_000L, 95_000L, "♪ Theme continues ♪"),
            SubtitleCue(140_000L, 145_000L, "Scene resumes.")
        )
        val segments = SkipSegmentFetcher.detectFromSubtitles(cues)
        assertEquals(1, segments.size)
        assertEquals(SkipSegmentType.INTRO, segments.first().type)
        assertEquals(45_000L, segments.first().startMs)
        assertEquals(95_000L, segments.first().endMs)
    }

    @Test
    fun validateSegmentRejectsTooShortOrTooLong() {
        assertNull(SkipSegmentFetcher.validateSegment(SkipSegment(SkipSegmentType.INTRO, 0L, 5_000L, "test")))
        assertNull(SkipSegmentFetcher.validateSegment(SkipSegment(SkipSegmentType.INTRO, 0L, 250_000L, "test")))
    }

    @Test
    fun findActiveSegmentRespectsEndOfEpisodeGuard() {
        val seg = SkipSegment(SkipSegmentType.INTRO, 30_000L, 90_000L, "community")
        assertEquals(seg, SkipSegmentFetcher.findActiveSegment(listOf(seg), 45_000L, 2_400_000L))
        assertNull(SkipSegmentFetcher.findActiveSegment(listOf(seg), 95_000L, 2_400_000L))
        // Too close to end of episode -> suppressed
        assertNull(SkipSegmentFetcher.findActiveSegment(listOf(seg), 45_000L, 110_000L))
    }

    @Test
    fun alignIntroEndWithSubtitlesSnapsToFiveSecondsBeforeDialogue() {
        val raw = listOf(SkipSegment(SkipSegmentType.INTRO, 30_000L, 92_000L, "community"))
        // Overshoot case: dialogue actually starts at 88s -> intro should end at 83s
        val overshootCues = listOf(
            SubtitleCue(40_000L, 75_000L, "♪ Opening theme ♪"),
            SubtitleCue(88_000L, 91_000L, "Good morning, detective.")
        )
        val alignedOvershoot = SkipSegmentFetcher.alignIntroEndWithSubtitles(raw, overshootCues)
        assertEquals(83_000L, alignedOvershoot.first().endMs)

        // Post-music gap case: music ends at 92s, dialogue starts at 105s -> end at 100s
        val gapCues = listOf(
            SubtitleCue(40_000L, 92_000L, "♪ Opening theme ♪"),
            SubtitleCue(105_000L, 108_000L, "We have a problem.")
        )
        val alignedGap = SkipSegmentFetcher.alignIntroEndWithSubtitles(raw, gapCues)
        assertEquals(100_000L, alignedGap.first().endMs)
    }
}
