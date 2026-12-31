package com.duckduckgo.app.history.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.duckduckgo.app.browser.R
import com.duckduckgo.app.browser.databinding.ActivityHistoryBinding
import com.duckduckgo.app.browser.favicon.FaviconManager
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.history.api.HistoryEntry
import com.duckduckgo.history.api.NavigationHistory
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

@InjectWith(ActivityScope::class)
class HistoryActivity : DuckDuckGoActivity() {

    @Inject
    lateinit var navigationHistory: NavigationHistory

    @Inject
    lateinit var dispatchers: DispatcherProvider

    @Inject
    lateinit var faviconManager: FaviconManager

    private val binding: ActivityHistoryBinding by viewBinding()

    private var allEntries: List<HistoryEntry> = emptyList()
    private var currentQuery: String = ""

    private val adapter = HistoryAdapter(
        bindIcon = { entry, image ->
            val domain = entry.url.host.orEmpty()
            image.setImageDrawable(faviconManager.generateDefaultFavicon(null, domain.ifBlank { "?" }))
            lifecycleScope.launch {
                val url = entry.url.toString()
                val bitmap = withContext(dispatchers.io()) {
                    navigationHistory.historyIcon(url)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                        ?: faviconManager.loadFromDisk(null, url)
                }
                if (bitmap != null) image.setImageBitmap(bitmap)
            }
        },
        onEntryClicked = { url ->
            setResult(RESULT_OK, Intent().putExtra(EXTRA_HISTORY_URL, url))
            finish()
        },
        onDeleteClicked = { entry ->
            lifecycleScope.launch(dispatchers.io()) {
                when (entry) {
                    is HistoryEntry.VisitedSERP -> navigationHistory.removeHistoryEntryByQuery(entry.query)
                    is HistoryEntry.VisitedPage -> navigationHistory.removeHistoryEntryByUrl(entry.url.toString())
                }
            }
        },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        binding.toolbar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.clearHistoryButton.setOnClickListener {
            confirmClearHistory()
        }

        binding.clearSearchButton.setOnClickListener {
            binding.historySearchInput.setText("")
        }

        binding.historySearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                currentQuery = s?.toString()?.trim().orEmpty()
                binding.clearSearchButton.isVisible = currentQuery.isNotEmpty()
                renderHistory()
            }
        })

        binding.historyRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.historyRecyclerView.adapter = adapter

        navigationHistory.getHistory()
            .flowWithLifecycle(lifecycle, Lifecycle.State.STARTED)
            .onEach { entries ->
                allEntries = entries
                renderHistory()
            }
            .launchIn(lifecycleScope)
    }

    private fun renderHistory() {
        val sortedWithLatestVisit = allEntries.mapNotNull { entry ->
            val latest = entry.visits.maxOrNull() ?: return@mapNotNull null
            entry to latest
        }.sortedByDescending { it.second }

        val filtered = if (currentQuery.isEmpty()) {
            sortedWithLatestVisit
        } else {
            val q = currentQuery.lowercase(Locale.getDefault())
            sortedWithLatestVisit.filter { (entry, _) ->
                entry.title.lowercase(Locale.getDefault()).contains(q) ||
                    entry.url.toString().lowercase(Locale.getDefault()).contains(q)
            }
        }

        val items = mutableListOf<HistoryListItem>()
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        var lastHeader: String? = null

        filtered.forEach { (entry, latest) ->
            val header = formatDateHeader(latest.toLocalDate(), today, yesterday)
            if (header != lastHeader) {
                items.add(HistoryListItem.DateHeader(header))
                lastHeader = header
            }
            val urlString = entry.url.toString()
            val displayTitle = when {
                entry.title.isNotBlank() -> entry.title
                entry is HistoryEntry.VisitedSERP && entry.query.isNotBlank() -> entry.query
                !entry.url.host.isNullOrBlank() -> entry.url.host!!
                else -> urlString
            }
            items.add(
                HistoryListItem.EntryItem(
                    entry = entry,
                    latestVisit = latest,
                    displayTitle = displayTitle,
                    urlString = urlString,
                    timeLabel = latest.format(HistoryAdapter.TIME_FORMATTER),
                ),
            )
        }

        adapter.submitList(items)
        val isEmpty = items.isEmpty()
        binding.emptyStateContainer.isVisible = isEmpty
        binding.historyRecyclerView.isVisible = !isEmpty
        binding.clearHistoryButton.isEnabled = allEntries.isNotEmpty()
        binding.clearHistoryButton.alpha = if (allEntries.isNotEmpty()) 1f else 0.4f

        if (isEmpty && currentQuery.isNotEmpty()) {
            binding.emptyStateTitle.text = getString(R.string.historySearchEmptyTitle)
            binding.emptyStateSubtitle.text = getString(R.string.historySearchEmptySubtitle)
        } else {
            binding.emptyStateTitle.text = getString(R.string.historyEmptyTitle)
            binding.emptyStateSubtitle.text = getString(R.string.historyEmptySubtitle)
        }
    }

    private fun formatDateHeader(date: LocalDate, today: LocalDate, yesterday: LocalDate): String {
        return when (date) {
            today -> getString(R.string.historyDateToday)
            yesterday -> getString(R.string.historyDateYesterday)
            else -> date.format(DATE_FORMATTER)
        }
    }

    private fun confirmClearHistory() {
        if (allEntries.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.clearHistoryDialogTitle)
            .setMessage(R.string.clearHistoryDialogMessage)
            .setPositiveButton(R.string.clearHistoryConfirm) { _, _ ->
                lifecycleScope.launch(dispatchers.io()) {
                    com.duckduckgo.app.browser.StripHistory.regular.clear()
                    navigationHistory.clearHistory()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        const val EXTRA_HISTORY_URL = "EXTRA_HISTORY_URL"
        private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())

        fun intent(context: Context): Intent = Intent(context, HistoryActivity::class.java)
    }
}
