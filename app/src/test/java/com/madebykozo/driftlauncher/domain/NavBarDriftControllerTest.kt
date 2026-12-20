package com.madebykozo.driftlauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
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
        val initial = controller.initialize(standardBounds, nowMs = 0L)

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

        // Resizing narrower clamps safely while preserving searchOnLeft and minGapPx
        val narrower = standardBounds.copy(containerWidthPx = 700f)
        val resized = controller.initialize(narrower, nowMs = 500L)
        assertTrue(resized.searchOnLeft)
        assertWithinHorizontalMargins(resized.searchCenterX, resized.searchWidth, narrower)
        assertWithinHorizontalMargins(resized.pillCenterX, resized.pillWidth, narrower)
        assertNonOverlapping(resized.searchCenterX, resized.pillCenterX, narrower)
    }

    @Test
    fun step_enforcesHorizontalBoundsAndNonOverlapAcrossHundredsOfSteps() {
        val controller = NavBarDriftController(Random(42))
        controller.initialize(standardBounds, nowMs = 0L)

        var nowMs = 0L
        var prev = controller.currentState()
        var sawShiftWithoutSwap = false
        var sawSwapToRight = false
        var sawSwapBackToLeft = false
        var prevStationarySide = prev.searchOnLeft

        // Simulate 120 seconds in 50ms steps (2,400 steps)
        for (i in 0 until 2_400) {
            nowMs += 50L
            val state = controller.step(
                bounds = standardBounds,
                aggressiveness = 0.85f,
                isPaused = false,
                nowMs = nowMs
            )

            assertTrue("searchCenterX must be finite", state.searchCenterX.isFinite())
            assertTrue("pillCenterX must be finite", state.pillCenterX.isFinite())
            assertWithinHorizontalMargins(state.searchCenterX, state.searchWidth, standardBounds)
            assertWithinHorizontalMargins(state.pillCenterX, state.pillWidth, standardBounds)

            if (!state.isMoving) {
                assertNonOverlapping(state.searchCenterX, state.pillCenterX, standardBounds)
                if (state.searchOnLeft) {
                    assertTrue(state.searchCenterX < state.pillCenterX)
                } else {
                    assertTrue(state.searchCenterX > state.pillCenterX)
                }

                if (prev.isMoving) {
                    if (state.searchOnLeft == prevStationarySide) {
                        sawShiftWithoutSwap = true
                    } else if (!state.searchOnLeft) {
                        sawSwapToRight = true
                    } else {
                        sawSwapBackToLeft = true
                    }
                    prevStationarySide = state.searchOnLeft
                }
            }
            prev = state
        }

        assertTrue("Expected at least one same-side horizontal shift", sawShiftWithoutSwap)
        assertTrue("Expected at least one swap placing search on right", sawSwapToRight)
        assertTrue("Expected at least one swap returning search to left", sawSwapBackToLeft)
    }

    @Test
    fun step_normalHorizontalShiftsMaintainMinGapAtEveryIntermediateFrame() {
        val controller = NavBarDriftController(Random(99))
        controller.initialize(standardBounds, nowMs = 0L)

        var nowMs = 0L
        var verifiedNormalShiftFrames = 0
        var transitionFrames = ArrayList<com.madebykozo.driftlauncher.model.NavBarDriftState>()
        var startSide = true
        var wasMoving = false

        for (i in 0 until 1_500) {
            nowMs += 40L
            val state = controller.step(
                bounds = standardBounds,
                aggressiveness = 0.9f,
                isPaused = false,
                nowMs = nowMs
            )

            if (state.isMoving) {
                if (!wasMoving) {
                    transitionFrames = ArrayList()
                    startSide = state.searchOnLeft
                }
                transitionFrames.add(state)
            } else if (wasMoving) {
                val endSide = state.searchOnLeft
                if (startSide == endSide) {
                    // Normal horizontal shift: every single intermediate frame must obey minGapPx
                    for (frame in transitionFrames) {
                        assertWithinHorizontalMargins(frame.searchCenterX, frame.searchWidth, standardBounds)
                        assertWithinHorizontalMargins(frame.pillCenterX, frame.pillWidth, standardBounds)
                        assertNonOverlapping(frame.searchCenterX, frame.pillCenterX, standardBounds)
                        verifiedNormalShiftFrames++
                    }
                }
            }
            wasMoving = state.isMoving
        }

        assertTrue(
            "Expected multiple intermediate frames of normal shifts to be verified, got $verifiedNormalShiftFrames",
            verifiedNormalShiftFrames > 10
        )
    }

    @Test
    fun step_tightContainerFitsSymmetricallyWithoutOverlap() {
        val tightBounds = NavBarBounds(
            containerWidthPx = 460f,
            searchWidthPx = 144f,
            pillWidthPx = 280f,
            sideMarginPx = 48f,
            minGapPx = 48f
        )
        val controller = NavBarDriftController(Random(3))
        val initial = controller.initialize(tightBounds, nowMs = 0L)

        val dist = abs(initial.pillCenterX - initial.searchCenterX)
        assertTrue(
            "Tight container must still avoid overlap: dist=$dist",
            dist >= (tightBounds.searchWidthPx + tightBounds.pillWidthPx) * 0.5f - 1e-3f
        )
        assertFalse(initial.isMoving)

        val stepped = controller.step(tightBounds, aggressiveness = 1.0f, isPaused = false, nowMs = 20_000L)
        assertFalse(stepped.isMoving)
        val steppedDist = abs(stepped.pillCenterX - stepped.searchCenterX)
        assertTrue(steppedDist >= (tightBounds.searchWidthPx + tightBounds.pillWidthPx) * 0.5f - 1e-3f)
        // Verify symmetric outer margins
        val leftMargin = stepped.searchCenterX - stepped.searchWidth * 0.5f
        val rightMargin = tightBounds.containerWidthPx - (stepped.pillCenterX + stepped.pillWidth * 0.5f)
        assertEquals(leftMargin, rightMargin, 1e-3f)
    }

    @Test
    fun aggressiveness_scalesDwellFrequencyAndTransitionSpeedMonotonically() {
        val controller = NavBarDriftController(Random(1))

        val calmDwell = controller.computeDwellRangeMs(0.0f)
        val midDwell = controller.computeDwellRangeMs(0.5f)
        val highDwell = controller.computeDwellRangeMs(1.0f)
        assertTrue(midDwell.first < calmDwell.first)
        assertTrue(highDwell.first < midDwell.first)
        assertTrue(midDwell.last < calmDwell.last)
        assertTrue(highDwell.last < midDwell.last)

        val calmDur = controller.computeTransitionDurationMs(0.0f)
        val midDur = controller.computeTransitionDurationMs(0.5f)
        val highDur = controller.computeTransitionDurationMs(1.0f)
        assertTrue(midDur < calmDur)
        assertTrue(highDur < midDur)

        // Behavioral check: higher aggressiveness triggers more completed moves over the same window
        val calmMoves = countCompletedMoves(aggressiveness = 0.0f, seed = 77)
        val fastMoves = countCompletedMoves(aggressiveness = 1.0f, seed = 77)
        assertTrue(
            "Higher aggressiveness should trigger more moves (calm=$calmMoves, fast=$fastMoves)",
            fastMoves > calmMoves
        )
    }

    @Test
    fun step_isPausedFreezesPositionImmediatelyAndDelaysNextMoveOnUnpause() {
        val controller = NavBarDriftController(Random(55))
        controller.initialize(standardBounds, nowMs = 0L)

        // Advance until a move is actively in progress
        var nowMs = 0L
        var movingState = controller.currentState()
        while (nowMs < 20_000L) {
            nowMs += 40L
            val state = controller.step(standardBounds, aggressiveness = 0.9f, isPaused = false, nowMs = nowMs)
            if (state.isMoving) {
                nowMs += 80L
                movingState = controller.step(standardBounds, aggressiveness = 0.9f, isPaused = false, nowMs = nowMs)
                break
            }
        }
        assertTrue("Expected controller to be moving before pause", movingState.isMoving)

        // Pause immediately freezes current positions and sets isMoving = false
        nowMs += 20L
        val paused = controller.step(standardBounds, aggressiveness = 0.9f, isPaused = true, nowMs = nowMs)
        assertFalse(paused.isMoving)
        assertEquals(movingState.searchCenterX, paused.searchCenterX, 1e-4f)
        assertEquals(movingState.pillCenterX, paused.pillCenterX, 1e-4f)

        // Remains completely frozen over 20 seconds while paused
        repeat(200) {
            nowMs += 100L
            val s = controller.step(standardBounds, aggressiveness = 1.0f, isPaused = true, nowMs = nowMs)
            assertFalse(s.isMoving)
            assertEquals(paused.searchCenterX, s.searchCenterX, 1e-4f)
            assertEquals(paused.pillCenterX, s.pillCenterX, 1e-4f)
        }

        // Unpausing should NOT jump into motion immediately; it must dwell first
        val unpaused = controller.step(standardBounds, aggressiveness = 1.0f, isPaused = false, nowMs = nowMs + 50L)
        assertFalse("Unpaused controller must dwell before moving again", unpaused.isMoving)
    }

    private fun countCompletedMoves(aggressiveness: Float, seed: Int): Int {
        val controller = NavBarDriftController(Random(seed))
        controller.initialize(standardBounds, nowMs = 0L)
        var nowMs = 0L
        var wasMoving = false
        var completed = 0
        repeat(1_200) {
            nowMs += 50L // 60 seconds total
            val state = controller.step(standardBounds, aggressiveness, isPaused = false, nowMs = nowMs)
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

    private fun assertNonOverlapping(searchCenterX: Float, pillCenterX: Float, bounds: NavBarBounds) {
        val minDist = (bounds.searchWidthPx + bounds.pillWidthPx) * 0.5f + bounds.minGapPx
        val actualDist = abs(pillCenterX - searchCenterX)
        assertTrue(
            "Controls overlap: |pill($pillCenterX) - search($searchCenterX)| = $actualDist < $minDist",
            actualDist >= minDist - 1e-3f
        )
    }
}
