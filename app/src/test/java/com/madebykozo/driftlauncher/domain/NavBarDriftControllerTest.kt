package com.madebykozo.driftlauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class NavBarDriftControllerTest {

    private val standardBounds = NavBarBounds(
        containerWidthPx = 1080f,
        searchWidthPx = 144f,
        pillWidthPx = 280f,
        sideMarginPx = 48f,
        minGapPx = 48f
    )

    @Test
    fun initialize_placesSearchOnLeftAndPillOnRightWithinMarginsAndClampsOnResize() {
        val controller = NavBarDriftController(Random(10))
        val initial = controller.initialize(standardBounds)

        assertTrue(initial.searchOnLeft)
        assertFalse(initial.isMoving)
        assertEquals(standardBounds.sideMarginPx + standardBounds.searchWidthPx * 0.5f, initial.searchCenterX, 1e-3f)
        assertEquals(
            standardBounds.containerWidthPx - standardBounds.sideMarginPx - standardBounds.pillWidthPx * 0.5f,
            initial.pillCenterX,
            1e-3f
        )
        assertEquals(standardBounds.searchWidthPx, initial.searchWidth, 1e-3f)
        assertEquals(standardBounds.pillWidthPx, initial.pillWidth, 1e-3f)

        // Resizing narrower clamps safely while keeping search strictly on left and respecting minGapPx
        val narrower = standardBounds.copy(containerWidthPx = 700f)
        val resized = controller.initialize(narrower)
        assertTrue(resized.searchOnLeft)
        assertWithinHorizontalMargins(resized.searchCenterX, resized.searchWidth, narrower)
        assertWithinHorizontalMargins(resized.pillCenterX, resized.pillWidth, narrower)
        assertSearchStrictlyLeftWithMinGap(resized.searchCenterX, resized.pillCenterX, narrower)
        assertInsideSubtleZones(resized.searchCenterX, resized.pillCenterX, narrower, controller)
    }

    @Test
    fun step_neverSwapsSidesAndKeepsControlsStrictlyInSubtleLeftRightZonesAcrossMaxAggressiveness() {
        val controller = NavBarDriftController(Random(42))
        val initial = controller.initialize(standardBounds)

        val expectedTravelRoom = controller.computeTravelRoomPx(standardBounds)
        assertTrue(
            "Subtle travel room must stay small (<= ${NavBarDriftController.MAX_SUBTLE_DRIFT_PX}px), got $expectedTravelRoom",
            expectedTravelRoom in 1f..NavBarDriftController.MAX_SUBTLE_DRIFT_PX
        )

        var movingFrames = 0
        var minSearchX = initial.searchCenterX
        var maxSearchX = initial.searchCenterX
        var minPillX = initial.pillCenterX
        var maxPillX = initial.pillCenterX

        // Simulate 120 seconds at maximum aggressiveness in 50ms steps (2,400 steps)
        for (i in 0 until 2_400) {
            val state = controller.step(
                deltaMs = 50L,
                bounds = standardBounds,
                aggressiveness = 1.0f,
                isPaused = false
            )

            assertTrue("searchCenterX must be finite", state.searchCenterX.isFinite())
            assertTrue("pillCenterX must be finite", state.pillCenterX.isFinite())
            assertTrue("searchOnLeft must ALWAYS remain true (never swap)", state.searchOnLeft)
            assertWithinHorizontalMargins(state.searchCenterX, state.searchWidth, standardBounds)
            assertWithinHorizontalMargins(state.pillCenterX, state.pillWidth, standardBounds)
            assertSearchStrictlyLeftWithMinGap(state.searchCenterX, state.pillCenterX, standardBounds)
            assertInsideSubtleZones(state.searchCenterX, state.pillCenterX, standardBounds, controller)

            if (state.isMoving) movingFrames++
            minSearchX = min(minSearchX, state.searchCenterX)
            maxSearchX = max(maxSearchX, state.searchCenterX)
            minPillX = min(minPillX, state.pillCenterX)
            maxPillX = max(maxPillX, state.pillCenterX)
        }

        assertTrue("Expected smooth drifting across frames, got $movingFrames", movingFrames > 100)
        val searchSpan = maxSearchX - minSearchX
        val pillSpan = maxPillX - minPillX
        assertTrue("Search should drift subtly (> 2px), got $searchSpan", searchSpan > 2f)
        assertTrue("Pill should drift subtly (> 2px), got $pillSpan", pillSpan > 2f)
        assertTrue(
            "Search drift range ($searchSpan) must not exceed subtle travel room ($expectedTravelRoom)",
            searchSpan <= expectedTravelRoom + 1e-3f
        )
        assertTrue(
            "Pill drift range ($pillSpan) must not exceed subtle travel room ($expectedTravelRoom)",
            pillSpan <= expectedTravelRoom + 1e-3f
        )
    }

    @Test
    fun step_tightContainerFitsSymmetricallyWithoutOverlapAndKeepsSearchOnLeft() {
        val tightBounds = NavBarBounds(
            containerWidthPx = 460f,
            searchWidthPx = 144f,
            pillWidthPx = 280f,
            sideMarginPx = 48f,
            minGapPx = 48f
        )
        val controller = NavBarDriftController(Random(3))
        val initial = controller.initialize(tightBounds)

        assertTrue(initial.searchOnLeft)
        assertTrue(initial.searchCenterX < initial.pillCenterX)
        val dist = abs(initial.pillCenterX - initial.searchCenterX)
        assertTrue(
            "Tight container must still avoid overlap: dist=$dist",
            dist >= (tightBounds.searchWidthPx + tightBounds.pillWidthPx) * 0.5f - 1e-3f
        )
        assertFalse(initial.isMoving)

        val stepped = controller.step(deltaMs = 20_000L, bounds = tightBounds, aggressiveness = 1.0f, isPaused = false)
        assertTrue(stepped.searchOnLeft)
        assertFalse(stepped.isMoving)
        val steppedDist = stepped.pillCenterX - stepped.searchCenterX
        assertTrue(steppedDist >= (tightBounds.searchWidthPx + tightBounds.pillWidthPx) * 0.5f - 1e-3f)
        // Verify symmetric outer margins
        val leftMargin = stepped.searchCenterX - stepped.searchWidth * 0.5f
        val rightMargin = tightBounds.containerWidthPx - (stepped.pillCenterX + stepped.pillWidth * 0.5f)
        assertEquals(leftMargin, rightMargin, 1e-3f)
    }

    @Test
    fun movement_usesSlowCalmTransitionsAndScalesDwellFrequencyGentlyWithAggressiveness() {
        val controller = NavBarDriftController(Random(1))

        // Transition durations stay consistently slow & calm (2200..2600ms)
        val calmDur = controller.computeTransitionDurationMs(0.0f)
        val midDur = controller.computeTransitionDurationMs(0.5f)
        val highDur = controller.computeTransitionDurationMs(1.0f)
        assertTrue("Calm duration must be in 2200..2600ms, got $calmDur", calmDur in 2_200L..2_600L)
        assertTrue("Mid duration must be in 2200..2600ms, got $midDur", midDur in 2_200L..2_600L)
        assertTrue("High duration must be in 2200..2600ms, got $highDur", highDur in 2_200L..2_600L)

        // Dwell intervals scale monotonically with aggressiveness
        val calmDwell = controller.computeDwellRangeMs(0.0f)
        val midDwell = controller.computeDwellRangeMs(0.5f)
        val highDwell = controller.computeDwellRangeMs(1.0f)
        assertTrue(midDwell.first < calmDwell.first)
        assertTrue(highDwell.first < midDwell.first)
        assertTrue(midDwell.last < calmDwell.last)
        assertTrue(highDwell.last < midDwell.last)

        // Behavioral check: higher aggressiveness triggers more completed subtle drifts over the same window
        val calmMoves = countCompletedMoves(aggressiveness = 0.0f, seed = 77)
        val activeMoves = countCompletedMoves(aggressiveness = 1.0f, seed = 77)
        assertTrue(
            "Higher aggressiveness should trigger more subtle drifts (calm=$calmMoves, active=$activeMoves)",
            activeMoves > calmMoves
        )
    }

    @Test
    fun step_pausedMidTransitionFreezesExactStateAndResumesSmoothlyWithoutJump() {
        val controller = NavBarDriftController(Random(55))
        controller.initialize(standardBounds)
        val agg = 0.9f
        val transitionDuration = controller.computeTransitionDurationMs(agg)

        // Advance until a calm drift is actively in progress, then step 400ms into the transition
        var elapsedMs = 0L
        var movingState = controller.currentState()
        while (elapsedMs < 20_000L) {
            elapsedMs += 40L
            val state = controller.step(40L, standardBounds, aggressiveness = agg, isPaused = false)
            if (state.isMoving) {
                movingState = controller.step(400L, standardBounds, aggressiveness = agg, isPaused = false)
                break
            }
        }
        assertTrue("Expected controller to be moving before pause", movingState.isMoving)
        assertTrue(movingState.searchOnLeft)

        // Pause via setPaused(true) and step for 60 simulated seconds: exact coordinates & in-flight state freeze
        assertFalse(controller.isPaused())
        controller.setPaused(true)
        assertTrue(controller.isPaused())

        repeat(200) {
            val s = controller.step(300L, standardBounds, aggressiveness = 1.0f)
            assertTrue("In-flight transition flag must remain frozen while paused", s.isMoving)
            assertTrue(s.searchOnLeft)
            assertEquals(movingState.searchCenterX, s.searchCenterX, 1e-4f)
            assertEquals(movingState.pillCenterX, s.pillCenterX, 1e-4f)
        }

        // Unpause: first frame (deltaMs = 0L) must produce ZERO catch-up jump
        controller.setPaused(false)
        assertFalse(controller.isPaused())
        val resumedZero = controller.step(0L, standardBounds, aggressiveness = agg)
        assertTrue(resumedZero.isMoving)
        assertTrue(resumedZero.searchOnLeft)
        assertEquals(movingState.searchCenterX, resumedZero.searchCenterX, 1e-4f)
        assertEquals(movingState.pillCenterX, resumedZero.pillCenterX, 1e-4f)

        // Next 50ms frame continues smoothly without snapping to end
        val resumedNext = controller.step(50L, standardBounds, aggressiveness = agg)
        assertTrue("Transition should continue smoothly after resume", resumedNext.isMoving)
        assertTrue(resumedNext.searchOnLeft)

        // Stepping remaining transition duration settles cleanly inside subtle zones
        val settled = controller.step((transitionDuration - 450L) + 20L, standardBounds, aggressiveness = agg)
        assertFalse("Transition should complete after remaining unpaused duration", settled.isMoving)
        assertTrue(settled.searchOnLeft)
        assertInsideSubtleZones(settled.searchCenterX, settled.pillCenterX, standardBounds, controller)
    }

    @Test
    fun step_pausedDuringDwellFreezesDwellTimerWithZeroCatchUpJumpOnResume() {
        val controller = NavBarDriftController(Random(61))
        val initial = controller.initialize(standardBounds)
        val agg = 0.5f
        val expectedDwell = controller.computeDwellRangeMs(agg)

        // Advance 1000ms into dwell (well below min dwell)
        var unpausedElapsedMs = 0L
        repeat(20) {
            unpausedElapsedMs += 50L
            val s = controller.step(50L, standardBounds, agg)
            assertFalse(s.isMoving)
        }

        // Pause with explicit isPaused = true for 120 simulated seconds
        repeat(120) {
            val s = controller.step(1_000L, standardBounds, agg, isPaused = true)
            assertFalse(s.isMoving)
            assertEquals(initial.searchCenterX, s.searchCenterX, 1e-4f)
            assertEquals(initial.pillCenterX, s.pillCenterX, 1e-4f)
        }

        // Resuming must NOT jump into motion immediately
        val resumedZero = controller.step(0L, standardBounds, agg, isPaused = false)
        assertFalse("Resuming after pause must not jump immediately into drift", resumedZero.isMoving)
        assertEquals(initial.searchCenterX, resumedZero.searchCenterX, 1e-4f)
        assertEquals(initial.pillCenterX, resumedZero.pillCenterX, 1e-4f)

        // Total unpaused elapsed time until drift starts must match expected dwell range
        var startedAtUnpausedMs = -1L
        while (unpausedElapsedMs <= expectedDwell.last + 200L) {
            unpausedElapsedMs += 50L
            val s = controller.step(50L, standardBounds, agg)
            if (s.isMoving) {
                startedAtUnpausedMs = unpausedElapsedMs
                break
            }
        }
        assertTrue(
            "Dwell timer must stay frozen during pause (startedAt=$startedAtUnpausedMs, expected=$expectedDwell)",
            startedAtUnpausedMs in expectedDwell.first..(expectedDwell.last + 50L)
        )
    }

    @Test
    fun initialize_repeatedWithSameBoundsPreservesExactPositionsInFlightProgressAndDwellTimers() {
        val controllerWithReinit = NavBarDriftController(Random(88))
        val referenceController = NavBarDriftController(Random(88))

        controllerWithReinit.initialize(standardBounds)
        referenceController.initialize(standardBounds)

        var sawMovingReinit = false
        for (tick in 0 until 400) {
            val actual = controllerWithReinit.step(50L, standardBounds, aggressiveness = 0.85f)
            val expected = referenceController.step(50L, standardBounds, aggressiveness = 0.85f)

            if (tick % 9 == 0) {
                val reinited = controllerWithReinit.initialize(standardBounds)
                if (reinited.isMoving) {
                    sawMovingReinit = true
                }
                assertEquals(expected.searchCenterX, reinited.searchCenterX, 1e-4f)
                assertEquals(expected.pillCenterX, reinited.pillCenterX, 1e-4f)
                assertEquals(expected.isMoving, reinited.isMoving)
                assertEquals(expected.searchOnLeft, reinited.searchOnLeft)
            }

            assertEquals(expected.searchCenterX, actual.searchCenterX, 1e-4f)
            assertEquals(expected.pillCenterX, actual.pillCenterX, 1e-4f)
            assertEquals(expected.isMoving, actual.isMoving)
            assertEquals(expected.searchOnLeft, actual.searchOnLeft)
        }

        assertTrue("Expected repeated initialize calls during active drift transitions as well as dwell", sawMovingReinit)
    }

    private fun countCompletedMoves(aggressiveness: Float, seed: Int): Int {
        val controller = NavBarDriftController(Random(seed))
        controller.initialize(standardBounds)
        var wasMoving = false
        var completed = 0
        repeat(1_800) {
            val state = controller.step(50L, standardBounds, aggressiveness, isPaused = false)
            assertTrue(state.searchOnLeft)
            if (wasMoving && !state.isMoving) {
                completed++
            }
            wasMoving = state.isMoving
        }
        return completed
    }

    private fun assertWithinHorizontalMargins(centerX: Float, width: Float, bounds: NavBarBounds) {
        val minCenter = bounds.sideMarginPx + width * 0.5f
        val maxCenter = bounds.containerWidthPx - bounds.sideMarginPx - width * 0.5f
        assertTrue("centerX ($centerX) >= minCenter ($minCenter)", centerX >= minCenter - 1e-3f)
        assertTrue("centerX ($centerX) <= maxCenter ($maxCenter)", centerX <= maxCenter + 1e-3f)
    }

    private fun assertSearchStrictlyLeftWithMinGap(
        searchCenterX: Float,
        pillCenterX: Float,
        bounds: NavBarBounds
    ) {
        val searchRight = searchCenterX + bounds.searchWidthPx * 0.5f
        val pillLeft = pillCenterX - bounds.pillWidthPx * 0.5f
        assertTrue(
            "Search right ($searchRight) + minGap (${bounds.minGapPx}) must be <= pill left ($pillLeft)",
            searchRight + bounds.minGapPx <= pillLeft + 1e-3f
        )
    }

    private fun assertInsideSubtleZones(
        searchCenterX: Float,
        pillCenterX: Float,
        bounds: NavBarBounds,
        controller: NavBarDriftController
    ) {
        val travelRoom = controller.computeTravelRoomPx(bounds)
        val searchAnchor = bounds.sideMarginPx + bounds.searchWidthPx * 0.5f
        val pillAnchor = bounds.containerWidthPx - bounds.sideMarginPx - bounds.pillWidthPx * 0.5f

        assertTrue(
            "Search ($searchCenterX) must stay in left subtle zone [$searchAnchor, ${searchAnchor + travelRoom}]",
            searchCenterX >= searchAnchor - 1e-3f && searchCenterX <= searchAnchor + travelRoom + 1e-3f
        )
        assertTrue(
            "Pill ($pillCenterX) must stay in right subtle zone [${pillAnchor - travelRoom}, $pillAnchor]",
            pillCenterX >= pillAnchor - travelRoom - 1e-3f && pillCenterX <= pillAnchor + 1e-3f
        )
    }
}
