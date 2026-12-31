package com.duckduckgo.app.browser

import android.content.Context
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.app.browser.databinding.ItemStripTabBinding
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.app.tabs.model.TabEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.duckduckgo.mobile.android.R as CommonR

internal class BrowserTabStrip(
    private val list: RecyclerView,
    private val current: String,
    private val favicons: FaviconManager,
    private val scope: CoroutineScope,
    private val row: View = list,
    private val history: StripHistory = StripHistory(),
    private val isChat: (String) -> Boolean = { false },
    private val close: (TabEntity) -> Unit = {},
    private val revisit: (String) -> Unit = {},
    private val select: (String) -> Unit,
) {
    private val prefs = list.context.getSharedPreferences("dilobra_browser", Context.MODE_PRIVATE)
    private val layout = LinearLayoutManager(list.context, RecyclerView.HORIZONTAL, false)
    private var items = emptyList<TabEntity>()
    private var live = emptyList<TabEntity>()
    private var selected: String? = null
    private var inChat = false

    fun setChat(visible: Boolean) {
        inChat = visible
        row.isVisible = !visible && items.isNotEmpty()
    }

    private fun open(item: TabEntity) {
        val tab = live.firstOrNull { it.url == item.url }
        if (tab == null) revisit(requireNotNull(item.url)) else if (tab.tabId != current) select(tab.tabId)
    }

    private class Holder(val row: ItemStripTabBinding) : RecyclerView.ViewHolder(row.root) {
        var icon: Job? = null
    }

    private val gestures = object : RecyclerView.SimpleOnItemTouchListener() {
        override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) rv.parent?.requestDisallowInterceptTouchEvent(true)
            return false
        }
    }

    private val adapter = object : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(ItemStripTabBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onViewRecycled(holder: Holder) {
            holder.icon?.cancel()
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val tab = items[position]
            holder.icon?.cancel()
            val address = tab.url.orEmpty()
            val host = address.toUri().host.orEmpty().removePrefix("www.")
            val title = tab.title.orEmpty().trim().ifBlank { host }.ifBlank {
                list.context.getString(com.duckduckgo.browser.ui.R.string.browserMenuNewTab)
            }
            with(holder.row) {
                root.isSelected = address == selected
                root.contentDescription = title
                tabName.text = title
                tabIcon.setImageResource(if (address.isBlank()) CommonR.drawable.ic_home_24 else CommonR.drawable.ic_globe_24)
                if (host.isNotEmpty()) {
                    holder.icon = scope.launch {
                        favicons.loadToViewFromLocalWithRetry(tab.tabId, address, tabIcon, title)
                    }
                }
                root.setOnClickListener { if (!it.isSelected) open(tab) }
                closeSite.contentDescription = list.context.getString(R.string.closeStripSite, title)
                closeSite.setOnClickListener {
                    history.remove(address)
                    live.firstOrNull { it.url == address }?.let(close)
                    render(live)
                }
            }
        }
    }

    init {
        list.layoutManager = layout
        list.adapter = adapter
        list.itemAnimator = null
        list.addOnItemTouchListener(gestures)
        list.onFlingListener = object : RecyclerView.OnFlingListener() {
            override fun onFling(velocityX: Int, velocityY: Int): Boolean {
                if (abs(velocityX) < list.resources.displayMetrics.density * 480) return false
                val index = items.indexOfFirst { it.url == selected }
                if (index < 0) return false
                val forward = (velocityX > 0) != (list.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                val next = items.getOrNull(index + if (forward) 1 else -1) ?: return false
                open(next)
                return true
            }
        }
    }

    fun render(tabs: List<TabEntity>) {
        live = tabs.filter { tab ->
            val address = tab.url.orEmpty()
            !tab.deletable && address.length <= 8192 && address.toUri().let {
                it.scheme in listOf("https", "http") && !it.host.isNullOrBlank() && it.userInfo == null
            } && !isChat(address)
        }
        val visible = if (prefs.getBoolean("strip", true)) history.update(live) else emptyList()
        row.isVisible = !inChat && visible.isNotEmpty()
        val active = live.firstOrNull { it.tabId == current }?.url
        if (items == visible && selected == active) return
        selected = active
        items = visible
        adapter.notifyDataSetChanged()
        val position = items.indexOfFirst { it.url == selected }
        if (position >= 0) list.post {
            if (list.adapter === adapter) {
                val tabWidth = (116 * list.resources.displayMetrics.density).toInt()
                layout.scrollToPositionWithOffset(position, ((list.width - tabWidth) / 2).coerceAtLeast(0))
            }
        }
    }

    fun release() {
        list.removeOnItemTouchListener(gestures)
        list.onFlingListener = null
        list.adapter = null
    }
}


// Keep only a URL and title for previous pages. Live pages use the owning tab, including its scroll and media state.
internal class StripHistory(private val keepPrevious: Boolean = true) {
    private val pages = linkedMapOf<String, TabEntity>()
    private val active = mutableMapOf<String, Int>()

    @Synchronized
    fun update(tabs: List<TabEntity>): List<TabEntity> {
        if (!keepPrevious) return tabs.distinctBy { it.url }
        active.keys.retainAll(tabs.mapTo(mutableSetOf()) { it.tabId })
        for (tab in tabs) {
            val url = tab.url ?: continue
            val previous = active.put(tab.tabId, url.hashCode())
            // A title, preview or timestamp update must not restore a dismissed or cleared entry.
            if (previous != url.hashCode() || url in pages) {
                pages[url] = TabEntity(tab.tabId, url, tab.title?.take(180))
            }
        }
        return pages.values.toList()
    }

    @Synchronized
    fun remove(url: String) {
        pages.remove(url)
    }

    @Synchronized
    fun forgetTab(id: String) {
        pages.entries.removeAll { it.value.tabId == id }
    }

    @Synchronized
    fun clear() {
        pages.clear()
    }

    companion object {
        val regular = StripHistory()
    }
}
