package com.duckduckgo.app.browser.translate

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import kotlin.coroutines.resume

internal suspend fun WebView.evaluate(script: String): String = suspendCancellableCoroutine { continuation ->
    evaluateJavascript(script) { value ->
        if (continuation.isActive) continuation.resume(value ?: "null")
    }
}

/** A private document with no JavaScript bridge, no browser cookies in fetches and a closed asset allowlist. */
@SuppressLint("SetJavaScriptEnabled")
internal class BergamotEngine(context: Context, private val packs: OfflinePacks) {
    private val loaded = CompletableDeferred<Unit>()
    private var failed = false
    private val engine = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val name = request.url.path.orEmpty().removePrefix("/")
                val stream = if (request.url.toString() == ORIGIN + name) {
                    runCatching { packs.open(name) }.getOrNull()
                } else null
                return if (stream != null) {
                    WebResourceResponse("application/octet-stream", null, stream)
                } else {
                    WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(), null)
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                loaded.complete(Unit)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                failed = true
                loaded.complete(Unit)
                return true
            }
        }
    }

    suspend fun start(program: String) {
        val html = """<!doctype html><meta http-equiv="Content-Security-Policy"
            content="default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval' blob:; worker-src blob:; connect-src 'self'">
            <script>$program</script>"""
        engine.loadDataWithBaseURL(ORIGIN, html, "text/html", "UTF-8", null)
        withTimeout(15_000) { loaded.await() }
        check(run("initialize(${packs.models})") == "true")
    }

    suspend fun translate(lines: JSONArray): JSONArray {
        val result = JSONArray(run("translate($lines)"))
        check(result.length() == lines.length())
        return result
    }

    private suspend fun run(command: String): String = withTimeout(90_000) {
        check(!failed)
        engine.evaluate("$command;void 0")
        var result: String
        do {
            delay(70)
            check(!failed)
            result = engine.evaluate("state")
        } while (result == "null")
        check(result != "false")
        result
    }

    fun close() = engine.destroy()

    private companion object {
        const val ORIGIN = "https://bergamot.invalid/"
    }
}
