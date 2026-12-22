package com.duckduckgo.adblocking.api

import android.net.Uri
import android.webkit.WebResourceRequest
import androidx.annotation.WorkerThread

/** Decides whether to cancel a resource on the given page. Main-frame navigation is always allowed. */
fun interface AdRequestBlocker {
    @WorkerThread
    suspend fun shouldBlock(request: WebResourceRequest, page: Uri): Boolean

    /** Page cleanup for this document only. Tokens are an in-memory sample of class and ID names. */
    @WorkerThread
    suspend fun pageScript(page: Uri, tokens: String): String? = null
}
