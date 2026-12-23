package com.duckduckgo.app.history.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.app.browser.databinding.ItemHistoryDateHeaderBinding
import com.duckduckgo.app.browser.databinding.ItemHistoryEntryBinding
import com.duckduckgo.history.api.HistoryEntry
import kotlinx.coroutines.Job
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

sealed class HistoryListItem {
    data class DateHeader(val label: String) : HistoryListItem()
    data class EntryItem(
        val entry: HistoryEntry,
        val latestVisit: LocalDateTime,
        val displayTitle: String,
        val urlString: String,
        val timeLabel: String,
    ) : HistoryListItem()
}

class HistoryAdapter(
    private val bindIcon: (HistoryEntry, ImageView) -> Job,
    private val onEntryClicked: (String) -> Unit,
    private val onDeleteClicked: (HistoryEntry) -> Unit,
) : ListAdapter<HistoryListItem, RecyclerView.ViewHolder>(DIFF_CALLBACK) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is HistoryListItem.DateHeader -> VIEW_TYPE_HEADER
        is HistoryListItem.EntryItem -> VIEW_TYPE_ENTRY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_HEADER -> HeaderViewHolder(ItemHistoryDateHeaderBinding.inflate(inflater, parent, false))
            else -> EntryViewHolder(ItemHistoryEntryBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is HistoryListItem.DateHeader -> (holder as HeaderViewHolder).bind(item)
            is HistoryListItem.EntryItem -> (holder as EntryViewHolder).bind(item)
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is EntryViewHolder) holder.recycle()
        super.onViewRecycled(holder)
    }

    private class HeaderViewHolder(
        private val binding: ItemHistoryDateHeaderBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: HistoryListItem.DateHeader) {
            binding.dateHeaderText.text = item.label
        }
    }

    private inner class EntryViewHolder(
        private val binding: ItemHistoryEntryBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var iconJob: Job? = null

        fun recycle() {
            iconJob?.cancel()
            iconJob = null
            binding.siteIcon.setImageDrawable(null)
        }

        fun bind(item: HistoryListItem.EntryItem) {
            iconJob?.cancel()
            iconJob = bindIcon(item.entry, binding.siteIcon)
            binding.entryTitle.text = item.displayTitle
            binding.entryUrl.text = item.urlString
            binding.entryTime.text = item.timeLabel
            binding.root.setOnClickListener {
                onEntryClicked(item.urlString)
            }
            binding.deleteEntryButton.setOnClickListener {
                onDeleteClicked(item.entry)
            }
        }
    }

    companion object {
        private const val VIEW_TYPE_HEADER = 0
        private const val VIEW_TYPE_ENTRY = 1
        val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<HistoryListItem>() {
            override fun areItemsTheSame(oldItem: HistoryListItem, newItem: HistoryListItem): Boolean {
                return when {
                    oldItem is HistoryListItem.DateHeader && newItem is HistoryListItem.DateHeader ->
                        oldItem.label == newItem.label
                    oldItem is HistoryListItem.EntryItem && newItem is HistoryListItem.EntryItem ->
                        oldItem.urlString == newItem.urlString
                    else -> false
                }
            }

            override fun areContentsTheSame(oldItem: HistoryListItem, newItem: HistoryListItem): Boolean {
                return oldItem == newItem
            }
        }
    }
}
