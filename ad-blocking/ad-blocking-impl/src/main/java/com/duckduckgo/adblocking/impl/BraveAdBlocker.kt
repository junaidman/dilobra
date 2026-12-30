package com.duckduckgo.adblocking.impl

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import android.webkit.WebResourceRequest
import androidx.annotation.Keep
import com.duckduckgo.adblocking.api.AdRequestBlocker
import com.duckduckgo.adblocking.impl.domain.AdBlockingState
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.app.privacy.db.UserAllowListRepository
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.privacy.config.api.UnprotectedTemporary
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.first
import logcat.LogPriority.WARN
import logcat.logcat
import java.io.File
import java.io.IOException
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class BraveAdBlocker @Inject constructor(
    private val status: AdBlockingStatusChecker,
    private val allowList: UserAllowListRepository,
    private val temporaryExceptions: UnprotectedTemporary,
    private val engine: BraveEngine,
    private val counter: BlockedRequestCounter,
) : AdRequestBlocker {

    override suspend fun shouldBlock(request: WebResourceRequest, page: Uri): Boolean {
        if (request.isForMainFrame || !page.isWebPage()) return false
        val resource = request.url ?: return false
        if (!resource.isWebPage()) return false

        if (!enabledFor(page)) return false

        val kind = resourceType(request.requestHeaders.orEmpty(), resource.lastPathSegment.orEmpty())
        val blocked = engine.shouldBlock(resource.toString(), page.toString(), kind, request.method ?: "GET")
        if (blocked) counter.record(kind)
        return blocked
    }

    override suspend fun pageScript(page: Uri, tokens: String): String? {
        if (!page.isWebPage() || !enabledFor(page)) return null
        val script = engine.pageScript(page.toString(), tokens)
        if (page.host?.lowercase() !in youtubeHosts) return script
        return script.orEmpty() + "\n;" + youtubeAdStyles
    }

    private suspend fun enabledFor(page: Uri): Boolean {
        val state = when (val snapshot = status.currentState()) {
            AdBlockingState.Uninitialized -> status.observeState().first()
            else -> snapshot
        }
        return state is AdBlockingState.Enabled &&
            !allowList.isUriInUserAllowList(page) &&
            !temporaryExceptions.isAnException(page.toString())
    }

    private fun Uri.isWebPage(): Boolean =
        (scheme.equals("https", ignoreCase = true) || scheme.equals("http", ignoreCase = true)) && !host.isNullOrEmpty()

    private companion object {
        val youtubeHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com")

        // Keep video controls and streams intact. CSS also covers cards loaded by in-page navigation.
        val youtubeAdStyles = """
            (() => {
                if (!['youtube.com','www.youtube.com','m.youtube.com'].includes(location.hostname)) return;
                if (!document.documentElement || document.getElementById('dilobra-yt-ads')) return;
                const style = document.createElement('style');
                style.id = 'dilobra-yt-ads';
                style.textContent = 'ytd-ad-slot-renderer,ytm-ad-slot-renderer,ytd-display-ad-renderer,' +
                    'ytd-promoted-video-renderer,ytm-promoted-video-renderer,ytd-in-feed-ad-layout-renderer,' +
                    'ytm-promoted-sparkles-web-renderer,ytd-promoted-sparkles-web-renderer,' +
                    'ytd-banner-promo-renderer,#masthead-ad,#player-ads,.ytp-ad-overlay-container' +
                    '{display:none!important}';
                (document.head || document.documentElement).appendChild(style);
            })();
        """.trimIndent()
    }
}

internal fun resourceType(headers: Map<String, String>, file: String): String {
    fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.lowercase()
    // WebView sometimes omits Sec-Fetch-Dest, especially for requests from service workers.
    return when (header("Sec-Fetch-Dest")) {
        "script", "worker", "sharedworker", "serviceworker" -> "script"
        "style" -> "stylesheet"
        "image" -> "image"
        "iframe", "frame", "document" -> "subdocument"
        "audio", "video", "track" -> "media"
        "font" -> "font"
        "object", "embed" -> "object"
        "empty" -> "xmlhttprequest"
        else -> {
            val accept = header("Accept").orEmpty()
            when {
                accept.startsWith("image/") -> "image"
                accept.startsWith("text/css") -> "stylesheet"
                accept.startsWith("text/html") -> "subdocument"
                accept.startsWith("application/json") -> "xmlhttprequest"
                else -> when (file.substringAfterLast('.', "").lowercase()) {
                    "js", "mjs" -> "script"
                    "css" -> "stylesheet"
                    "png", "jpg", "jpeg", "svg", "gif", "webp", "avif", "ico" -> "image"
                    "ttf", "woff", "woff2", "otf" -> "font"
                    "mp3", "mp4", "webm", "ogg", "m3u8" -> "media"
                    else -> "other"
                }
            }
        }
    }
}

@SingleIn(AppScope::class)
class BraveEngine @Inject constructor(private val context: Context) {
    private val snapshot by lazy { AtomicFile(File(context.noBackupFilesDir, "dilobra-filter-v3.dat")) }

    private val ready by lazy {
        try {
            System.loadLibrary("dilobra_adblock")
            val cached = try {
                snapshot.baseFile.length() in 1..MAX_ENGINE_SIZE && BraveNative.initialize(snapshot.readFully())
            } catch (_: IOException) {
                false
            }
            cached || BraveNative.initialize(context.assets.open("dilobra-easylist.dat").use { it.readBytes() })
        } catch (_: LinkageError) {
            false
        } catch (_: IOException) {
            false
        }.also { if (!it) logcat(WARN) { "Native ad blocker unavailable, using the bundled domain list" } }
    }

    private val fallback by lazy {
        try {
            context.assets.open("dilobra-fallback.txt").bufferedReader().useLines { it.toHashSet() }
        } catch (_: IOException) {
            logcat(WARN) { "Ad blocker fallback list unavailable" }
            emptySet<String>()
        }
    }

    fun shouldBlock(url: String, page: String, type: String, method: String): Boolean {
        if (ready) return BraveNative.shouldBlock(url, page, type, method)
        var host = Uri.parse(url).host?.lowercase()?.trimEnd('.') ?: return false
        if (host.equals(Uri.parse(page).host, ignoreCase = true)) return false
        while ('.' in host) {
            if (host in fallback) return true
            host = host.substringAfter('.')
        }
        return false
    }

    fun pageScript(page: String, tokens: String): String? =
        if (ready) BraveNative.pageScript(page, tokens) else null

    @Throws(IOException::class)
    fun installLists(text: ByteArray) {
        if (!ready) throw IOException("Native filter compiler unavailable")
        val data = BraveNative.compileLists(text) ?: throw IOException("Filter validation failed")
        if (data.size.toLong() !in 1..MAX_ENGINE_SIZE) throw IOException("Unexpected engine size")
        val output = snapshot.startWrite()
        try {
            output.write(data)
            if (!BraveNative.initialize(data)) throw IOException("Cannot install filters")
            snapshot.finishWrite(output)
        } catch (e: IOException) {
            snapshot.failWrite(output)
            throw e
        }
    }

    private companion object {
        const val MAX_ENGINE_SIZE = 32L * 1024 * 1024
    }
}

@Keep
internal object BraveNative {
    external fun initialize(data: ByteArray): Boolean
    external fun initializeAppAds(data: ByteArray): Boolean
    external fun shouldBlockAppDomain(domain: String): Boolean
    external fun shouldBlock(url: String, page: String, type: String, method: String): Boolean
    external fun compileLists(text: ByteArray): ByteArray?
    external fun pageScript(page: String, tokens: String): String?
}
