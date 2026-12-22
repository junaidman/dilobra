// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.mediaplayback.background

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPlaybackStateTest {

    @Test
    fun acceptsValidMainFrameHttpAndHttpsOrigins() {
        val info = MediaPlaybackSanitizer.buildInfo(
            tabId = "tab-1",
            sourceOrigin = "https://music.example:443",
            currentPageUrl = "https://music.example/listen?id=42",
            isMainFrame = true,
            stateValue = "playing",
            rawTitle = "Night Drive",
            rawArtist = "Synth Artist",
            hasNext = true,
            hasPrev = false,
            defaultTitle = "Media playing",
        )
        assertNotNull(info)
        assertEquals("https://music.example", info?.origin)
        assertEquals("music.example", info?.host)
        assertEquals("Night Drive", info?.title)
        assertEquals("Synth Artist", info?.artist)
        assertTrue(info!!.isPlaying)
        assertTrue(info.hasNext)
        assertFalse(info.hasPrev)
    }

    @Test
    fun rejectsSubframeAndOriginMismatchAndNonWebSchemes() {
        assertNull(
            MediaPlaybackSanitizer.buildInfo(
                tabId = "tab-1",
                sourceOrigin = "https://music.example",
                currentPageUrl = "https://music.example/",
                isMainFrame = false,
                stateValue = "playing",
                rawTitle = "Track",
                rawArtist = "",
                hasNext = false,
                hasPrev = false,
                defaultTitle = "Media playing",
            ),
        )
        assertNull(
            MediaPlaybackSanitizer.buildInfo(
                tabId = "tab-1",
                sourceOrigin = "https://ads.example",
                currentPageUrl = "https://music.example/",
                isMainFrame = true,
                stateValue = "playing",
                rawTitle = "Track",
                rawArtist = "",
                hasNext = false,
                hasPrev = false,
                defaultTitle = "Media playing",
            ),
        )
        for (scheme in listOf("file:///etc/passwd", "javascript:alert(1)", "data:text/html,hi", "content://foo/bar")) {
            assertNull(MediaPlaybackSanitizer.normalizeOrigin(scheme))
        }
    }

    @Test
    fun stripsControlAndBidiCharactersAndTruncatesMetadata() {
        val raw = "Song\u202E\u0000\n\t   Name\u2066\u200B  " + "x".repeat(200)
        val cleaned = MediaPlaybackSanitizer.sanitizeText(raw, MediaPlaybackSanitizer.MAX_TITLE_CHARS)
        assertFalse(cleaned.contains('\u202E'))
        assertFalse(cleaned.contains('\u2066'))
        assertFalse(cleaned.contains('\u200B'))
        assertFalse(cleaned.contains('\n'))
        assertTrue(cleaned.startsWith("Song Name "))
        assertEquals(MediaPlaybackSanitizer.MAX_TITLE_CHARS, cleaned.length)
    }

    @Test
    fun fallsBackToDefaultTitleAndHostWhenBlank() {
        val info = MediaPlaybackSanitizer.buildInfo(
            tabId = "tab-2",
            sourceOrigin = "http://radio.example:80",
            currentPageUrl = "http://radio.example/stream",
            isMainFrame = true,
            stateValue = "paused",
            rawTitle = "\u202E\n",
            rawArtist = "  ",
            hasNext = false,
            hasPrev = false,
            defaultTitle = "Media playing",
        )
        assertNotNull(info)
        assertEquals("Media playing", info?.title)
        assertEquals("radio.example", info?.artist)
        assertFalse(info!!.isPlaying)
    }

    @Test
    fun rejectsUnknownStateAndRateLimitsRepeatedPlayingUpdates() {
        assertNull(MediaPlaybackStatus.fromWireValue("hacked"))
        assertNull(MediaPlaybackCommand.fromWireValue("eval('x')"))
        assertFalse(
            MediaPlaybackSanitizer.shouldAcceptRateLimited(
                lastAcceptedMs = 1000L,
                nowMs = 1050L,
                status = MediaPlaybackStatus.PLAYING,
                previousStatus = MediaPlaybackStatus.PLAYING,
            ),
        )
        assertTrue(
            MediaPlaybackSanitizer.shouldAcceptRateLimited(
                lastAcceptedMs = 1000L,
                nowMs = 1010L,
                status = MediaPlaybackStatus.PAUSED,
                previousStatus = MediaPlaybackStatus.PLAYING,
            ),
        )
    }
}
