package com.duckduckgo.app.onboarding.orchestrator

import com.duckduckgo.app.onboarding.store.OnboardingStore
import com.duckduckgo.duckchat.api.DuckChat
import com.duckduckgo.onboarding.api.LinearOnboardingState
import com.duckduckgo.onboarding.impl.LinearOnboardingOrchestratorImpl
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

class DilobraSetupPlanTest {
    @Test
    fun skippingSetupLeavesSearchPreferencesUntouched() = runTest {
        val chat = mock<DuckChat>()
        val store = mock<OnboardingStore>()
        val orchestrator = LinearOnboardingOrchestratorImpl()
        var skips = 0
        val plan = DilobraSetupPlan(chat, store).buildRootPlan(
            onCompleted = { error("Unexpected completion") },
            onSkipped = { skips++ },
        )

        orchestrator.startPlan(plan)
        verifyNoInteractions(chat, store)
        orchestrator.onEvent(NewUserOnboardingEvent.SkipNewUserOnboardingDevOptionClicked)

        assertTrue(orchestrator.state.value is LinearOnboardingState.Skipped)
        assertEquals(1, skips)
        verifyNoInteractions(chat, store)
    }

    @Test
    fun fiveScreensInOrderThenFinishOnceInSearchMode() = runTest {
        val chat = mock<DuckChat>()
        val store = mock<OnboardingStore>()
        val orchestrator = LinearOnboardingOrchestratorImpl()
        var count = 0
        val plan = DilobraSetupPlan(chat, store).buildRootPlan({ count++ }, { error("Unexpected skip") })
        orchestrator.startPlan(plan)

        fun current() = (orchestrator.state.value as LinearOnboardingState.InProgress).currentStep
        orchestrator.onEvent(DilobraStep.Next(DilobraStep.WELCOME))
        orchestrator.onEvent(DilobraStep.Next(DilobraStep.WELCOME))
        assertEquals(DilobraStep.ENGINE, current())
        orchestrator.onEvent(DilobraStep.Back)
        val expected = listOf(
            DilobraStep.WELCOME,
            DilobraStep.ENGINE,
            DilobraStep.PROTECTION,
            DilobraStep.DEFAULT_BROWSER,
            DilobraStep.SEARCH,
        )
        for (step in expected) {
            assertEquals(step, current())
            assertEquals(0, count)
            orchestrator.onEvent(DilobraStep.Next(step))
        }
        orchestrator.onEvent(DilobraStep.Next(DilobraStep.SEARCH))
        assertTrue(orchestrator.state.value is LinearOnboardingState.Completed)
        assertEquals(1, count)
        verify(chat).setInputScreenUserSetting(false)
        verify(store).storeInputScreenSelection(false)
    }
}
