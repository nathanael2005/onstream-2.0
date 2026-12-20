package com.nate.core.data.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleParserTest {

    @Test
    fun parseSrtAndFindActiveCueWithSyncOffset() {
        val srt = """
            1
            00:00:01,500 --> 00:00:04,000
            <i>Hello world</i>

            2
            00:00:05,000 --> 00:00:08,250
            Second line
            with break
        """.trimIndent()

        val cues = SubtitleParser.parseCues(srt)
        assertEquals(2, cues.size)
        assertEquals(1500L, cues[0].startMs)
        assertEquals(4000L, cues[0].endMs)
        assertEquals("Hello world", cues[0].text)
        assertEquals("Second line\nwith break", cues[1].text)

        assertNull(SubtitleParser.findActiveCueText(cues, 1000L))
        assertEquals("Hello world", SubtitleParser.findActiveCueText(cues, 2000L))
        // Simulate +1.0s subtitle delay (player at 2.6s -> adjusted cue time 1.6s)
        assertEquals("Hello world", SubtitleParser.findActiveCueText(cues, 2600L - 1000L))
        assertNull(SubtitleParser.findActiveCueText(cues, 4500L))
        assertEquals("Second line\nwith break", SubtitleParser.findActiveCueText(cues, 6000L))
    }

    @Test
    fun parseWebVttIgnoresHeadersAndNotes() {
        val vtt = """
            WEBVTT

            NOTE This is a comment

            00:00:10.000 --> 00:00:12.500 align:center
            {\an8}Welcome back &amp; enjoy!
        """.trimIndent()

        val cues = SubtitleParser.parseCues(vtt)
        assertEquals(1, cues.size)
        assertEquals(10_000L, cues[0].startMs)
        assertEquals(12_500L, cues[0].endMs)
        assertEquals("Welcome back & enjoy!", cues[0].text)
    }
}
