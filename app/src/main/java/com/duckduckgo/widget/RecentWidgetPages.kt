package com.duckduckgo.widget

import com.duckduckgo.history.api.HistoryEntry

// Only expose ordinary web pages on the launcher. Exclude searches and URLs with credentials.
internal fun List<HistoryEntry>.recentWidgetPages(limit: Int): List<HistoryEntry.VisitedPage> =
    asSequence().filterIsInstance<HistoryEntry.VisitedPage>()
        .filter { page ->
            val uri = page.url
            (uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrBlank() && uri.userInfo == null
        }
        // Brave, Google and Bing results can reach history as ordinary pages.
        .filterNot { page -> page.url.queryParameterNames.any { it.equals("q", ignoreCase = true) } }
        .mapNotNull { page -> page.visits.maxOrNull()?.let { it to page } }
        .sortedByDescending { it.first }
        .map { it.second }
        .distinctBy { it.url }
        .take(limit)
        .toList()
