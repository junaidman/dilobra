package com.duckduckgo.app.browser

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.duckduckgo.app.tabs.model.TabEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import com.duckduckgo.mobile.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class BrowserTabStripTest {
    @Test
    fun stripInflatesInBothThemesAndSkipsClosedTabs() = runTest {
        val application = ApplicationProvider.getApplicationContext<Context>()
        for (theme in listOf(CommonR.style.Theme_DuckDuckGo_Light, CommonR.style.Theme_DuckDuckGo_Dark)) {
            val list = RecyclerView(ContextThemeWrapper(application, theme))
            val prefs = application.getSharedPreferences("dilobra_browser", Context.MODE_PRIVATE)
            prefs.edit().putBoolean("strip", true).apply()
            val selections = mutableListOf<String>()
            val strip = BrowserTabStrip(list, "b", mock(), this) { selections.add(it) }
            val tabs = listOf(
                TabEntity("a", "https://first.example/"),
                TabEntity("b", "https://second.example/"),
                TabEntity("closed", "https://deleted.example/", deletable = true),
                TabEntity("home"),
                TabEntity("c", "https://third.example/"),
            )
            strip.render(tabs)
            list.measure(View.MeasureSpec.makeMeasureSpec(1440, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(144, View.MeasureSpec.EXACTLY))
            list.layout(0, 0, 1440, 144)
            assertEquals(3, list.adapter?.itemCount)
            assertTrue(list.findViewHolderForAdapterPosition(1)!!.itemView.isSelected)
            list.findViewHolderForAdapterPosition(0)!!.itemView.performClick()
            val fling = requireNotNull(list.onFlingListener)
            assertTrue(fling.onFling(5000, 0))
            assertTrue(fling.onFling(-5000, 0))
            assertFalse(fling.onFling(30, 0))
            assertEquals(listOf("a", "c", "a"), selections)
            strip.setChat(true)
            assertEquals(View.GONE, list.visibility)
            strip.setChat(false)
            assertEquals(View.VISIBLE, list.visibility)
            list.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<View>(R.id.closeSite).performClick()
            assertEquals(2, list.adapter?.itemCount)
            prefs.edit().putBoolean("strip", false).apply()
            strip.render(tabs)
            assertEquals(View.GONE, list.visibility)
            strip.release()
            prefs.edit().remove("strip").apply()
        }
    }

    @Test
    fun historyFollowsUrlsAndDoesNotRecreateEntriesOnMetadataUpdates() {
        val pages = StripHistory()
        val a = TabEntity("tab", "https://one.example")
        val b = a.copy(url = "https://two.example")
        assertEquals(listOf(a), pages.update(listOf(a)))
        assertEquals(listOf(a, b), pages.update(listOf(b)))
        assertEquals(listOf(a, b), pages.update(emptyList()))
        pages.remove(requireNotNull(a.url))
        assertEquals(listOf(b), pages.update(listOf(b)))
        pages.clear()
        assertTrue(pages.update(listOf(b.copy(title = "Title"))).isEmpty())
        assertEquals(listOf(a), pages.update(listOf(a)))
        pages.forgetTab("tab")
        assertTrue(pages.update(listOf(a)).isEmpty())
    }

    @Test
    fun fireStripHasNoPreviousPages() {
        val pages = StripHistory(keepPrevious = false)
        val site = TabEntity("fire", "https://private.example")
        assertEquals(listOf(site), pages.update(listOf(site)))
        assertTrue(pages.update(emptyList()).isEmpty())
    }
}
