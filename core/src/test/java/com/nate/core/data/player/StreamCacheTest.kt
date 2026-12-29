package com.nate.core.data.player

import com.nate.core.domain.model.StreamLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class StreamCacheTest {

    @Before
    fun setUp() {
        StreamCache.clearAll()
    }

    @Test
    fun buildKeyNormalizesMovieAndTvKeys() {
        assertEquals("movie_550_s0_e0", StreamCache.buildKey("550", "movie", null, null))
        assertEquals("tv_1396_s2_e5", StreamCache.buildKey("1396", "tv", 2, 5))
        assertEquals("tv_1396_s1_e3", StreamCache.buildKey("1396", "show", 1, 3))
    }

    @Test
    fun putGetAndInvalidateStreamWorks() {
        val key = StreamCache.buildKey("550", "movie", null, null)
        val link = StreamLink(
            serverId = "vidsrc_to",
            serverName = "VidSrc",
            url = "https://example.com/master.m3u8",
            format = "HLS"
        )
        StreamCache.putStream(key, link)
        val hit = StreamCache.getStream(key)
        assertNotNull(hit)
        assertEquals("vidsrc_to", hit?.serverId)

        StreamCache.invalidateStream(key)
        assertNull(StreamCache.getStream(key))
    }

    @Test
    fun manifestIsConsumedOnce() {
        val url = "https://cdn.example.com/index.m3u8"
        StreamCache.putManifest(url, "#EXTM3U\n#EXTINF:6,\nseg1.ts")
        val first = StreamCache.consumeManifest(url)
        assertNotNull(first)
        assertEquals("#EXTM3U\n#EXTINF:6,\nseg1.ts", first?.first)
        assertNull(StreamCache.consumeManifest(url))
    }
}
