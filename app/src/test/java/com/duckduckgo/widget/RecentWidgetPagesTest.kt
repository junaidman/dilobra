package com.duckduckgo.widget

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.history.api.HistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDateTime

@RunWith(AndroidJUnit4::class)
@Config(sdk = [30])
class RecentWidgetPagesTest {
    private val now = LocalDateTime.of(2026, 1, 1, 12, 0)

    @Test
    fun sortsByNewestVisitAndDeduplicatesBeforeApplyingTheGridLimit() {
        val latest = page("https://example.com/a", 4, 0, 3)
        val previous = page("https://example.com/b", 2)
        val history = listOf(
            page("https://example.com/a", 1),
            page("https://example.org/c", 5),
            previous,
            latest,
        )
        assertEquals(listOf(latest, previous), history.recentWidgetPages(2))
    }

    @Test
    fun skipsSearchResultsStoredAsOrdinaryPagesBeforeApplyingTheLimit() {
        val visible = page("https://example.com/news?page=2", 3)
        val history = listOf(
            page("https://search.brave.com/search?q=private", 0),
            page("https://www.google.com/search?source=browser&q=private", 1),
            page("https://www.bing.com/search?Q=private", 2),
            visible,
        )
        assertEquals(listOf(visible), history.recentWidgetPages(1))
    }

    @Test
    fun omitsSearchesCredentialsNonWebPagesAndMissingVisits() {
        val visible = page("https://example.com/visible", 2)
        val history = listOf(
            page("file:///private", 0),
            page("https://user:pass@example.com/", 0),
            page("about:blank", 0),
            page("https://example.com/empty"),
            HistoryEntry.VisitedSERP(Uri.parse("https://example.com/search"), "Results", query = "query", visits = listOf(now)),
            visible,
        )
        assertEquals(listOf(visible), history.recentWidgetPages(8))
        assertEquals(emptyList<HistoryEntry>(), history.recentWidgetPages(0))
        assertEquals(emptyList<HistoryEntry>(), emptyList<HistoryEntry>().recentWidgetPages(8))
    }

    private fun page(url: String, vararg minutesAgo: Long) =
        HistoryEntry.VisitedPage(Uri.parse(url), url, minutesAgo.map { now.minusMinutes(it) })
}
