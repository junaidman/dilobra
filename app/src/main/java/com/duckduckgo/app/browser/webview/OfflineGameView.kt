package com.duckduckgo.app.browser.webview

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import com.duckduckgo.app.browser.R

/** Runs only the self-contained game asset, with no access to the page that failed to load. */
@SuppressLint("SetJavaScriptEnabled")
internal class OfflineGameView(context: Context, privateTab: Boolean) : WebView(context) {
    init {
        isSaveEnabled = false
        setBackgroundColor(ContextCompat.getColor(context, R.color.dilobraGameBackground))
        settings.apply {
            blockNetworkLoads = true
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            domStorageEnabled = !privateTab
            javaScriptCanOpenWindowsAutomatically = false
            javaScriptEnabled = true
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true
        }
        loadUrl("file:///android_asset/dilobra_roll.html")
    }

    fun pauseGame() {
        // The game's blur handler stops the run and the Web Audio scheduler.
        evaluateJavascript("window.dispatchEvent(new Event('blur'))", null)
        onPause()
    }

    fun release() {
        (parent as? ViewGroup)?.removeView(this)
        stopLoading()
        destroy()
    }
}
