package com.duckduckgo.app.onboarding.orchestrator

import com.duckduckgo.app.onboarding.store.OnboardingStore
import com.duckduckgo.appbuildconfig.api.AppBuildConfig
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.onboarding.api.LinearOnboardingEvent
import com.duckduckgo.onboarding.api.LinearOnboardingHost
import com.duckduckgo.onboarding.api.LinearOnboardingPlan
import com.duckduckgo.onboarding.api.LinearOnboardingStep
import com.duckduckgo.onboarding.api.LinearOnboardingTransition
import javax.inject.Inject

enum class DilobraStep(override val id: String) : LinearOnboardingStep {
    WELCOME("welcome"),
    ENGINE("engine"),
    PROTECTION("protection"),
    DEFAULT_BROWSER("default_browser"),
    SEARCH("search"),
    ;

    override val host = LinearOnboardingHost.OnboardingActivity
    override val precondition: suspend () -> Boolean = { true }
    override val transition: suspend (LinearOnboardingEvent) -> LinearOnboardingTransition = { event ->
        when (event) {
            is Next -> if (event.from == this) LinearOnboardingTransition.Advance else LinearOnboardingTransition.Stay
            Back -> LinearOnboardingTransition.GoBack
            NewUserOnboardingEvent.SkipNewUserOnboardingDevOptionClicked -> LinearOnboardingTransition.AbortPlan
            else -> LinearOnboardingTransition.Stay
        }
    }

    data class Next(val from: DilobraStep) : LinearOnboardingEvent
    data object Back : LinearOnboardingEvent
}

class DilobraSetupPlan @Inject constructor(
    private val appBuildConfig: AppBuildConfig,
    private val duckChat: DuckChat,
    private val onboardingStore: OnboardingStore,
) {
    suspend fun buildRootPlan(onCompleted: suspend () -> Unit, onSkipped: suspend () -> Unit): LinearOnboardingPlan {
        appBuildConfig.isAppReinstall()
        return LinearOnboardingPlan(
            id = NewUserOnboardingPlanProvider.ROOT_PLAN_ID,
            steps = DilobraStep.entries,
            onCompleted = {
                duckChat.setInputScreenUserSetting(enabled = false)
                onboardingStore.storeInputScreenSelection(selected = false)
                onCompleted()
            },
            onSkipped = onSkipped,
        )
    }
}
