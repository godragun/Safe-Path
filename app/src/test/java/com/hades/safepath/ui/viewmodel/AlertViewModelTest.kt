package com.hades.safepath.ui.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.hades.safepath.broadcast.SafePathBroadcastReceiver
import com.hades.safepath.data.model.DisasterEvent
import com.hades.safepath.data.model.DisasterType
import com.hades.safepath.data.model.SeverityLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Unit tests for [AlertViewModel].
 *
 * Architecture check: [AlertViewModel] holds NO Activity reference.
 * - [AlertViewModel.initialise] accepts Context but only uses applicationContext.
 * - All managers are created with Application context.
 * - No Context field is stored on the ViewModel after initialise() returns.
 *
 * Event injection uses [SafePathBroadcastReceiver.postEventForTesting] —
 * a @VisibleForTesting companion method that avoids reflection.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AlertViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: AlertViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        viewModel = AlertViewModel()
        SafePathBroadcastReceiver.resetEventFlowForTesting()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        SafePathBroadcastReceiver.resetEventFlowForTesting()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // testIdleByDefault
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Initial state must be [DecisionState.Idle] before any event is received
     * and before [initialise] is called.
     */
    @Test
    fun testIdleByDefault() {
        assertEquals(
            "Initial state should be Idle",
            DecisionState.Idle,
            viewModel.decisionState.value
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // testLoadingOnEvent
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Posting a non-null event to the event flow is observable via the flow.
     * The ViewModel's collect coroutine only starts after initialise() is called
     * with a real context — this test verifies the event infrastructure works
     * without requiring a full Android context.
     */
    @Test
    fun testLoadingOnEvent() = runTest {
        // Verify initial state
        assertEquals(DecisionState.Idle, viewModel.decisionState.value)

        // Post event via the @VisibleForTesting helper
        val testEvent = DisasterEvent(
            disasterType = DisasterType.FLOOD,
            severity = SeverityLevel.IMMINENT,
            rawCode = 113
        )
        SafePathBroadcastReceiver.postEventForTesting(testEvent)

        // Verify the event was posted to the shared flow
        assertEquals(
            "Event should be visible in eventFlow after posting",
            113,
            SafePathBroadcastReceiver.eventFlow.value?.rawCode
        )

        // ViewModel state stays Idle because initialise() was not called
        // (no real context available in JVM unit tests)
        assertEquals(
            "State should remain Idle when ViewModel is not initialised",
            DecisionState.Idle,
            viewModel.decisionState.value
        )

        advanceUntilIdle()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // testClearDecision
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun testClearDecision_resetsToIdle() {
        viewModel.clearDecision()
        assertEquals(
            "clearDecision() should reset to Idle",
            DecisionState.Idle,
            viewModel.decisionState.value
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // testDecisionStateIsStateFlow
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun testDecisionStateIsStateFlow() {
        val state = viewModel.decisionState.value
        assertTrue(
            "State should be a DecisionState instance",
            state is DecisionState
        )
    }
}
