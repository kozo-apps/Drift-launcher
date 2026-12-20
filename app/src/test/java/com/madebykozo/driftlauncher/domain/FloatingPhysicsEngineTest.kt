package com.madebykozo.driftlauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class FloatingPhysicsEngineTest {

    private val standardBounds = ArenaBounds(
        widthPx = 1080f,
        heightPx = 2200f,
        topExclusionPx = 240f,
        bottomExclusionPx = 320f,
        iconSizePx = 144f,
        paddingPx = 24f
    )

    @Test
    fun syncApps_capsAtSixDistinctPackagesAndRetainsExistingState() {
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

        val initial = engine.syncApps(packages, standardBounds)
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

        val firstOne = initial.first { it.packageName == "com.app.one" }
        val resynced = engine.syncApps(
            listOf("com.app.one", "com.app.new"),
            standardBounds
        )
        assertEquals(2, resynced.size)
        val retainedOne = resynced.first { it.packageName == "com.app.one" }
        assertEquals(firstOne.x, retainedOne.x, 1e-4f)
        assertEquals(firstOne.y, retainedOne.y, 1e-4f)
    }

    @Test
    fun step_keepsAllIconsStrictlyWithinPlayableArenaAndExclusionZones() {
        val engine = FloatingPhysicsEngine(Random(7))
        val packages = (1..6).map { "com.test.app$it" }
        engine.syncApps(packages, standardBounds)

        val usage = mapOf(
            "com.test.app1" to 0L,
            "com.test.app2" to 15 * 60_000L,
            "com.test.app3" to 45 * 60_000L,
            "com.test.app4" to 90 * 60_000L,
            "com.test.app5" to 120 * 60_000L,
            "com.test.app6" to 30 * 60_000L
        )

        var nowMs = 1_000L
        val dtVariants = floatArrayOf(0.016f, 0.033f, 0.25f, -0.02f, Float.NaN)
        for (i in 0 until 300) {
            val dt = dtVariants[i % dtVariants.size]
            val states = engine.step(
                dtSeconds = dt,
                bounds = standardBounds,
                aggressiveness = 0.9f,
                usageMillisByPackage = usage,
                nowMs = nowMs
            )
            nowMs += 32L

            assertEquals(6, states.size)
            for (state in states) {
                assertTrue("x finite", state.x.isFinite())
                assertTrue("y finite", state.y.isFinite())
                assertTrue(
                    "x (${state.x}) must be >= minX (${standardBounds.minX})",
                    state.x >= standardBounds.minX
                )
                assertTrue(
                    "x (${state.x}) must be <= maxX (${standardBounds.maxX})",
                    state.x <= standardBounds.maxX
                )
                assertTrue(
                    "y (${state.y}) must be >= minY (${standardBounds.minY})",
                    state.y >= standardBounds.minY
                )
                assertTrue(
                    "y (${state.y}) must be <= maxY (${standardBounds.maxY})",
                    state.y <= standardBounds.maxY
                )
                // Explicitly confirm icon never intrudes into top or bottom exclusion zones
                assertTrue(state.y >= standardBounds.topExclusionPx + standardBounds.paddingPx)
                assertTrue(
                    state.y + standardBounds.iconSizePx <=
                        standardBounds.heightPx - standardBounds.bottomExclusionPx - standardBounds.paddingPx + 1e-3f
                )
            }
        }
    }

    @Test
    fun step_repelsOverlappingIconsApart() {
        // Start with tight bounds that force two icons onto the exact same point,
        // then expand to standard bounds and verify repulsion pushes them apart.
        val engine = FloatingPhysicsEngine(Random(99))
        val tinyBounds = ArenaBounds(
            widthPx = 192f,
            heightPx = 192f,
            topExclusionPx = 0f,
            bottomExclusionPx = 0f,
            iconSizePx = 144f,
            paddingPx = 24f
        )
        val initial = engine.syncApps(listOf("com.a", "com.b"), tinyBounds)
        val initialDist = hypot(initial[1].x - initial[0].x, initial[1].y - initial[0].y)
        assertEquals(0f, initialDist, 1e-4f)

        // Move into spacious arena while keeping both icons at the same starting spot
        val synced = engine.syncApps(listOf("com.a", "com.b"), standardBounds)
        assertEquals(0f, hypot(synced[1].x - synced[0].x, synced[1].y - synced[0].y), 1e-4f)

        var nowMs = 1_000L
        var states = synced
        repeat(30) {
            states = engine.step(
                dtSeconds = 0.016f,
                bounds = standardBounds,
                aggressiveness = 0.5f,
                usageMillisByPackage = emptyMap(),
                nowMs = nowMs
            )
            nowMs += 16L
        }

        val separatedDist = hypot(states[1].x - states[0].x, states[1].y - states[0].y)
        assertTrue(
            "Expected overlapping icons to separate beyond icon size, got $separatedDist",
            separatedDist > standardBounds.iconSizePx
        )
    }

    @Test
    fun computeSpeedMultiplier_scalesMonotonicallyWithAggressivenessAndUsage() {
        val engine = FloatingPhysicsEngine(Random(1))

        val lowAggLowUsage = engine.computeSpeedMultiplier(0.1f, 0L)
        val midAggLowUsage = engine.computeSpeedMultiplier(0.5f, 0L)
        val highAggLowUsage = engine.computeSpeedMultiplier(1.0f, 0L)

        assertTrue(midAggLowUsage > lowAggLowUsage)
        assertTrue(highAggLowUsage > midAggLowUsage)

        val agg05Zero = engine.computeSpeedMultiplier(0.5f, 0L)
        val agg05Mid = engine.computeSpeedMultiplier(0.5f, 20 * 60_000L)
        val agg05High = engine.computeSpeedMultiplier(0.5f, 60 * 60_000L)

        assertTrue(agg05Mid > agg05Zero)
        assertTrue(agg05High > agg05Mid)

        // Clamping extreme values stays bounded
        val clampedHigh = engine.computeSpeedMultiplier(5.0f, 10_000 * 60_000L)
        assertTrue(clampedHigh <= FloatingPhysicsEngine.MAX_SPEED_MULTIPLIER)
        val clampedLow = engine.computeSpeedMultiplier(-2.0f, -5_000L)
        assertEquals(engine.computeSpeedMultiplier(0f, 0L), clampedLow, 1e-5f)
    }

    @Test
    fun shouldEvade_obeysAggressivenessAndUsageThreshold() {
        val engine = FloatingPhysicsEngine(Random(1))

        assertFalse(engine.shouldEvade(aggressiveness = 0f, usageMillis = 120 * 60_000L))
        assertFalse(engine.shouldEvade(aggressiveness = 1f, usageMillis = 0L))
        assertFalse(engine.shouldEvade(aggressiveness = 0.5f, usageMillis = 10 * 60_000L))
        assertTrue(engine.shouldEvade(aggressiveness = 0.5f, usageMillis = 20 * 60_000L))
        assertTrue(engine.shouldEvade(aggressiveness = 1.0f, usageMillis = 10 * 60_000L))
    }

    @Test
    fun onPointerTouch_nonEvadingAppTriggersShakeAndReturnsFalse() {
        val engine = FloatingPhysicsEngine(Random(5))
        val initial = engine.syncApps(listOf("com.calm.app"), standardBounds).first()

        val evaded = engine.onPointerTouch(
            packageName = "com.calm.app",
            pointerX = initial.x + standardBounds.iconSizePx * 0.5f,
            pointerY = initial.y + standardBounds.iconSizePx * 0.5f,
            bounds = standardBounds,
            aggressiveness = 0.2f,
            usageMillis = 2 * 60_000L,
            nowMs = 5_000L
        )

        assertFalse(evaded)
        val after = engine.currentStates().first()
        assertEquals(5_000L, after.shakeTrigger)
        assertEquals(0, after.evadeCount)
        assertEquals(initial.x, after.x, 1e-4f)
        assertEquals(initial.y, after.y, 1e-4f)
    }

    @Test
    fun onPointerTouch_evadesAwayWithinBoundsAndEnforcesReachabilityCap() {
        val engine = FloatingPhysicsEngine(Random(123))
        engine.syncApps(listOf("com.sticky.app"), standardBounds)

        val highUsageMs = 45 * 60_000L
        val halfIcon = standardBounds.iconSizePx * 0.5f

        var nowMs = 1_000L
        for (attempt in 1..FloatingPhysicsEngine.MAX_CONSECUTIVE_EVADES) {
            val before = engine.currentStates().first()
            val pointerX = before.x + halfIcon - 12f
            val pointerY = before.y + halfIcon - 8f
            val beforeDist = hypot(before.x + halfIcon - pointerX, before.y + halfIcon - pointerY)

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
            val after = engine.currentStates().first()
            assertEquals(attempt, after.evadeCount)
            assertEquals(nowMs, after.lastEvadeTimeMs)
            assertTrue(after.x in standardBounds.minX..standardBounds.maxX)
            assertTrue(after.y in standardBounds.minY..standardBounds.maxY)

            val afterDist = hypot(after.x + halfIcon - pointerX, after.y + halfIcon - pointerY)
            assertTrue(
                "Icon should jump noticeably away from pointer (before=$beforeDist, after=$afterDist)",
                afterDist > beforeDist + standardBounds.iconSizePx * 0.75f
            )

            nowMs += 500L
        }

        // Next touch inside EVADE_WINDOW_MS must allow the user to catch the app
        val caughtStateBefore = engine.currentStates().first()
        val fourthEvaded = engine.onPointerTouch(
            packageName = "com.sticky.app",
            pointerX = caughtStateBefore.x + halfIcon,
            pointerY = caughtStateBefore.y + halfIcon,
            bounds = standardBounds,
            aggressiveness = 0.8f,
            usageMillis = highUsageMs,
            nowMs = nowMs
        )
        assertFalse("Should be catchable after max consecutive evades", fourthEvaded)
        assertEquals(nowMs, engine.currentStates().first().shakeTrigger)

        // After EVADE_WINDOW_MS elapses, evasive behavior resets
        val afterWindowMs = nowMs + FloatingPhysicsEngine.EVADE_WINDOW_MS + 100L
        val stateBeforeReset = engine.currentStates().first()
        val evadedAfterReset = engine.onPointerTouch(
            packageName = "com.sticky.app",
            pointerX = stateBeforeReset.x + halfIcon,
            pointerY = stateBeforeReset.y + halfIcon,
            bounds = standardBounds,
            aggressiveness = 0.8f,
            usageMillis = highUsageMs,
            nowMs = afterWindowMs
        )
        assertTrue("Should evade again after evade window resets", evadedAfterReset)
        assertEquals(1, engine.currentStates().first().evadeCount)
    }

    @Test
    fun onPointerTouch_escapesEvenWhenCornered() {
        val engine = FloatingPhysicsEngine(Random(17))
        // Force initial spawn at top-left corner via degenerate bounds, then expand
        val cornerBounds = ArenaBounds(
            widthPx = 192f,
            heightPx = 192f + 240f,
            topExclusionPx = 240f,
            bottomExclusionPx = 0f,
            iconSizePx = 144f,
            paddingPx = 24f
        )
        engine.syncApps(listOf("com.corner.app"), cornerBounds)
        val atCorner = engine.syncApps(listOf("com.corner.app"), standardBounds).first()
        assertEquals(standardBounds.minX, atCorner.x, 1e-4f)
        assertEquals(standardBounds.minY, atCorner.y, 1e-4f)

        val halfIcon = standardBounds.iconSizePx * 0.5f
        // Tap slightly below-right of the cornered icon so naive vector points into the corner wall
        val pointerX = atCorner.x + halfIcon + 20f
        val pointerY = atCorner.y + halfIcon + 20f

        val evaded = engine.onPointerTouch(
            packageName = "com.corner.app",
            pointerX = pointerX,
            pointerY = pointerY,
            bounds = standardBounds,
            aggressiveness = 1.0f,
            usageMillis = 60 * 60_000L,
            nowMs = 2_000L
        )

        assertTrue(evaded)
        val after = engine.currentStates().first()
        assertTrue(after.x in standardBounds.minX..standardBounds.maxX)
        assertTrue(after.y in standardBounds.minY..standardBounds.maxY)
        val distFromPointer = hypot(after.x + halfIcon - pointerX, after.y + halfIcon - pointerY)
        assertTrue(
            "Cornered icon must escape far from pointer, got dist=$distFromPointer",
            distFromPointer > standardBounds.iconSizePx * 1.5f
        )
    }
}
