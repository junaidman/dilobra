package com.duckduckgo.mobile.android.vpn.ads

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.duckduckgo.codegen.annotations.ContributeToActivityStarter
import com.duckduckgo.codegen.annotations.InjectWith
import com.duckduckgo.common.ui.DuckDuckGoActivity
import com.duckduckgo.common.ui.view.quietlySetIsChecked
import com.duckduckgo.common.ui.viewbinding.viewBinding
import com.duckduckgo.common.utils.edgetoedge.EdgeToEdgeHandler
import com.duckduckgo.common.utils.extensions.safeGetApplicationIcon
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.mobile.android.app.tracking.AppAdBlocking
import com.duckduckgo.mobile.android.vpn.R
import com.duckduckgo.mobile.android.vpn.ads.AppAdBlockingViewModel.AppRow
import com.duckduckgo.mobile.android.vpn.databinding.ActivityAppAdBlockingBinding
import com.duckduckgo.mobile.android.vpn.databinding.HeaderAppAdBlockingBinding
import com.duckduckgo.mobile.android.vpn.databinding.RowExclusionListAppBinding
import com.duckduckgo.navigation.api.GlobalActivityStarter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.text.NumberFormat
import javax.inject.Inject

@InjectWith(ActivityScope::class)
@ContributeToActivityStarter(AppAdBlocking.Settings::class)
class AppAdBlockingActivity : DuckDuckGoActivity() {
    private val binding: ActivityAppAdBlockingBinding by viewBinding()
    private val viewModel: AppAdBlockingViewModel by bindViewModel()

    @Inject
    lateinit var starter: GlobalActivityStarter

    @Inject
    lateinit var insets: EdgeToEdgeHandler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableTransparentEdgeToEdge()
        setContentView(binding.root)
        setupToolbar(binding.includeToolbar.toolbar)
        insets.applyHorizontalSystemBarInsets(binding.root)
        insets.applyStatusBarInsets(binding.includeToolbar.appBarLayout)
        insets.applyNavigationBarInsets(binding.apps, drawBehindGestureNav = true)

        val header = HeaderAppAdBlockingBinding.inflate(layoutInflater, binding.apps, false)
        val rows = AppsAdapter(viewModel::setAppEnabled, ::openVpn)
        binding.apps.layoutManager = LinearLayoutManager(this)
        binding.apps.itemAnimator = null
        binding.apps.adapter = ConcatAdapter(HeaderAdapter(header), rows)
        header.master.isEnabled = false
        header.setupVpn.setOnClickListener { openVpn() }

        viewModel.status.flowWithLifecycle(lifecycle, Lifecycle.State.STARTED).onEach { status ->
            header.master.isEnabled = true
            header.master.setClickListener { viewModel.setEnabled(!status.enabled) }
            header.master.quietlySetIsChecked(status.enabled) { _, checked -> viewModel.setEnabled(checked) }
            header.master.setSecondaryText(
                getString(
                    when {
                        !status.enabled -> R.string.app_ads_disabled
                        status.vpnRunning -> R.string.app_ads_active
                        else -> R.string.app_ads_waiting
                    },
                ),
            )
            header.setupVpn.isVisible = status.enabled && !status.vpnRunning
        }.launchIn(lifecycleScope)

        viewModel.activity.flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED).onEach { stats ->
            header.total.text = NumberFormat.getIntegerInstance().format(stats.total)
            header.hint.setText(if (stats.apps.isEmpty()) R.string.app_ads_empty else R.string.app_ads_hint)
            rows.submitList(stats.apps)
        }.launchIn(lifecycleScope)
    }

    private fun openVpn() {
        lifecycleScope.launch { starter.start(this@AppAdBlockingActivity, viewModel.vpnScreen()) }
    }
}

private class HeaderAdapter(private val header: HeaderAppAdBlockingBinding) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    override fun getItemCount() = 1
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(header.root) {}
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
}

private class AppsAdapter(
    private val onToggle: (String, Boolean) -> Unit,
    private val onExcluded: () -> Unit,
) : ListAdapter<AppRow, AppsAdapter.Holder>(
    object : DiffUtil.ItemCallback<AppRow>() {
        override fun areItemsTheSame(oldItem: AppRow, newItem: AppRow) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: AppRow, newItem: AppRow) = oldItem == newItem
    },
) {
    class Holder(val row: RowExclusionListAppBinding) : RecyclerView.ViewHolder(row.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(RowExclusionListAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val app = getItem(position)
        with(holder.row) {
            val context = root.context
            deviceShieldAppEntryName.text = app.name
            deviceShieldAppEntryIcon.setImageDrawable(context.packageManager.safeGetApplicationIcon(app.id))
            deviceShieldAppEntryWarningIcon.isVisible = false
            val quantity = app.count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val count = context.resources.getQuantityString(R.plurals.app_ads_count, quantity, app.count)
            deviceShieldAppExclusionReason.text = when {
                !app.excluded -> count
                app.count == 0L -> context.getString(R.string.app_ads_excluded)
                else -> context.getString(R.string.app_ads_excluded_count, count)
            }
            deviceShieldAppEntryShieldEnabled.apply {
                contentDescription = app.name
                isEnabled = !app.excluded
                quietlySetIsChecked(app.enabled && !app.excluded) { _, checked ->
                    if (!app.excluded) onToggle(app.id, checked)
                }
            }
            root.setOnClickListener {
                if (app.excluded) onExcluded() else deviceShieldAppEntryShieldEnabled.toggle()
            }
        }
    }
}
