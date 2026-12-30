package com.duckduckgo.mobile.android.vpn.ads

import app.cash.turbine.test
import com.duckduckgo.common.test.CoroutineTestRule
import com.duckduckgo.common.test.api.InMemorySharedPreferences
import com.duckduckgo.data.store.api.SharedPreferencesProvider
import com.duckduckgo.mobile.android.app.tracking.AppAdBlocking
import com.duckduckgo.mobile.android.vpn.AppTpVpnFeature
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnRunningState
import com.duckduckgo.mobile.android.vpn.state.VpnStateMonitor.VpnState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class AppAdStoreTest {
    @get:Rule
    val coroutines = CoroutineTestRule()

    private val preferences = InMemorySharedPreferences()
    private val provider = mock<SharedPreferencesProvider>().also {
        whenever(it.getSharedPreferences("dilobra_app_ads", multiprocess = true)).thenReturn(preferences)
    }

    private fun store() = AppAdStore(provider, coroutines.testDispatcherProvider)

    @Test
    fun defaultsOnAndRetainsAppOptOutAcrossMasterSwitchChanges() {
        val ui = store()
        assertTrue(ui.enabled)
        assertTrue(ui.enabledFor("a"))
        ui.setAppEnabled("a", false)
        ui.enabled = false
        val vpn = store()
        assertFalse(vpn.enabled)
        ui.enabled = true
        assertTrue(vpn.enabled)
        assertFalse(vpn.enabledFor("a"))
        assertTrue(vpn.enabledFor("b"))
        ui.setAppEnabled("a", true)
        assertTrue(vpn.enabledFor("a"))
    }

    @Test
    fun appCountsUpdateIndependentlyOfExclusions() = runTest {
        val vpn = store()
        val ui = store()
        ui.snapshots.test {
            assertTrue(awaitItem().counts.isEmpty())
            vpn.record("a")
            assertEquals(mapOf("a" to 1L), awaitItem().counts)
            vpn.record("a")
            assertEquals(mapOf("a" to 2L), awaitItem().counts)
            vpn.record("b")
            assertEquals(mapOf("a" to 2L, "b" to 1L), awaitItem().counts)
            ui.setAppEnabled("a", false)
            assertEquals(AppAdStore.Snapshot(mapOf("a" to 2L, "b" to 1L), setOf("a")), awaitItem())
        }
    }

    @Test
    fun enabledPreferenceDoesNotClaimVpnIsRunning() = runTest {
        val state = MutableStateFlow(VpnState(VpnRunningState.DISABLED))
        val monitor = mock<VpnStateMonitor>()
        whenever(monitor.getStateFlow(AppTpVpnFeature.APPTP_VPN)).thenReturn(state)
        val settings = RealAppAdBlocking(store(), monitor, coroutines.testDispatcherProvider)
        settings.status.test {
            assertEquals(AppAdBlocking.Status(enabled = true, vpnRunning = false), awaitItem())
            state.value = VpnState(VpnRunningState.ENABLED)
            assertEquals(AppAdBlocking.Status(enabled = true, vpnRunning = true), awaitItem())
            settings.setEnabled(false)
            assertEquals(AppAdBlocking.Status(enabled = false, vpnRunning = true), awaitItem())
        }
    }
}
