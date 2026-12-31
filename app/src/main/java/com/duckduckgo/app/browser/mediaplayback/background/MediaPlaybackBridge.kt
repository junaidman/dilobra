// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.mediaplayback.background

import android.net.Uri
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker
import com.duckduckgo.app.browser.api.WebViewCapabilityChecker.WebViewCapability
import com.duckduckgo.browser.api.webviewcompat.WebViewCompatWrapper
import com.duckduckgo.browsermode.api.BrowserMode
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import org.json.JSONObject
import javax.inject.Inject

/**
 * Attaches a restricted WebMessageListener bridge for regular browser tabs so HTML5 audio/video
 * playback surfaces in Android's system media player and notification controls.
 *
 * Security invariants:
 * - Never attaches to Fire/private tabs.
 * - Uses WebMessageListener (no @JavascriptInterface reflection surface).
 * - Accepts only main-frame HTTP/HTTPS messages matching the WebView's active origin.
 * - Validates payload size, schema, rate, and strips control/bidi characters.
 * - Never fetches remote artwork URLs.
 * - Sends only fixed enum command strings back to the page.
 */
@SingleIn(AppScope::class)
class MediaPlaybackBridge @Inject constructor(
    private val controller: MediaPlaybackController,
    private val webViewCompatWrapper: WebViewCompatWrapper,
    private val webViewCapabilityChecker: WebViewCapabilityChecker,
) {
    suspend fun attach(webView: WebView, tabId: String, browserMode: BrowserMode) {
        if (browserMode == BrowserMode.FIRE) return
        if (!webViewCapabilityChecker.isSupported(WebViewCapability.WebMessageListener) ||
            !webViewCapabilityChecker.isSupported(WebViewCapability.DocumentStartJavaScript)
        ) {
            return
        }

        webViewCompatWrapper.addDocumentStartJavaScript(webView, MEDIA_BRIDGE_SCRIPT, setOf("*"))
        webViewCompatWrapper.addWebMessageListener(
            webView = webView,
            jsObjectName = JS_OBJECT_NAME,
            allowedOriginRules = setOf("*"),
            listener = object : WebViewCompat.WebMessageListener {
                override fun onPostMessage(
                    view: WebView,
                    message: WebMessageCompat,
                    sourceOrigin: Uri,
                    isMainFrame: Boolean,
                    replyProxy: JavaScriptReplyProxy,
                ) {
                    if (!isMainFrame) return
                    val raw = message.data ?: return
                    if (raw.length > MediaPlaybackSanitizer.MAX_MESSAGE_CHARS) return
                    val parsed = try {
                        JSONObject(raw)
                    } catch (_: Exception) {
                        return
                    }
                    val info = MediaPlaybackSanitizer.buildInfo(
                        tabId = tabId,
                        sourceOrigin = sourceOrigin.toString(),
                        currentPageUrl = view.url,
                        isMainFrame = isMainFrame,
                        stateValue = parsed.optString("state", ""),
                        rawTitle = parsed.optString("title", ""),
                        rawArtist = parsed.optString("artist", ""),
                        hasNext = parsed.optBoolean("hasNext", false),
                        hasPrev = parsed.optBoolean("hasPrev", false),
                        defaultTitle = controller.defaultTitle(),
                    ) ?: return

                    controller.onMediaStateUpdate(view, replyProxy, info)
                }
            },
        )
    }

    fun isTabActivelyPlaying(tabId: String): Boolean = controller.isTabActivelyPlaying(tabId)

    fun detach(tabId: String, webView: WebView) {
        controller.onTabDetached(tabId, webView)
        try {
            if (webView.isAttachedToWindow &&
                WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
            ) {
                WebViewCompat.removeWebMessageListener(webView, JS_OBJECT_NAME)
            }
        } catch (e: Exception) {
            logcat(WARN) { "MediaPlaybackBridge: failed to remove listener: ${e.asLog()}" }
        }
    }

    companion object {
        internal const val JS_OBJECT_NAME = "__dilobraMediaBridge"

        // Runs at document start in the main frame, captures the reply bridge inside a private
        // closure, and removes the global property before page scripts execute.
        internal const val MEDIA_BRIDGE_SCRIPT = """
(() => {
    'use strict';
    if (window.top !== window.self) return;
    if (location.protocol !== 'https:' && location.protocol !== 'http:') return;
    const bridge = window.__dilobraMediaBridge;
    if (!bridge || typeof bridge.postMessage !== 'function') return;
    try { delete window.__dilobraMediaBridge; } catch (_) {}

    const handlers = new Map();
    const knownMedia = new Set();
    let activeMedia = null;
    let lastSent = 0;

    try {
        const ms = navigator.mediaSession;
        if (ms && typeof ms.setActionHandler === 'function') {
            const origSet = ms.setActionHandler.bind(ms);
            ms.setActionHandler = function (action, handler) {
                if (typeof action === 'string') {
                    if (typeof handler === 'function') handlers.set(action, handler);
                    else handlers.delete(action);
                }
                return origSet(action, handler);
            };
        }
    } catch (_) {}

    // Keep an audible YouTube player from treating Home, screen lock or a tab switch as a pause request.
    const youtube = location.protocol === 'https:' &&
        ['youtube.com', 'www.youtube.com', 'm.youtube.com', 'music.youtube.com'].includes(location.hostname);
    if (youtube) {
        const proto = Document.prototype;
        const playing = () => activeMedia && !activeMedia.paused && !activeMedia.ended &&
            !activeMedia.muted && activeMedia.volume > 0;
        for (const [property, visible] of [['hidden', false], ['visibilityState', 'visible'],
                ['webkitHidden', false], ['webkitVisibilityState', 'visible']]) {
            const descriptor = Object.getOwnPropertyDescriptor(proto, property);
            if (!descriptor || !descriptor.get) continue;
            try {
                Object.defineProperty(document, property, {
                    configurable: true,
                    get() { return playing() ? visible : descriptor.get.call(document); }
                });
            } catch (_) {}
        }
        const onVisibility = e => {
            if (playing()) e.stopImmediatePropagation();
        };
        for (const name of ['visibilitychange', 'webkitvisibilitychange']) {
            window.addEventListener(name, onVisibility, true);
        }
    }

    function findActiveMedia() {
        if (activeMedia && !activeMedia.paused && !activeMedia.ended) return activeMedia;
        for (const el of knownMedia) {
            if (!el.paused && !el.ended) {
                activeMedia = el;
                return el;
            }
        }
        return activeMedia;
    }

    function send(state, force) {
        const now = Date.now();
        if (!force && state === 'playing' && now - lastSent < 150) return;
        lastSent = now;
        try {
            const meta = navigator.mediaSession && navigator.mediaSession.metadata;
            const rawTitle = (meta && typeof meta.title === 'string' && meta.title) || document.title || '';
            const rawArtist = (meta && typeof meta.artist === 'string' && meta.artist) || '';
            bridge.postMessage(JSON.stringify({
                state: state,
                title: rawTitle.slice(0, 120),
                artist: rawArtist.slice(0, 100),
                hasNext: handlers.has('nexttrack'),
                hasPrev: handlers.has('previoustrack')
            }));
        } catch (_) {}
    }

    function anyPlaying() {
        for (const el of knownMedia) {
            if (!el.paused && !el.ended) return true;
        }
        return false;
    }

    function handleEvent(e) {
        const target = e.target;
        if (!(target instanceof HTMLMediaElement)) return;
        knownMedia.add(target);
        if (e.type === 'play' || e.type === 'playing') {
            activeMedia = target;
            send('playing', true);
        } else if (e.type === 'pause') {
            if (!anyPlaying()) send('paused', true);
        } else if (e.type === 'ended' || e.type === 'emptied') {
            knownMedia.delete(target);
            if (target === activeMedia) {
                activeMedia = null;
                if (!findActiveMedia()) send('ended', true);
            }
        } else if (e.type === 'loadedmetadata' && target === activeMedia && !target.paused) {
            send('playing', false);
        }
    }

    for (const name of ['play', 'playing', 'pause', 'ended', 'emptied', 'loadedmetadata']) {
        document.addEventListener(name, handleEvent, true);
    }

    bridge.onmessage = (event) => {
        const cmd = event && event.data;
        if (typeof cmd !== 'string') return;
        try {
            if (cmd === 'play') {
                const fn = handlers.get('play');
                if (fn) { fn({ action: 'play' }); return; }
                const el = findActiveMedia();
                if (el && typeof el.play === 'function') {
                    const p = el.play();
                    if (p && typeof p.catch === 'function') p.catch(() => {});
                }
            } else if (cmd === 'pause' || cmd === 'stop') {
                const fn = handlers.get('pause');
                if (fn) fn({ action: 'pause' });
                for (const el of knownMedia) {
                    if (!el.paused && typeof el.pause === 'function') el.pause();
                }
                if (cmd === 'stop') {
                    activeMedia = null;
                    send('ended', true);
                }
            } else if (cmd === 'next') {
                const fn = handlers.get('nexttrack');
                if (fn) fn({ action: 'nexttrack' });
            } else if (cmd === 'prev') {
                const fn = handlers.get('previoustrack');
                if (fn) fn({ action: 'previoustrack' });
            }
        } catch (_) {}
    };

    window.addEventListener('pagehide', () => {
        if (activeMedia) send('ended', true);
    });
})();
"""
    }
}
