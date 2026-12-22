package com.duckduckgo.adblocking.impl

import android.content.Context
import android.net.Uri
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
import java.io.IOException
import javax.inject.Inject

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class BraveAdBlocker @Inject constructor(
    private val status: AdBlockingStatusChecker,
    private val allowList: UserAllowListRepository,
    private val temporaryExceptions: UnprotectedTemporary,
    private val engine: BraveEngine,
) : AdRequestBlocker {

    override suspend fun shouldBlock(request: WebResourceRequest, page: Uri): Boolean {
        if (request.isForMainFrame || !page.isWebPage()) return false
        val resource = request.url ?: return false
        if (!resource.isWebPage()) return false

        // Wait for the stored setting on a cold start, including the first page opened by an intent.
        val state = when (val snapshot = status.currentState()) {
            AdBlockingState.Uninitialized -> status.observeState().first()
            else -> snapshot
        }
        if (state !is AdBlockingState.Enabled) return false
        if (allowList.isUriInUserAllowList(page) || temporaryExceptions.isAnException(page.toString())) return false

        val kind = resourceType(request.requestHeaders.orEmpty(), resource.lastPathSegment.orEmpty())
        return engine.shouldBlock(resource.toString(), page.toString(), kind, request.method ?: "GET")
    }

    private fun Uri.isWebPage(): Boolean =
        (scheme.equals("https", ignoreCase = true) || scheme.equals("http", ignoreCase = true)) && !host.isNullOrEmpty()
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
class BraveEngine @Inject constructor(context: Context) {
    // Lazy initialization runs once on a WebView IO thread, never during activity creation.
    private val ready by lazy {
        try {
            System.loadLibrary("dilobra_adblock")
            val data = context.assets.open("dilobra-easylist.dat").use { it.readBytes() }
            BraveNative.initialize(data)
        } catch (_: LinkageError) {
            false
        } catch (_: IOException) {
            false
        }.also { if (!it) logcat(WARN) { "Brave ad blocking could not initialize" } }
    }

    fun shouldBlock(url: String, page: String, type: String, method: String): Boolean =
        ready && BraveNative.shouldBlock(url, page, type, method)
}

@Keep
internal object BraveNative {
    external fun initialize(data: ByteArray): Boolean
    external fun shouldBlock(url: String, page: String, type: String, method: String): Boolean
}
