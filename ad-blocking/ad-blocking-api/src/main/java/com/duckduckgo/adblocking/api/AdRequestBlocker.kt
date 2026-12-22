package com.duckduckgo.adblocking.api

import android.net.Uri
import android.webkit.WebResourceRequest
import androidx.annotation.WorkerThread

/** Decides whether to cancel a resource on the given page. Main-frame navigation is always allowed. */
fun interface AdRequestBlocker {
    @WorkerThread
    suspend fun shouldBlock(request: WebResourceRequest, page: Uri): Boolean
}
