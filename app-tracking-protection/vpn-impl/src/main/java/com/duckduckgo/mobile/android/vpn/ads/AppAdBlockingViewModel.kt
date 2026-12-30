package com.duckduckgo.mobile.android.vpn.ads

import androidx.lifecycle.ViewModel
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.mobile.android.app.tracking.AppAdBlocking
import com.duckduckgo.mobile.android.app.tracking.AppTrackingProtection
import com.duckduckgo.mobile.android.app.tracking.ui.AppTrackingProtectionScreens.AppTrackerActivityWithEmptyParams
import com.duckduckgo.mobile.android.app.tracking.ui.AppTrackingProtectionScreens.AppTrackerOnboardingActivityWithEmptyParamsParams
import com.duckduckgo.mobile.android.vpn.apps.TrackingProtectionAppsRepository
import com.duckduckgo.navigation.api.GlobalActivityStarter
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class AppAdBlockingViewModel @Inject constructor(
    private val ads: AppAdBlocking,
    private val store: AppAdStore,
    private val protection: AppTrackingProtection,
    apps: TrackingProtectionAppsRepository,
    dispatchers: DispatcherProvider,
) : ViewModel() {
    data class AppRow(val id: String, val name: String, val count: Long, val enabled: Boolean, val excluded: Boolean)
    data class ActivityStats(val total: Long, val apps: List<AppRow>)

    val status = ads.status
    val activity = combine(flow { emitAll(apps.getAppsAndProtectionInfo()) }, store.snapshots) { installed, snapshot ->
        val rows = installed.map { app ->
            val id = app.packageName
            AppRow(id, app.name, snapshot.counts[id] ?: 0L, id !in snapshot.disabled, app.isExcluded)
        }
        ActivityStats(snapshot.counts.values.sum(), rows)
    }.flowOn(dispatchers.io())

    fun setEnabled(enabled: Boolean) = ads.setEnabled(enabled)

    fun setAppEnabled(packageId: String, enabled: Boolean) = store.setAppEnabled(packageId, enabled)

    suspend fun vpnScreen(): GlobalActivityStarter.ActivityParams =
        if (protection.isOnboarded()) AppTrackerActivityWithEmptyParams else AppTrackerOnboardingActivityWithEmptyParamsParams
}
