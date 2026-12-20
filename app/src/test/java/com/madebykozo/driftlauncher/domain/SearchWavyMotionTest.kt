package com.madebykozo.driftlauncher.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SearchWavyMotionTest {

    @Test
    fun computeOffset_neverExceedsMaxRadiusAcrossIndicesSeedsAndTimes() {
        val radii = floatArrayOf(1f, 6f, 18f, 36f)
        val seeds = intArrayOf(0, 7, -42, 999)

        for (maxRadius in radii) {
            for (seed in seeds) {
                for (index in 0 until 25) {
                    for (step in 0 until 60) {
                        val timeSeconds = step * 0.17f
                        val offset = SearchWavyMotion.computeOffset(
                            index = index,
                            timeSeconds = timeSeconds,
                            maxRadiusPx = maxRadius,
                            seed = seed
                        )
                        assertTrue(offset.dx.isFinite())
                        assertTrue(offset.dy.isFinite())
                        val mag = hypot(offset.dx, offset.dy)
                        assertTrue(
                            "Radius $mag exceeded cap $maxRadius (index=$index, t=$timeSeconds)",
                            mag <= maxRadius + 1e-4f
                        )
                    }
                }
            }
        }
    }

    @Test
    fun computeOffset_producesNonZeroSmoothMotionOverTime() {
        val maxRadiusPx = 18f
        var maxObserved = 0f
        var movedCount = 0
        var prev = SearchWavyMotion.computeOffset(index = 2, timeSeconds = 0f, maxRadiusPx = maxRadiusPx)

        for (step in 1..40) {
            val cur = SearchWavyMotion.computeOffset(
                index = 2,
                timeSeconds = step * 0.1f,
                maxRadiusPx = maxRadiusPx
            )
            val mag = hypot(cur.dx, cur.dy)
            if (mag > maxObserved) maxObserved = mag
            if (hypot(cur.dx - prev.dx, cur.dy - prev.dy) > 1e-3f) {
                movedCount++
            }
            prev = cur
        }

        assertTrue("Expected noticeable orbital displacement, got $maxObserved", maxObserved > maxRadiusPx * 0.35f)
        assertTrue("Expected continuous motion across time steps", movedCount >= 35)
    }

    @Test
    fun computeOffset_handlesZeroNegativeAndNonFiniteInputs() {
        assertEquals(
            WavyOffset(0f, 0f),
            SearchWavyMotion.computeOffset(index = 0, timeSeconds = 1.5f, maxRadiusPx = 0f)
        )
        assertEquals(
            WavyOffset(0f, 0f),
            SearchWavyMotion.computeOffset(index = 3, timeSeconds = 2.0f, maxRadiusPx = -10f)
        )
        assertEquals(
            WavyOffset(0f, 0f),
            SearchWavyMotion.computeOffset(index = 1, timeSeconds = Float.NaN, maxRadiusPx = 12f)
        )
        assertEquals(
            WavyOffset(0f, 0f),
            SearchWavyMotion.computeOffset(index = 1, timeSeconds = 1.0f, maxRadiusPx = Float.POSITIVE_INFINITY)
        )
    }

    @Test
    fun computeOffset_givesDistinctPerIndexPhasesAndIsDeterministic() {
        val maxRadiusPx = 18f
        val t = 1.25f

        val offsets = (0 until 10).map { idx ->
            SearchWavyMotion.computeOffset(index = idx, timeSeconds = t, maxRadiusPx = maxRadiusPx, seed = 11)
        }

        // Same inputs produce identical output
        assertEquals(
            offsets[3],
            SearchWavyMotion.computeOffset(index = 3, timeSeconds = t, maxRadiusPx = maxRadiusPx, seed = 11)
        )

        // Different indices have distinct offsets (not synchronized in lock-step)
        assertEquals(offsets.size, offsets.toSet().size)
        assertNotEquals(offsets[0], offsets[1])

        // Different seeds produce distinct offsets for same index
        val altSeed = SearchWavyMotion.computeOffset(index = 0, timeSeconds = t, maxRadiusPx = maxRadiusPx, seed = 99)
        assertNotEquals(offsets[0], altSeed)
    }
}
