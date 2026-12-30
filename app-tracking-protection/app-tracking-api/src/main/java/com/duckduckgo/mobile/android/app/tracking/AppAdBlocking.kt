package com.duckduckgo.mobile.android.app.tracking

import com.duckduckgo.navigation.api.GlobalActivityStarter
import kotlinx.coroutines.flow.Flow

/** Enabling the preference alone does not grant Android VPN permission. */
interface AppAdBlocking {
    data class Status(val enabled: Boolean, val vpnRunning: Boolean)

    val status: Flow<Status>
    fun setEnabled(enabled: Boolean)

    data object Settings : GlobalActivityStarter.ActivityParams
}
