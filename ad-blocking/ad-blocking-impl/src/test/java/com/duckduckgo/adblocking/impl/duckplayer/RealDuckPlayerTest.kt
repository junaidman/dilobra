/*
 * Copyright (c) 2024 DuckDuckGo
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.duckduckgo.adblocking.impl.duckplayer

import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.DuckPlayerState.DISABLED
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.OpenDuckPlayerInNewTab.Unavailable
import com.duckduckgo.adblocking.api.duckplayer.PrivatePlayerMode.Disabled
import com.duckduckgo.common.test.CoroutineTestRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class RealDuckPlayerTest {
    @get:Rule
    val coroutineRule = CoroutineTestRule()
    private val player by lazy { RealDuckPlayer(coroutineRule.testDispatcherProvider) }

    @Test
    fun legacyPreferencesCannotRestoreThePlayerOrItsOverlay() = runTest {
        player.setUserPreferences(overlayInteracted = true, privatePlayerMode = "enabled")
        assertEquals(DISABLED, player.getDuckPlayerState())
        assertEquals(Disabled, player.observeUserPreferences().first().privatePlayerMode)
        assertEquals(Unavailable, player.observeShouldOpenInNewTab().first())
        assertTrue(player.shouldHideDuckPlayerOverlay())
        val config = JSONObject("{" + DuckPlayerContentScopeConfigPlugin().config() + "}")
        assertEquals("disabled", config.getJSONObject("duckPlayer").getString("state"))
    }

    @Test
    fun websiteVideosStayInTheBrowser() = runTest {
        val request = mock<WebResourceRequest>()
        whenever(request.isForMainFrame).thenReturn(true)
        val webView = mock<WebView>()
        listOf("https://m.youtube.com/watch?v=123", "https://www.youtube.com/shorts/123", "https://www.youtube-nocookie.com/embed/123")
            .forEach { url ->
                assertFalse(player.willNavigateToDuckPlayer(url.toUri()))
                assertNull(player.intercept(request, url.toUri(), webView))
            }
    }

    @Test
    fun oldBookmarksOpenTheOriginalSite() {
        val watch = "https://www.youtube.com/watch?v=abc123"
        assertEquals(watch, player.createYoutubeWatchUrlFromDuckPlayer("duck://player/abc123".toUri()))
        assertEquals(watch, player.createYoutubeWatchUrlFromDuckPlayer("duck://player/watch?v=abc123".toUri()))
        assertNull(player.createYoutubeWatchUrlFromDuckPlayer("duck://player.example/abc123".toUri()))
        assertNull(player.createYoutubeWatchUrlFromDuckPlayer("duck://player/".toUri()))
    }
}
