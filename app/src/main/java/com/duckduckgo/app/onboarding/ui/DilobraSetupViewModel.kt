package com.duckduckgo.app.onboarding.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duckduckgo.app.onboarding.orchestrator.DeviceMigrationPlanProvider
import com.duckduckgo.app.onboarding.orchestrator.DilobraStep
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingEvent
import com.duckduckgo.app.onboarding.orchestrator.NewUserOnboardingStepIds
import com.duckduckgo.app.onboarding.orchestrator.PendingOnboardingStarter
import com.duckduckgo.codegen.annotations.ContributesViewModel
import com.duckduckgo.di.scopes.ActivityScope
import com.duckduckgo.onboarding.api.LinearOnboardingEvent
import com.duckduckgo.onboarding.api.LinearOnboardingOrchestrator
import com.duckduckgo.onboarding.api.LinearOnboardingState.InProgress
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@ContributesViewModel(ActivityScope::class)
class DilobraSetupViewModel @Inject constructor(
    private val starter: PendingOnboardingStarter,
    private val orchestrator: LinearOnboardingOrchestrator,
) : ViewModel() {
    data class Page(val step: DilobraStep, val migration: Boolean)
    data class Finish(val query: String?)

    private val current = MutableStateFlow<Page?>(null)
    val page = current.asStateFlow()
    private val finished = Channel<Finish>(Channel.BUFFERED)
    val finish = finished.receiveAsFlow()
    private var busy = false

    fun start(savedStep: Int) {
        if (current.value != null || busy) return
        busy = true
        viewModelScope.launch {
            var state = starter.startPending()
            // Only restore progress when the process (and its in-memory plan) was lost.
            if (state?.currentStep == DilobraStep.WELCOME && savedStep in DilobraStep.entries.indices) {
                repeat(savedStep) {
                    orchestrator.onEvent(DilobraStep.Next(DilobraStep.entries[it]))
                }
                state = orchestrator.state.value as? InProgress
            }
            present(state)
        }
    }

    fun next(
        from: DilobraStep,
        query: String? = null,
        granted: Boolean? = null,
    ) {
        val showing = current.value ?: return
        if (showing.step != from || busy) return
        val event = if (!showing.migration) {
            DilobraStep.Next(from)
        } else {
            when (from) {
                DilobraStep.WELCOME -> NewUserOnboardingEvent.NotificationPermissionFinished(granted)
                DilobraStep.DEFAULT_BROWSER -> NewUserOnboardingEvent.DefaultBrowserPromptFinished(granted == true)
                else -> NewUserOnboardingEvent.ContinueClicked
            }
        }
        send(event, query)
    }

    fun back() {
        if (!busy) send(DilobraStep.Back)
    }

    private fun send(event: LinearOnboardingEvent, query: String? = null) {
        busy = true
        viewModelScope.launch {
            orchestrator.onEvent(event)
            val state = orchestrator.state.value as? InProgress
            if (state == null && current.value?.migration == true) {
                present(starter.startPending())
            } else {
                present(state, query)
            }
        }
    }

    private suspend fun present(state: InProgress?, query: String? = null) {
        if (state == null) {
            finished.send(Finish(query))
            return
        }

        if (state.rootPlanId == DeviceMigrationPlanProvider.MIGRATION_PLAN_ID) {
            when (state.currentStep.id) {
                NewUserOnboardingStepIds.MIGRATION_INTRO_ANIMATION -> {
                    send(NewUserOnboardingEvent.IntroAnimationFinished)
                    return
                }
                NewUserOnboardingStepIds.MIGRATION_NOTIFICATION_PERMISSION -> current.value = Page(DilobraStep.WELCOME, true)
                NewUserOnboardingStepIds.MIGRATION_DEFAULT_BROWSER -> current.value = Page(DilobraStep.DEFAULT_BROWSER, true)
                else -> current.value = Page(DilobraStep.SEARCH, true)
            }
        } else {
            current.value = Page(state.currentStep as DilobraStep, false)
        }
        busy = false
    }
}
