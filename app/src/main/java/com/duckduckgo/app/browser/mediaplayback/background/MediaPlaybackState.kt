// Added for Dilobra on 2026-12-22. See NOTICE for licensing and attribution.
package com.duckduckgo.app.browser.mediaplayback.background

import java.net.URI
import java.util.Locale

enum class MediaPlaybackCommand(val wireValue: String) {
    PLAY("play"),
    PAUSE("pause"),
    PREVIOUS("prev"),
    NEXT("next"),
    STOP("stop"),
    ;

    companion object {
        fun fromWireValue(value: String?): MediaPlaybackCommand? =
            entries.firstOrNull { it.wireValue == value }
    }
}

enum class MediaPlaybackStatus(val wireValue: String) {
    PLAYING("playing"),
    PAUSED("paused"),
    ENDED("ended"),
    ;

    companion object {
        fun fromWireValue(value: String?): MediaPlaybackStatus? =
            entries.firstOrNull { it.wireValue == value }
    }
}

data class MediaPlaybackInfo(
    val tabId: String,
    val origin: String,
    val host: String,
    val title: String,
    val artist: String,
    val status: MediaPlaybackStatus,
    val hasNext: Boolean,
    val hasPrev: Boolean,
) {
    val isPlaying: Boolean get() = status == MediaPlaybackStatus.PLAYING
}

/**
 * Pure validation and sanitization helpers for messages originating from untrusted web pages.
 */
object MediaPlaybackSanitizer {
    const val MAX_MESSAGE_CHARS = 4096
    const val MAX_TITLE_CHARS = 120
    const val MAX_ARTIST_CHARS = 100
    const val MIN_UPDATE_INTERVAL_MS = 100L

    fun normalizeOrigin(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val uri = try {
            URI(rawUrl)
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
        if (host.isEmpty()) return null
        val port = when {
            uri.port == -1 -> -1
            scheme == "http" && uri.port == 80 -> -1
            scheme == "https" && uri.port == 443 -> -1
            uri.port in 1..65535 -> uri.port
            else -> return null
        }
        return if (port == -1) "$scheme://$host" else "$scheme://$host:$port"
    }

    fun hostFromOrigin(origin: String): String? {
        val uri = try {
            URI(origin)
        } catch (_: Exception) {
            return null
        }
        return uri.host?.lowercase(Locale.ROOT)?.trimEnd('.')?.takeIf { it.isNotEmpty() }
    }

    fun originsMatch(sourceOrigin: String?, currentPageUrl: String?): Boolean {
        val normalizedSource = normalizeOrigin(sourceOrigin) ?: return false
        val normalizedPage = normalizeOrigin(currentPageUrl) ?: return false
        return normalizedSource == normalizedPage
    }

    /**
     * Strips control characters, zero-width formatting chars, and Unicode bidi override chars
     * that could spoof notification text or corrupt lock-screen rendering.
     */
    fun sanitizeText(raw: String?, maxLength: Int): String {
        if (raw.isNullOrEmpty() || maxLength <= 0) return ""
        val builder = StringBuilder(minOf(raw.length, maxLength))
        var pendingSpace = false
        for (ch in raw) {
            if (isUnsafeChar(ch)) continue
            if (ch.isWhitespace()) {
                if (builder.isNotEmpty()) pendingSpace = true
                continue
            }
            if (pendingSpace) {
                if (builder.length >= maxLength) break
                builder.append(' ')
                pendingSpace = false
            }
            if (builder.length >= maxLength) break
            builder.append(ch)
        }
        return builder.toString().trim()
    }

    private fun isUnsafeChar(ch: Char): Boolean {
        if (ch.isISOControl()) return true
        return when (ch.code) {
            0x200B, 0x200C, 0x200D, // zero-width joiners/spaces
            0x200E, 0x200F, // LRM / RLM
            0x202A, 0x202B, 0x202C, 0x202D, 0x202E, // bidi embeddings & overrides
            0x2060, // word joiner
            0x2066, 0x2067, 0x2068, 0x2069, // bidi isolates
            0xFEFF, // BOM
            -> true
            else -> false
        }
    }

    fun shouldAcceptRateLimited(
        lastAcceptedMs: Long,
        nowMs: Long,
        status: MediaPlaybackStatus,
        previousStatus: MediaPlaybackStatus?,
    ): Boolean {
        // Always let stop/pause/ended transitions through immediately.
        if (status != MediaPlaybackStatus.PLAYING || previousStatus != MediaPlaybackStatus.PLAYING) {
            return true
        }
        return nowMs - lastAcceptedMs >= MIN_UPDATE_INTERVAL_MS
    }

    fun buildInfo(
        tabId: String,
        sourceOrigin: String?,
        currentPageUrl: String?,
        isMainFrame: Boolean,
        stateValue: String?,
        rawTitle: String?,
        rawArtist: String?,
        hasNext: Boolean,
        hasPrev: Boolean,
        defaultTitle: String,
    ): MediaPlaybackInfo? {
        if (!isMainFrame) return null
        val origin = normalizeOrigin(sourceOrigin) ?: return null
        if (!originsMatch(origin, currentPageUrl)) return null
        val status = MediaPlaybackStatus.fromWireValue(stateValue) ?: return null
        val host = hostFromOrigin(origin) ?: return null
        val title = sanitizeText(rawTitle, MAX_TITLE_CHARS).ifEmpty {
            sanitizeText(defaultTitle, MAX_TITLE_CHARS).ifEmpty { host }
        }
        val artist = sanitizeText(rawArtist, MAX_ARTIST_CHARS).ifEmpty { host }
        return MediaPlaybackInfo(
            tabId = tabId,
            origin = origin,
            host = host,
            title = title,
            artist = artist,
            status = status,
            hasNext = hasNext,
            hasPrev = hasPrev,
        )
    }
}
