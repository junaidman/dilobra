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

import android.content.res.Configuration
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.core.net.toUri
import androidx.fragment.app.FragmentManager
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.DuckPlayerOrigin
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.DuckPlayerState
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.OpenDuckPlayerInNewTab
import com.duckduckgo.adblocking.api.duckplayer.DuckPlayer.UserPreferences
import com.duckduckgo.adblocking.api.duckplayer.PrivatePlayerMode
import com.duckduckgo.adblocking.api.duckplayer.YOUTUBE_HOST
import com.duckduckgo.adblocking.api.duckplayer.YOUTUBE_MOBILE_HOST
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import javax.inject.Inject

const val DUCK_PLAYER_OPEN_IN_YOUTUBE_PATH = "openInYoutube"

/** Compatibility for saved links from older installs. Website playback stays in the normal WebView. */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealDuckPlayer @Inject constructor(
    private val dispatchers: DispatcherProvider,
) : DuckPlayer {
    override fun isYouTubeUrl(uri: Uri): Boolean {
        val host = uri.host?.removePrefix("www.")
        return host == YOUTUBE_HOST || host == YOUTUBE_MOBILE_HOST
    }

    override fun isYoutubeWatchUrl(uri: Uri): Boolean = isYouTubeUrl(uri) && uri.pathSegments.firstOrNull() == "watch"

    private fun isLegacyLink(uri: Uri): Boolean =
        uri.scheme.equals("duck", ignoreCase = true) && uri.encodedAuthority.equals("player", ignoreCase = true)

    override fun isDuckPlayerUri(uri: String): Boolean = isLegacyLink(uri.toUri())

    override fun createYoutubeWatchUrlFromDuckPlayer(uri: Uri): String? {
        if (!isLegacyLink(uri)) return null
        val id = uri.getQueryParameter("v") ?: uri.getQueryParameter("videoID")
            ?: uri.pathSegments.firstOrNull { it != "watch" && it != DUCK_PLAYER_OPEN_IN_YOUTUBE_PATH }
        if (id.isNullOrBlank()) return null
        return Uri.Builder().scheme("https").authority("www.youtube.com").path("watch").appendQueryParameter("v", id).build().toString()
    }

    override suspend fun intercept(
        request: WebResourceRequest,
        url: Uri,
        webView: WebView,
    ): WebResourceResponse? {
        if (!request.isForMainFrame || !isLegacyLink(url)) return null
        val watchUrl = createYoutubeWatchUrlFromDuckPlayer(url) ?: return null
        withContext(dispatchers.main()) { webView.loadUrl(watchUrl) }
        return WebResourceResponse(null, null, null)
    }

    override fun getDuckPlayerState() = DuckPlayerState.DISABLED
    override fun getUserPreferences() = UserPreferences(overlayInteracted = false, privatePlayerMode = PrivatePlayerMode.Disabled)
    override fun observeUserPreferences() = flowOf(getUserPreferences())
    override fun shouldHideDuckPlayerOverlay() = true
    override fun willNavigateToDuckPlayer(destinationUrl: Uri) = false
    override fun shouldOpenDuckPlayerInNewTab() = OpenDuckPlayerInNewTab.Unavailable
    override fun observeShouldOpenInNewTab(): Flow<OpenDuckPlayerInNewTab> = flowOf(shouldOpenDuckPlayerInNewTab())
    override fun isSimulatedYoutubeNoCookie(uri: Uri) = false
    override fun createDuckPlayerUriFromYoutubeNoCookie(uri: Uri): String? = null
    override suspend fun wasUsedBefore() = false
    override suspend fun setUserPreferences(overlayInteracted: Boolean, privatePlayerMode: String) = Unit
    override suspend fun sendDuckPlayerPixel(pixelName: String, pixelData: Map<String, String>) = Unit
    override fun duckPlayerOverlayHidden() = Unit
    override fun duckPlayerNavigatedToYoutube() = Unit
    override fun setDuckPlayerOrigin(origin: DuckPlayerOrigin) = Unit
    override fun showDuckPlayerPrimeModal(configuration: Configuration, fragmentManager: FragmentManager, fromDuckPlayerPage: Boolean) = Unit
}
