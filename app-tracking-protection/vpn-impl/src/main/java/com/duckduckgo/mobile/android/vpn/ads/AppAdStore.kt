package com.duckduckgo.mobile.android.vpn.ads

import android.content.SharedPreferences
import androidx.core.content.edit
import com.duckduckgo.common.utils.DispatcherProvider
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.di.scopes.AppScope
import com.duckduckgo.mobile.android.app.tracking.AppAdBlocking
import com.duckduckgo.mobile.android.vpn.AppTpVpnFeature
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnRunningState
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject

@SingleIn(AppScope::class)
class AppAdStore @Inject constructor(
    provider: SharedPreferencesProvider,
    private val dispatchers: DispatcherProvider,
) {
    // Settings are written by the UI. Only the VPN process increments counters.
    private val preferences by lazy { provider.getSharedPreferences("dilobra_app_ads", multiprocess = true) }

    var enabled: Boolean
        get() = preferences.getBoolean(ENABLED, true)
        set(value) = preferences.edit { putBoolean(ENABLED, value) }

    fun enabledFor(packageId: String) = preferences.getBoolean(APP + packageId, true)

    fun setAppEnabled(packageId: String, value: Boolean) {
        preferences.edit {
            if (value) remove(APP + packageId) else putBoolean(APP + packageId, false)
        }
    }

    @Synchronized
    fun record(packageId: String) {
        val key = COUNT + packageId
        val next = preferences.getLong(key, 0L) + 1
        preferences.edit { putLong(key, next) }
    }

    private fun changes(key: String? = null): Flow<Unit> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (key == null || key == changed || changed == null) trySend(Unit)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    val enabledChanges = changes(ENABLED).map { enabled }.distinctUntilChanged().flowOn(dispatchers.io())

    data class Snapshot(val counts: Map<String, Long>, val disabled: Set<String>)

    val snapshots = changes().map {
        val counts = mutableMapOf<String, Long>()
        val disabled = mutableSetOf<String>()
        preferences.all.forEach { (key, value) ->
            when {
                key.startsWith(COUNT) && value is Long -> counts[key.removePrefix(COUNT)] = value
                key.startsWith(APP) && value == false -> disabled.add(key.removePrefix(APP))
            }
        }
        Snapshot(counts, disabled)
    }.distinctUntilChanged().flowOn(dispatchers.io())

    private companion object {
        const val ENABLED = "enabled"
        const val APP = "app."
        const val COUNT = "count."
    }
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealAppAdBlocking @Inject constructor(
    private val store: AppAdStore,
    private val monitor: VpnStateMonitor,
    private val dispatchers: DispatcherProvider,
) : AppAdBlocking {
    override val status: Flow<AppAdBlocking.Status>
        get() = combine(store.enabledChanges, monitor.getStateFlow(AppTpVpnFeature.APPTP_VPN)) { enabled, vpn ->
            AppAdBlocking.Status(enabled, vpn.state == VpnRunningState.ENABLED)
        }.distinctUntilChanged().flowOn(dispatchers.io())

    override fun setEnabled(enabled: Boolean) {
        store.enabled = enabled
    }
}
