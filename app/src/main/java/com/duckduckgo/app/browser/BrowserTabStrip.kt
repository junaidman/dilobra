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
    private val select: (String) -> Unit,
) {
    private val prefs = list.context.getSharedPreferences("dilobra_browser", Context.MODE_PRIVATE)
    private val layout = LinearLayoutManager(list.context, RecyclerView.HORIZONTAL, false)
    private var items = emptyList<TabEntity>()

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
                root.isSelected = tab.tabId == current
                root.contentDescription = title
                tabName.text = title
                tabIcon.setImageResource(if (address.isBlank()) CommonR.drawable.ic_home_24 else CommonR.drawable.ic_globe_24)
                if (host.isNotEmpty()) {
                    holder.icon = scope.launch {
                        favicons.loadToViewFromLocalWithRetry(tab.tabId, address, tabIcon, title)
                    }
                }
                root.setOnClickListener { if (!it.isSelected) select(tab.tabId) }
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
                val index = items.indexOfFirst { it.tabId == current }
                if (index < 0) return false
                val forward = (velocityX > 0) != (list.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                val next = items.getOrNull(index + if (forward) 1 else -1) ?: return false
                select(next.tabId)
                return true
            }
        }
    }

    fun render(tabs: List<TabEntity>) {
        val visible = if (prefs.getBoolean("strip", true)) tabs.filterNot { it.deletable } else emptyList()
        list.isVisible = visible.isNotEmpty()
        if (items == visible) return
        items = visible
        adapter.notifyDataSetChanged()
        val position = items.indexOfFirst { it.tabId == current }
        if (position >= 0) list.post {
            if (list.adapter === adapter) {
                val tabWidth = (136 * list.resources.displayMetrics.density).toInt()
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
