// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.mediaplayback.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.WebView
import androidx.core.content.ContextCompat
import androidx.webkit.JavaScriptReplyProxy
import com.duckduckgo.app.browser.R
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.SingleIn
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import java.lang.ref.WeakReference
import java.security.SecureRandom
import javax.inject.Inject

/**
 * Coordinates background audio playback across the active regular WebView tab,
 * system [MediaSession], [AudioManager] focus, headphone unplug events, and [MediaPlaybackService].
 */
@SingleIn(AppScope::class)
class MediaPlaybackController @Inject constructor(
    private val context: Context,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager by lazy { context.getSystemService(AudioManager::class.java) }

    // Per-process secret embedded into explicit notification action PendingIntents.
    internal val actionToken: String = ByteArray(16).let { bytes ->
        SecureRandom().nextBytes(bytes)
        bytes.joinToString("") { "%02x".format(it) }
    }

    private var activeTabId: String? = null
    private var activeWebViewRef: WeakReference<WebView>? = null
    private var activeReplyProxy: JavaScriptReplyProxy? = null
    private var activeInfo: MediaPlaybackInfo? = null
    private var lastUpdateMs: Long = 0L
    private var pausedByFocusLoss: Boolean = false
    private var hasAudioFocus: Boolean = false
    private var noisyReceiverRegistered: Boolean = false
    private var mediaSession: MediaSession? = null

    private val audioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        mainHandler.post {
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    pausedByFocusLoss = false
                    hasAudioFocus = false
                    dispatchCommand(MediaPlaybackCommand.PAUSE)
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    if (activeInfo?.isPlaying == true) {
                        pausedByFocusLoss = true
                        dispatchCommand(MediaPlaybackCommand.PAUSE)
                    }
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    hasAudioFocus = true
                    if (pausedByFocusLoss) {
                        pausedByFocusLoss = false
                        dispatchCommand(MediaPlaybackCommand.PLAY)
                    }
                }
            }
        }
    }

    private val audioFocusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(audioAttributes)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(focusChangeListener, mainHandler)
            .build()
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && activeInfo?.isPlaying == true) {
                pausedByFocusLoss = false
                dispatchCommand(MediaPlaybackCommand.PAUSE)
            }
        }
    }

    private val sessionCallback = object : MediaSession.Callback() {
        override fun onPlay() {
            pausedByFocusLoss = false
            dispatchCommand(MediaPlaybackCommand.PLAY)
        }

        override fun onPause() {
            pausedByFocusLoss = false
            dispatchCommand(MediaPlaybackCommand.PAUSE)
        }

        override fun onStop() {
            stopAndClear()
        }

        override fun onSkipToNext() {
            dispatchCommand(MediaPlaybackCommand.NEXT)
        }

        override fun onSkipToPrevious() {
            dispatchCommand(MediaPlaybackCommand.PREVIOUS)
        }
    }

    init {
        activeController = this
    }

    fun isTabActivelyPlaying(tabId: String): Boolean =
        activeTabId == tabId && activeInfo?.isPlaying == true

    fun currentInfo(): MediaPlaybackInfo? = activeInfo

    fun currentSessionToken(): MediaSession.Token? = mediaSession?.sessionToken

    fun defaultTitle(): String = context.getString(R.string.dilobraMediaDefaultTitle)

    fun isValidActionToken(token: String?): Boolean {
        if (token.isNullOrEmpty() || token.length != actionToken.length) return false
        var diff = 0
        for (i in actionToken.indices) {
            diff = diff or (token[i].code xor actionToken[i].code)
        }
        return diff == 0
    }

    fun onMediaStateUpdate(
        webView: WebView,
        replyProxy: JavaScriptReplyProxy,
        info: MediaPlaybackInfo,
    ) {
        mainHandler.post {
            // Re-verify the WebView's current origin on the main thread before accepting the state.
            if (!MediaPlaybackSanitizer.originsMatch(info.origin, webView.url)) return@post

            val now = SystemClock.elapsedRealtime()
            val prevStatus = if (activeTabId == info.tabId) activeInfo?.status else null
            if (!MediaPlaybackSanitizer.shouldAcceptRateLimited(lastUpdateMs, now, info.status, prevStatus)) {
                return@post
            }

            if (info.status == MediaPlaybackStatus.ENDED) {
                if (activeTabId == info.tabId) {
                    clearActiveSession(sendStopToPage = false)
                }
                return@post
            }

            val previousTabId = activeTabId
            if (previousTabId != null && previousTabId != info.tabId) {
                if (!info.isPlaying) {
                    // Do not let a paused background tab steal the notification from an actively playing tab.
                    return@post
                }
                // Pause the previously playing tab before switching ownership.
                sendCommandToProxy(activeReplyProxy, MediaPlaybackCommand.PAUSE)
            }

            lastUpdateMs = now
            activeTabId = info.tabId
            activeWebViewRef = WeakReference(webView)
            activeReplyProxy = replyProxy
            activeInfo = info

            if (info.isPlaying) {
                pausedByFocusLoss = false
                if (!requestAudioFocus()) {
                    sendCommandToProxy(replyProxy, MediaPlaybackCommand.PAUSE)
                    return@post
                }
                registerNoisyReceiver()
            } else {
                unregisterNoisyReceiver()
                if (!pausedByFocusLoss) {
                    abandonAudioFocus()
                }
            }

            val session = ensureMediaSession()
            updateMediaSession(session, info)
            notifyService(info)
        }
    }

    fun onTabDetached(tabId: String, webView: WebView) {
        mainHandler.post {
            if (activeTabId != tabId) return@post
            val current = activeWebViewRef?.get()
            if (current != null && current !== webView) return@post
            clearActiveSession(sendStopToPage = false)
        }
    }

    fun handleNotificationAction(command: MediaPlaybackCommand) {
        mainHandler.post {
            when (command) {
                MediaPlaybackCommand.STOP -> stopAndClear()
                else -> {
                    if (command == MediaPlaybackCommand.PAUSE) pausedByFocusLoss = false
                    dispatchCommand(command)
                }
            }
        }
    }

    fun stopAndClear() {
        mainHandler.post {
            clearActiveSession(sendStopToPage = true)
        }
    }

    private fun dispatchCommand(command: MediaPlaybackCommand) {
        val proxy = activeReplyProxy
        val info = activeInfo
        if (proxy == null || info == null) {
            clearActiveSession(sendStopToPage = false)
            return
        }
        val webView = activeWebViewRef?.get()
        if (webView == null || !MediaPlaybackSanitizer.originsMatch(info.origin, webView.url)) {
            clearActiveSession(sendStopToPage = false)
            return
        }
        if (command == MediaPlaybackCommand.PLAY && !requestAudioFocus()) {
            return
        }
        sendCommandToProxy(proxy, command)
    }

    private fun sendCommandToProxy(proxy: JavaScriptReplyProxy?, command: MediaPlaybackCommand) {
        if (proxy == null) return
        try {
            proxy.postMessage(command.wireValue)
        } catch (e: Exception) {
            logcat(WARN) { "MediaPlaybackController: failed to deliver command ${command.wireValue}: ${e.asLog()}" }
        }
    }

    private fun clearActiveSession(sendStopToPage: Boolean) {
        val proxy = activeReplyProxy
        if (sendStopToPage) {
            sendCommandToProxy(proxy, MediaPlaybackCommand.STOP)
        }
        pausedByFocusLoss = false
        activeTabId = null
        activeWebViewRef = null
        activeReplyProxy = null
        activeInfo = null
        unregisterNoisyReceiver()
        abandonAudioFocus()
        releaseMediaSession()
        stopService()
    }

    private fun ensureMediaSession(): MediaSession {
        mediaSession?.let { return it }
        return MediaSession(context, "DilobraMedia").apply {
            setCallback(sessionCallback, mainHandler)
            isActive = true
            mediaSession = this
        }
    }

    private fun updateMediaSession(session: MediaSession, info: MediaPlaybackInfo) {
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, info.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, info.artist)
            .build()
        session.setMetadata(metadata)

        var actions = PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
        actions = actions or if (info.isPlaying) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
        if (info.hasNext) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        if (info.hasPrev) actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS

        val state = PlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (info.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                if (info.isPlaying) 1.0f else 0.0f,
                SystemClock.elapsedRealtime(),
            )
            .build()
        session.setPlaybackState(state)
        session.isActive = true
    }

    private fun releaseMediaSession() {
        mediaSession?.let { session ->
            try {
                session.isActive = false
                session.release()
            } catch (e: Exception) {
                logcat(WARN) { "MediaPlaybackController: failed to release MediaSession: ${e.asLog()}" }
            }
        }
        mediaSession = null
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val manager = audioManager ?: return true
        val result = manager.requestAudioFocus(audioFocusRequest)
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        hasAudioFocus = false
        audioManager?.abandonAudioFocusRequest(audioFocusRequest)
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        try {
            ContextCompat.registerReceiver(
                context,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyReceiverRegistered = true
        } catch (e: Exception) {
            logcat(WARN) { "MediaPlaybackController: failed to register noisy receiver: ${e.asLog()}" }
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        noisyReceiverRegistered = false
        try {
            context.unregisterReceiver(noisyReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
    }

    private fun notifyService(info: MediaPlaybackInfo) {
        val intent = Intent(context, MediaPlaybackService::class.java).apply {
            action = MediaPlaybackService.ACTION_UPDATE
            putExtra(MediaPlaybackService.EXTRA_TOKEN, actionToken)
        }
        try {
            if (info.isPlaying) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            // Android 12+ may disallow foreground service starts from background; avoid crashing.
            logcat(WARN) { "MediaPlaybackController: could not update MediaPlaybackService: ${e.asLog()}" }
        }
    }

    private fun stopService() {
        try {
            context.stopService(Intent(context, MediaPlaybackService::class.java))
        } catch (e: Exception) {
            logcat(WARN) { "MediaPlaybackController: could not stop MediaPlaybackService: ${e.asLog()}" }
        }
    }

    companion object {
        @Volatile
        internal var activeController: MediaPlaybackController? = null
            private set
    }
}
