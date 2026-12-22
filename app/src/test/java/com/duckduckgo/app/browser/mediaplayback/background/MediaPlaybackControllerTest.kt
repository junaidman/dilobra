// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.mediaplayback.background

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.webkit.JavaScriptReplyProxy
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.robolectric.Shadows.shadowOf
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class MediaPlaybackControllerTest {
    @Test
    fun observingWebViewPlaybackDoesNotTakeFocusOrPauseThePlayer() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audio = shadowOf(requireNotNull(context.getSystemService(AudioManager::class.java)))
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        val controller = MediaPlaybackController(context)
        val view = mock<WebView>()
        val proxy = mock<JavaScriptReplyProxy>()
        val info = MediaPlaybackInfo(
            tabId = "tab",
            origin = "https://music.example",
            host = "music.example",
            title = "Track",
            artist = "Artist",
            status = MediaPlaybackStatus.PLAYING,
            hasNext = false,
            hasPrev = false,
        )
        whenever(view.url).thenReturn("https://music.example/listen")
        val main = shadowOf(Looper.getMainLooper())
        try {
            controller.onMediaStateUpdate(view, proxy, info)
            main.idleFor(Duration.ofSeconds(1))
            controller.onMediaStateUpdate(view, proxy, info)
            main.idleFor(Duration.ofSeconds(1))
            assertTrue(controller.isTabActivelyPlaying("tab"))
            assertNull(audio.lastAudioFocusRequest)
            verifyNoInteractions(proxy)

            controller.handleNotificationAction(MediaPlaybackCommand.PAUSE)
            main.idle()
            verify(proxy).postMessage("pause")
            controller.handleNotificationAction(MediaPlaybackCommand.PLAY)
            main.idle()
            verify(proxy).postMessage("play")
            assertNull(audio.lastAudioFocusRequest)
        } finally {
            controller.onTabDetached("tab", view)
            main.idle()
        }
    }
}
