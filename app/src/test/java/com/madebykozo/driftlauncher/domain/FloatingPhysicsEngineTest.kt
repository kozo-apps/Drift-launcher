package com.madebykozo.driftlauncher.domain

import com.madebykozo.driftlauncher.model.GridAppState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class FloatingPhysicsEngineTest {

    // 3x density phone screen: 1080x2400, sparse 48dp -> 144px dot grid, 92dp -> 276px outer shape
    private val standardBounds = ArenaBounds(
        widthPx = 1080f,
        heightPx = 2400f,
        topExclusionPx = 240f,
        bottomExclusionPx = 320f,
        iconSizePx = 276f,
        gridSpacingPx = 144f,
        paddingPx = 24f
    )

    @Test
    fun syncApps_capsAtSixDistinctPackagesSnapsToGridAndRetainsExistingCell() {
        val engine = FloatingPhysicsEngine(Random(42))
        val packages = listOf(
            "com.app.one",
            "com.app.two",
            "com.app.one", // duplicate
            "   ",         // blank ignored
            "com.app.three",
            "com.app.four",
            "com.app.five",
            "com.app.six",
            "com.app.seven",
            "com.app.eight"
        )

        val initial = engine.syncApps(packages, standardBounds, nowMs = 1_000L)
        assertEquals(FloatingPhysicsEngine.MAX_FLOATING_APPS, initial.size)
        assertEquals(
            listOf(
                "com.app.one",
                "com.app.two",
                "com.app.three",
                "com.app.four",
                "com.app.five",
                "com.app.six"
            ),
            initial.map { it.packageName }
        )

        // Verify exact grid dot alignment and non-overlap for every spawned app on sparse 48dp grid
        for (state in initial) {
            assertFalse(state.isMoving)
            assertFalse(state.isHeld)
            assertAlignedToGridCell(state.gridCol, state.gridRow, state.currentX, state.currentY, standardBounds)
            assertInsideExclusionBounds(state.currentX, state.currentY, standardBounds)
        }
        assertAllPairwiseNonOverlapping(initial, standardBounds)

        // Existing app retains its exact cell on resync
        val firstOne = initial.first { it.packageName == "com.app.one" }
        val resynced = engine.syncApps(
            listOf("com.app.one", "com.app.new"),
            standardBounds,
            nowMs = 1_500L
        )
        assertEquals(2, resynced.size)
        val retainedOne = resynced.first { it.packageName == "com.app.one" }
        assertEquals(firstOne.gridCol, retainedOne.gridCol)
        assertEquals(firstOne.gridRow, retainedOne.gridRow)
        assertEquals(firstOne.currentX, retainedOne.currentX, 1e-4f)
        assertEquals(firstOne.currentY, retainedOne.currentY, 1e-4f)
        assertAllPairwiseNonOverlapping(resynced, standardBounds)
    }

    @Test
    fun step_maintainsBoundsExclusionZonesGridSnappingAndNonOverlapOnSparseGrid() {
        val engine = FloatingPhysicsEngine(Random(7))
        val packages = (1..6).map { "com.test.app$it" }
        engine.syncApps(packages, standardBounds, nowMs = 0L)

        val usage = mapOf(
            "com.test.app1" to 0L,
            "com.test.app2" to 15 * 60_000L,
            "com.test.app3" to 45 * 60_000L,
            "com.test.app4" to 90 * 60_000L,
            "com.test.app5" to 120 * 60_000L,
            "com.test.app6" to 30 * 60_000L
        )

        var nowMs = 0L
        val dtVariants = floatArrayOf(0.016f, 0.033f, 0.05f, -0.02f, Float.NaN)
        val movedPackages = HashSet<String>()
        val initialCells = engine.currentStates().associate { it.packageName to (it.gridCol to it.gridRow) }

        // Simulate 45 seconds in 50ms steps (900 steps)
        for (i in 0 until 900) {
            nowMs += 50L
            val dt = dtVariants[i % dtVariants.size]
            val states = engine.step(
                dtSeconds = dt,
                bounds = standardBounds,
                aggressiveness = 0.85f,
                usageMillisByPackage = usage,
                nowMs = nowMs
            )

            assertEquals(6, states.size)
            for (state in states) {
                assertTrue("currentX must be finite", state.currentX.isFinite())
                assertTrue("currentY must be finite", state.currentY.isFinite())
                assertInsideExclusionBounds(state.currentX, state.currentY, standardBounds)
                assertTrue(
                    "Anchor cell (${state.gridCol}, ${state.gridRow}) must be valid",
                    standardBounds.isCellValid(state.gridCol, state.gridRow)
                )
                if (!state.isMoving) {
                    assertAlignedToGridCell(
                        state.gridCol,
                        state.gridRow,
                        state.currentX,
                        state.currentY,
                        standardBounds
                    )
                }
                if (initialCells[state.packageName] != (state.gridCol to state.gridRow)) {
                    movedPackages.add(state.packageName)
                }
            }

            // Verify both anchor cells AND live interpolated positions never overlap (92dp outer shapes)
            assertAllPairwiseNonOverlapping(states, standardBounds)
        }

        assertTrue(
            "Expected all 6 apps to hop to new cells over 45s on sparse 48dp grid, moved=${movedPackages.size}",
            movedPackages.size == 6
        )
    }

    @Test
    fun step_dwellThenMoveCalmSlowGlideAndSettlesOnTargetCell() {
        val engine = FloatingPhysicsEngine(Random(11))
        val initial = engine.syncApps(listOf("com.dwell.app"), standardBounds, nowMs = 1_000L).first()
        assertFalse(initial.isMoving)

        val agg = 0.5f
        val usageMs = 30 * 60_000L
        val expectedDwell = engine.computeDwellRangeMs(agg, usageMs)
        val expectedDuration = engine.computeTransitionDurationMs(agg, usageMs)
        assertTrue(
            "Transition duration must be slow and calm (1800..2600ms), got $expectedDuration",
            expectedDuration in 1_800L..2_600L
        )
        val usageMap = mapOf("com.dwell.app" to usageMs)

        // Remains stationary during minimum dwell period
        var nowMs = 1_000L
        while (nowMs < 1_000L + expectedDwell.first - 50L) {
            nowMs += 100L
            val s = engine.step(0.1f, standardBounds, agg, usageMap, nowMs).first()
            assertFalse("Should remain stationary during dwell at nowMs=$nowMs", s.isMoving)
            assertEquals(initial.gridCol, s.gridCol)
            assertEquals(initial.gridRow, s.gridRow)
            assertEquals(initial.currentX, s.currentX, 1e-4f)
            assertEquals(initial.currentY, s.currentY, 1e-4f)
        }

        // Advance until transition begins
        var moveStartMs = -1L
        var movingState = initial
        while (nowMs <= 1_000L + expectedDwell.last + 200L) {
            nowMs += 20L
            val s = engine.step(0.02f, standardBounds, agg, usageMap, nowMs).first()
            if (s.isMoving) {
                moveStartMs = nowMs
                movingState = s
                break
            }
        }
        assertTrue("Expected app to start moving after dwell expiry", moveStartMs > 0L)
        assertTrue(
            "Target cell should differ from initial cell",
            movingState.gridCol != initial.gridCol || movingState.gridRow != initial.gridRow
        )

        val targetX = standardBounds.cellTopLeftX(movingState.gridCol)
        val targetY = standardBounds.cellTopLeftY(movingState.gridRow)

        // Mid-transition should smoothly ease through exact midpoint
        val midMs = moveStartMs + expectedDuration / 2L
        val midState = engine.step(0.016f, standardBounds, agg, usageMap, midMs).first()
        assertTrue("Expected isMoving=true mid-transition", midState.isMoving)
        val expectedMidX = (initial.currentX + targetX) * 0.5f
        val expectedMidY = (initial.currentY + targetY) * 0.5f
        assertEquals(expectedMidX, midState.currentX, 5f)
        assertEquals(expectedMidY, midState.currentY, 5f)

        // Upon completion, snaps cleanly to target cell and becomes stationary
        val endMs = moveStartMs + expectedDuration + 10L
        val endState = engine.step(0.016f, standardBounds, agg, usageMap, endMs).first()
        assertFalse("Expected isMoving=false after transition completes", endState.isMoving)
        assertEquals(targetX, endState.currentX, 1e-4f)
        assertEquals(targetY, endState.currentY, 1e-4f)
    }

    @Test
    fun transitionDuration_staysConstantAndSlowWhileFrequencyAndHopDistanceScaleMonotonically() {
        val engine = FloatingPhysicsEngine(Random(1))

        // 1. Transition duration MUST stay constant and slow (1800..2600ms) across ALL settings
        val durationSamples = listOf(
            engine.computeTransitionDurationMs(0.0f, 0L),
            engine.computeTransitionDurationMs(0.5f, 0L),
            engine.computeTransitionDurationMs(1.0f, 0L),
            engine.computeTransitionDurationMs(0.5f, 30 * 60_000L),
            engine.computeTransitionDurationMs(0.5f, 120 * 60_000L),
            engine.computeTransitionDurationMs(1.0f, 300 * 60_000L),
            engine.computeTransitionDurationMs(-3f, -10_000L),
            engine.computeTransitionDurationMs(5f, 999 * 60_000L)
        )
        val constantDuration = durationSamples.first()
        assertTrue(
            "Glide transition duration must be strictly inside 1800..2600ms, got $constantDuration",
            constantDuration in 1_800L..2_600L
        )
        for (sample in durationSamples) {
            assertEquals("Glide speed must never speed up with aggressiveness or usage", constantDuration, sample)
        }

        // 2. Dwell frequency & hop distance scale monotonically with aggressiveness (usage fixed at 0)
        val dwellLowAgg = engine.computeDwellRangeMs(0.0f, 0L)
        val dwellMidAgg = engine.computeDwellRangeMs(0.5f, 0L)
        val dwellHighAgg = engine.computeDwellRangeMs(1.0f, 0L)
        assertTrue(dwellMidAgg.first < dwellLowAgg.first)
        assertTrue(dwellHighAgg.first < dwellMidAgg.first)
        assertTrue(dwellMidAgg.last < dwellLowAgg.last)
        assertTrue(dwellHighAgg.last < dwellMidAgg.last)

        val hopLowAgg = engine.computeMaxHopCells(0.0f, 0L)
        val hopMidAgg = engine.computeMaxHopCells(0.5f, 0L)
        val hopHighAgg = engine.computeMaxHopCells(1.0f, 0L)
        assertTrue(hopMidAgg > hopLowAgg)
        assertTrue(hopHighAgg > hopMidAgg)

        // 3. Dwell frequency & hop distance scale monotonically with usageMillis (aggressiveness fixed at 0.5)
        val dwellZeroUsage = engine.computeDwellRangeMs(0.5f, 0L)
        val dwellMidUsage = engine.computeDwellRangeMs(0.5f, 30 * 60_000L)
        val dwellHighUsage = engine.computeDwellRangeMs(0.5f, 120 * 60_000L)
        assertTrue(dwellMidUsage.first < dwellZeroUsage.first)
        assertTrue(dwellHighUsage.first < dwellMidUsage.first)
        assertTrue(dwellMidUsage.last < dwellZeroUsage.last)
        assertTrue(dwellHighUsage.last < dwellMidUsage.last)

        val hopZeroUsage = engine.computeMaxHopCells(0.5f, 0L)
        val hopMidUsage = engine.computeMaxHopCells(0.5f, 30 * 60_000L)
        val hopHighUsage = engine.computeMaxHopCells(0.5f, 180 * 60_000L)
        assertTrue(hopMidUsage >= hopZeroUsage)
        assertTrue(hopHighUsage > hopZeroUsage)

        // 4. Calibrated bounds on sparse 48dp grid and input clamping
        assertEquals(7_000L, dwellLowAgg.first)
        assertEquals(13_000L, dwellLowAgg.last)
        assertEquals(1, hopLowAgg)

        val intenseDwell = engine.computeDwellRangeMs(1.0f, 300 * 60_000L)
        val intenseHop = engine.computeMaxHopCells(1.0f, 300 * 60_000L)
        assertTrue(intenseDwell.first in 1_600L..2_400L)
        assertTrue(intenseDwell.last in 3_400L..4_500L)
        assertTrue("Expected intense hop calibrated to 4..5 cells on sparse grid, got $intenseHop", intenseHop in 4..5)

        assertEquals(
            engine.computeDwellRangeMs(0f, 0L),
            engine.computeDwellRangeMs(-3f, -10_000L)
        )
        assertEquals(
            engine.computeMaxHopCells(0f, 0L),
            engine.computeMaxHopCells(-3f, -10_000L)
        )
    }

    @Test
    fun shouldEvade_andEvadeProbability_obeyThresholdAndScaleWithUsageAndAggressiveness() {
        val engine = FloatingPhysicsEngine(Random(1))

        assertFalse(engine.shouldEvade(aggressiveness = 0f, usageMillis = 120 * 60_000L))
        assertFalse(engine.shouldEvade(aggressiveness = 1f, usageMillis = 0L))
        assertFalse(engine.shouldEvade(aggressiveness = 0.5f, usageMillis = 10 * 60_000L))
        assertTrue(engine.shouldEvade(aggressiveness = 0.5f, usageMillis = 20 * 60_000L))
        assertTrue(engine.shouldEvade(aggressiveness = 1.0f, usageMillis = 10 * 60_000L))

        // Probability is 0 below threshold and increases cleanly with usage * aggressiveness
        assertEquals(0f, engine.computeEvadeProbability(0.5f, 10 * 60_000L), 1e-4f)
        val probAtThreshold = engine.computeEvadeProbability(0.5f, 20 * 60_000L)
        val probMid = engine.computeEvadeProbability(0.5f, 40 * 60_000L)
        val probHigh = engine.computeEvadeProbability(0.8f, 45 * 60_000L)
        assertTrue("Expected positive probability at threshold, got $probAtThreshold", probAtThreshold > 0.3f)
        assertTrue("Expected higher probability at higher usage ($probMid > $probAtThreshold)", probMid > probAtThreshold)
        assertTrue("Expected higher probability at higher score ($probHigh > $probMid)", probHigh > probMid)
        assertEquals(1f, probHigh, 1e-4f)
    }

    @Test
    fun onPointerTouch_nonEvadingAppTriggersShakeAndReturnsFalse() {
        val engine = FloatingPhysicsEngine(Random(5))
        val initial = engine.syncApps(listOf("com.calm.app"), standardBounds, nowMs = 1_000L).first()

        val evaded = engine.onPointerTouch(
            packageName = "com.calm.app",
            pointerX = initial.currentX + standardBounds.iconSizePx * 0.5f,
            pointerY = initial.currentY + standardBounds.iconSizePx * 0.5f,
            bounds = standardBounds,
            aggressiveness = 0.2f,
            usageMillis = 2 * 60_000L,
            nowMs = 5_000L
        )

        assertFalse(evaded)
        val after = engine.currentStates().first()
        assertEquals(5_000L, after.shakeTrigger)
        assertFalse(after.isMoving)
        assertEquals(initial.gridCol, after.gridCol)
        assertEquals(initial.gridRow, after.gridRow)
    }

    @Test
    fun onPointerTouch_evadesFarAwayEnforcesCooldownReachabilityCapAndReset() {
        val engine = FloatingPhysicsEngine(Random(123))
        engine.syncApps(listOf("com.sticky.app"), standardBounds, nowMs = 1_000L)

        assertTrue(
            "Evade transition should be calm yet noticeable (500..1000ms)",
            FloatingPhysicsEngine.EVADE_TRANSITION_DURATION_MS in 500L..1_000L
        )
        assertTrue(
            "Evade cooldown should exceed evade transition duration",
            FloatingPhysicsEngine.EVADE_COOLDOWN_MS > FloatingPhysicsEngine.EVADE_TRANSITION_DURATION_MS
        )

        val highUsageMs = 45 * 60_000L
        val halfIcon = standardBounds.iconSizePx * 0.5f
        var nowMs = 1_000L

        for (attempt in 1..FloatingPhysicsEngine.MAX_CONSECUTIVE_EVADES) {
            val before = engine.currentStates().first()
            val pointerX = before.currentX + halfIcon - 12f
            val pointerY = before.currentY + halfIcon - 8f
            val beforeDist = hypot(before.currentX + halfIcon - pointerX, before.currentY + halfIcon - pointerY)

            val evaded = engine.onPointerTouch(
                packageName = "com.sticky.app",
                pointerX = pointerX,
                pointerY = pointerY,
                bounds = standardBounds,
                aggressiveness = 0.8f,
                usageMillis = highUsageMs,
                nowMs = nowMs
            )

            assertTrue("Attempt $attempt should evade", evaded)
            val rightAfter = engine.currentStates().first()
            assertTrue("Evade should trigger smooth dodge transition", rightAfter.isMoving)
            assertEquals(FloatingPhysicsEngine.EVADE_COOLDOWN_MS, rightAfter.evasionCooldownMs)

            // Touching during cooldown must NOT evade
            val duringCooldown = engine.onPointerTouch(
                packageName = "com.sticky.app",
                pointerX = pointerX,
                pointerY = pointerY,
                bounds = standardBounds,
                aggressiveness = 0.8f,
                usageMillis = highUsageMs,
                nowMs = nowMs + 150L
            )
            assertFalse("Should respect evade cooldown", duringCooldown)

            // Step through the calm evasive hop to land on the new grid cell
            val landed = engine.step(
                dtSeconds = 0.016f,
                bounds = standardBounds,
                aggressiveness = 0.8f,
                usageMillisByPackage = mapOf("com.sticky.app" to highUsageMs),
                nowMs = nowMs + FloatingPhysicsEngine.EVADE_TRANSITION_DURATION_MS + 10L
            ).first()

            assertFalse("Evade transition should finish cleanly", landed.isMoving)
            assertTrue("Cooldown should remain positive after landing", landed.evasionCooldownMs > 0L)
            assertAlignedToGridCell(landed.gridCol, landed.gridRow, landed.currentX, landed.currentY, standardBounds)
            assertInsideExclusionBounds(landed.currentX, landed.currentY, standardBounds)

            val afterDist = hypot(landed.currentX + halfIcon - pointerX, landed.currentY + halfIcon - pointerY)
            assertTrue(
                "Icon should jump far away from pointer (before=$beforeDist, after=$afterDist)",
                afterDist > beforeDist + standardBounds.iconSizePx * 0.75f
            )

            // Advance past cooldown for the next touch attempt
            nowMs += FloatingPhysicsEngine.EVADE_COOLDOWN_MS + 50L
        }

        // Fourth attempt within EVADE_WINDOW_MS must allow user to catch the app
        val caughtBefore = engine.currentStates().first()
        val fourthEvaded = engine.onPointerTouch(
            packageName = "com.sticky.app",
            pointerX = caughtBefore.currentX + halfIcon,
            pointerY = caughtBefore.currentY + halfIcon,
            bounds = standardBounds,
            aggressiveness = 0.8f,
            usageMillis = highUsageMs,
            nowMs = nowMs
        )
        assertFalse("Should be catchable after max consecutive evades", fourthEvaded)
        assertEquals(nowMs, engine.currentStates().first().shakeTrigger)

        // After EVADE_WINDOW_MS elapses, evasive behavior resets
        val afterWindowMs = nowMs + FloatingPhysicsEngine.EVADE_WINDOW_MS + 100L
        val beforeReset = engine.currentStates().first()
        val evadedAfterReset = engine.onPointerTouch(
            packageName = "com.sticky.app",
            pointerX = beforeReset.currentX + halfIcon,
            pointerY = beforeReset.currentY + halfIcon,
            bounds = standardBounds,
            aggressiveness = 0.8f,
            usageMillis = highUsageMs,
            nowMs = afterWindowMs
        )
        assertTrue("Should evade again after evade window resets", evadedAfterReset)
    }

    @Test
    fun setHeld_freezesPositionPreventsHopsAndEvadesAndSettlesCleanlyOnRelease() {
        val engine = FloatingPhysicsEngine(Random(33))
        val initial = engine.syncApps(listOf("com.held.app"), standardBounds, nowMs = 0L).first()
        val usageMap = mapOf("com.held.app" to 90 * 60_000L)

        // Advance until the app begins moving so we can also test mid-hop hold interruption
        var nowMs = 0L
        var midHop = initial
        while (nowMs < 15_000L) {
            nowMs += 25L
            val state = engine.step(0.025f, standardBounds, 0.9f, usageMap, nowMs).first()
            if (state.isMoving) {
                // Step partway into the slow 2.2s glide
                nowMs += 400L
                midHop = engine.step(0.4f, standardBounds, 0.9f, usageMap, nowMs).first()
                break
            }
        }
        assertTrue("Expected app to be mid-hop before holding", midHop.isMoving)

        // Hold the app: immediately pauses movement and freezes coordinates
        val heldState = engine.setHeld("com.held.app", held = true, nowMs = nowMs).first()
        assertTrue(heldState.isHeld)
        assertFalse(heldState.isMoving)
        assertEquals(midHop.currentX, heldState.currentX, 1e-4f)
        assertEquals(midHop.currentY, heldState.currentY, 1e-4f)

        // Step for 20 seconds while held: position and cell remain completely frozen
        repeat(200) {
            nowMs += 100L
            val s = engine.step(0.1f, standardBounds, 1.0f, usageMap, nowMs).first()
            assertTrue(s.isHeld)
            assertFalse(s.isMoving)
            assertEquals(heldState.currentX, s.currentX, 1e-4f)
            assertEquals(heldState.currentY, s.currentY, 1e-4f)
            assertEquals(heldState.gridCol, s.gridCol)
            assertEquals(heldState.gridRow, s.gridRow)
        }

        // Pointer touch while held must NOT evade
        val evadedWhileHeld = engine.onPointerTouch(
            packageName = "com.held.app",
            pointerX = heldState.currentX + standardBounds.iconSizePx * 0.5f,
            pointerY = heldState.currentY + standardBounds.iconSizePx * 0.5f,
            bounds = standardBounds,
            aggressiveness = 1.0f,
            usageMillis = 90 * 60_000L,
            nowMs = nowMs
        )
        assertFalse("Held app must not evade", evadedWhileHeld)

        // Release: snaps cleanly onto its anchor grid cell and does NOT immediately hop
        val released = engine.setHeld("com.held.app", held = false, nowMs = nowMs).first()
        assertFalse(released.isHeld)
        assertFalse(released.isMoving)
        assertAlignedToGridCell(
            released.gridCol,
            released.gridRow,
            released.currentX,
            released.currentY,
            standardBounds
        )

        val rightAfterRelease = engine.step(0.016f, standardBounds, 1.0f, usageMap, nowMs + 50L).first()
        assertFalse("Released app must dwell before hopping again", rightAfterRelease.isMoving)
        assertEquals(released.gridCol, rightAfterRelease.gridCol)
        assertEquals(released.gridRow, rightAfterRelease.gridRow)
    }

    private fun assertAlignedToGridCell(
        col: Int,
        row: Int,
        x: Float,
        y: Float,
        bounds: ArenaBounds
    ) {
        val expectedX = (col + 0.5f) * bounds.gridSpacingPx - bounds.iconSizePx * 0.5f
        val expectedY = (row + 0.5f) * bounds.gridSpacingPx - bounds.iconSizePx * 0.5f
        assertEquals("currentX must align to grid dot col=$col", expectedX, x, 1e-3f)
        assertEquals("currentY must align to grid dot row=$row", expectedY, y, 1e-3f)
    }

    private fun assertInsideExclusionBounds(x: Float, y: Float, bounds: ArenaBounds) {
        assertTrue("x ($x) >= padding (${bounds.paddingPx})", x >= bounds.paddingPx - 1e-3f)
        assertTrue(
            "x + icon (${x + bounds.iconSizePx}) <= width - padding (${bounds.widthPx - bounds.paddingPx})",
            x + bounds.iconSizePx <= bounds.widthPx - bounds.paddingPx + 1e-3f
        )
        assertTrue(
            "y ($y) >= topExclusion + padding (${bounds.topExclusionPx + bounds.paddingPx})",
            y >= bounds.topExclusionPx + bounds.paddingPx - 1e-3f
        )
        assertTrue(
            "y + icon (${y + bounds.iconSizePx}) <= height - bottomExclusion - padding",
            y + bounds.iconSizePx <= bounds.heightPx - bounds.bottomExclusionPx - bounds.paddingPx + 1e-3f
        )
    }

    private fun assertAllPairwiseNonOverlapping(
        states: List<GridAppState>,
        bounds: ArenaBounds
    ) {
        val minCenterDist = bounds.iconSizePx * FloatingPhysicsEngine.MIN_SEPARATION_MULTIPLIER
        for (i in 0 until states.size) {
            for (j in i + 1 until states.size) {
                val a = states[i]
                val b = states[j]
                assertNotEquals(
                    "Apps ${a.packageName} and ${b.packageName} must never share a grid cell",
                    a.gridCol to a.gridRow,
                    b.gridCol to b.gridRow
                )
                val cellCenterDist = hypot(
                    (a.gridCol - b.gridCol) * bounds.gridSpacingPx,
                    (a.gridRow - b.gridRow) * bounds.gridSpacingPx
                )
                assertTrue(
                    "Anchor cells for ${a.packageName} & ${b.packageName} too close: $cellCenterDist < $minCenterDist",
                    cellCenterDist >= minCenterDist - 1e-3f
                )
                val liveCenterDist = hypot(a.currentX - b.currentX, a.currentY - b.currentY)
                assertTrue(
                    "Live icons for ${a.packageName} & ${b.packageName} overlap: $liveCenterDist < $minCenterDist",
                    liveCenterDist >= minCenterDist - 1e-2f
                )
            }
        }
    }
}
