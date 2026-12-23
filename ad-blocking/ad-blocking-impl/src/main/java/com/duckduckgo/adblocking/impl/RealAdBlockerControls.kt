package com.duckduckgo.adblocking.impl

import com.duckduckgo.adblocking.api.AdBlockerControls
import com.duckduckgo.adblocking.api.AdBlockerStatus
import com.duckduckgo.adblocking.api.BlockedRequests
import com.duckduckgo.adblocking.impl.domain.AdBlockingState
import com.duckduckgo.adblocking.impl.domain.AdBlockingStatusChecker
import com.duckduckgo.adblocking.impl.store.AdBlockingSessionStore
import com.duckduckgo.di.scopes.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import javax.inject.Inject

@SingleIn(AppScope::class)
class BlockedRequestCounter @Inject constructor() {
    private val counts = MutableStateFlow(BlockedRequests())
    val totals = counts.asStateFlow()

    fun record(kind: String) {
        counts.update {
            when (kind) {
                "script" -> it.copy(scripts = it.scripts + 1)
                "image" -> it.copy(images = it.images + 1)
                "media" -> it.copy(media = it.media + 1)
                else -> it.copy(other = it.other + 1)
            }
        }
    }
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class RealAdBlockerControls @Inject constructor(
    checker: AdBlockingStatusChecker,
    counter: BlockedRequestCounter,
    private val repository: AdBlockingSettingsRepository,
    private val sessionStore: AdBlockingSessionStore,
) : AdBlockerControls {
    override val status: Flow<AdBlockerStatus> = combine(checker.observeState(), counter.totals) { state, counts ->
        AdBlockerStatus(enabled = state is AdBlockingState.Enabled, blocked = counts)
    }

    override suspend fun setEnabled(enabled: Boolean) {
        if (enabled) repository.enable(withPixelConsent = false) else repository.disable()
        sessionStore.clear()
    }
}
