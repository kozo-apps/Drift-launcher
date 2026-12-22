package com.madebykozo.driftlauncher.domain

import com.madebykozo.driftlauncher.model.NavBarDriftState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.random.Random

data class NavBarBounds(
    val containerWidthPx: Float,
    val searchWidthPx: Float,
    val pillWidthPx: Float,
    val sideMarginPx: Float,
    val minGapPx: Float
)

class NavBarDriftController(
    private val random: Random = Random.Default
) {
    private var initialized: Boolean = false
    private var lastBounds: NavBarBounds? = null
    private var simTimeMs: Long = 0L
    private var paused: Boolean = false

    private var searchCenterX: Float = 0f
    private var pillCenterX: Float = 0f
    private var searchWidth: Float = 0f
    private var pillWidth: Float = 0f
    private var isMoving: Boolean = false

    private var startSearchX: Float = 0f
    private var startPillX: Float = 0f
    private var targetSearchX: Float = 0f
    private var targetPillX: Float = 0f
    private var transitionStartMs: Long = 0L
    private var transitionDurationMs: Long = MAX_TRANSITION_DURATION_MS

    private var dwellScheduled: Boolean = false
    private var dwellAnchorMs: Long = 0L
    private var nextMoveAtMs: Long = 0L

    fun setPaused(paused: Boolean) {
        this.paused = paused
    }

    fun isPaused(): Boolean = paused

    fun initialize(bounds: NavBarBounds): NavBarDriftState {
        if (initialized && bounds == lastBounds) {
            return currentState()
        }

        lastBounds = bounds
        searchWidth = bounds.searchWidthPx.coerceAtLeast(0f)
        pillWidth = bounds.pillWidthPx.coerceAtLeast(0f)

        if (!initialized) {
            val (sx, px) = defaultRestingCenters(bounds)
            searchCenterX = sx
            pillCenterX = px
            startSearchX = sx
            startPillX = px
            targetSearchX = sx
            targetPillX = px
            isMoving = false
            dwellScheduled = false
            dwellAnchorMs = simTimeMs
            initialized = true
        } else if (isMoving) {
            val currentValid = isPairValidInBounds(searchCenterX, pillCenterX, bounds) &&
                isPairValidInBounds(startSearchX, startPillX, bounds) &&
                isPairValidInBounds(targetSearchX, targetPillX, bounds)
            if (!currentValid) {
                val (clampedS, clampedP) = clampPairToSubtleZones(
                    searchX = searchCenterX,
                    pillX = pillCenterX,
                    bounds = bounds
                )
                searchCenterX = clampedS
                pillCenterX = clampedP
                startSearchX = clampedS
                startPillX = clampedP
                targetSearchX = clampedS
                targetPillX = clampedP
                isMoving = false
            }
        } else {
            if (!isPairValidInBounds(searchCenterX, pillCenterX, bounds)) {
                val (clampedS, clampedP) = clampPairToSubtleZones(
                    searchX = searchCenterX,
                    pillX = pillCenterX,
                    bounds = bounds
                )
                searchCenterX = clampedS
                pillCenterX = clampedP
                startSearchX = clampedS
                startPillX = clampedP
                targetSearchX = clampedS
                targetPillX = clampedP
            }
        }

        return currentState()
    }

    fun computeDwellRangeMs(aggressiveness: Float): LongRange {
        val agg = aggressiveness.coerceIn(0f, 1f)
        val minDwell = (CALM_DWELL_MIN_MS - agg * (CALM_DWELL_MIN_MS - ACTIVE_DWELL_MIN_MS))
            .roundToLong()
            .coerceIn(ACTIVE_DWELL_MIN_MS, CALM_DWELL_MIN_MS)
        val maxDwell = (CALM_DWELL_MAX_MS - agg * (CALM_DWELL_MAX_MS - ACTIVE_DWELL_MAX_MS))
            .roundToLong()
            .coerceIn(ACTIVE_DWELL_MAX_MS, CALM_DWELL_MAX_MS)
        return minDwell..max(minDwell, maxDwell)
    }

    fun computeTransitionDurationMs(aggressiveness: Float): Long {
        val agg = aggressiveness.coerceIn(0f, 1f)
        return (MAX_TRANSITION_DURATION_MS - agg * (MAX_TRANSITION_DURATION_MS - MIN_TRANSITION_DURATION_MS))
            .roundToLong()
            .coerceIn(MIN_TRANSITION_DURATION_MS, MAX_TRANSITION_DURATION_MS)
    }

    fun computeTravelRoomPx(bounds: NavBarBounds): Float {
        if (isTightContainer(bounds)) return 0f
        val slack = availableSlackPx(bounds)
        return min(MAX_SUBTLE_DRIFT_PX, slack * SUBTLE_DRIFT_SLACK_FRACTION).coerceAtLeast(0f)
    }

    fun step(
        deltaMs: Long,
        bounds: NavBarBounds,
        aggressiveness: Float,
        isPaused: Boolean = this.paused
    ): NavBarDriftState {
        if (!initialized) {
            initialize(bounds)
        }

        if (isPaused) {
            // Freeze simulation clock, positions, in-flight transition progress, and remaining dwell timer.
            return currentState()
        }

        lastBounds = bounds
        searchWidth = bounds.searchWidthPx.coerceAtLeast(0f)
        pillWidth = bounds.pillWidthPx.coerceAtLeast(0f)

        simTimeMs += deltaMs.coerceAtLeast(0L)
        val nowMs = simTimeMs
        val agg = aggressiveness.coerceIn(0f, 1f)

        if (isTightContainer(bounds)) {
            val (sx, px) = symmetricTightCenters(bounds)
            searchCenterX = sx
            pillCenterX = px
            startSearchX = sx
            startPillX = px
            targetSearchX = sx
            targetPillX = px
            isMoving = false
            dwellScheduled = false
            dwellAnchorMs = nowMs
            return currentState()
        }

        if (isMoving) {
            // Keep start and target strictly inside the left/right subtle drift zones even if bounds changed.
            val (s0, p0) = clampPairToSubtleZones(startSearchX, startPillX, bounds)
            val (s1, p1) = clampPairToSubtleZones(targetSearchX, targetPillX, bounds)
            startSearchX = s0
            startPillX = p0
            targetSearchX = s1
            targetPillX = p1

            val duration = transitionDurationMs.coerceAtLeast(1L)
            val elapsed = (nowMs - transitionStartMs).coerceAtLeast(0L)
            val t = (elapsed.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

            if (t >= 1f) {
                searchCenterX = targetSearchX
                pillCenterX = targetPillX
                isMoving = false
                scheduleNextDwell(agg, nowMs)
            } else {
                val eased = smoothStep(t)
                searchCenterX = startSearchX + (targetSearchX - startSearchX) * eased
                pillCenterX = startPillX + (targetPillX - startPillX) * eased
            }
            return currentState()
        }

        // Stationary dwell state: enforce subtle zone bounds & non-overlap before checking dwell timer.
        val (clampedS, clampedP) = clampPairToSubtleZones(searchCenterX, pillCenterX, bounds)
        searchCenterX = clampedS
        pillCenterX = clampedP

        val travelRoom = computeTravelRoomPx(bounds)
        if (travelRoom < MIN_SHIFT_TRAVEL_PX) {
            dwellScheduled = false
            dwellAnchorMs = nowMs
            return currentState()
        }

        if (!dwellScheduled) {
            val dwellRange = computeDwellRangeMs(agg)
            val dwellMs = randomInRange(dwellRange)
            nextMoveAtMs = dwellAnchorMs + dwellMs
            dwellScheduled = true
        }

        if (nowMs >= nextMoveAtMs) {
            val (destS, destP) = pickSubtleDriftPair(
                bounds = bounds,
                currentSearchX = searchCenterX,
                currentPillX = pillCenterX
            )
            startSearchX = searchCenterX
            startPillX = pillCenterX
            targetSearchX = destS
            targetPillX = destP
            transitionStartMs = nowMs
            transitionDurationMs = computeTransitionDurationMs(agg)
            isMoving = true
        }

        return currentState()
    }

    fun currentState(): NavBarDriftState = NavBarDriftState(
        searchCenterX = searchCenterX,
        pillCenterX = pillCenterX,
        searchWidth = searchWidth,
        pillWidth = pillWidth,
        isMoving = isMoving,
        searchOnLeft = true
    )

    private fun isTightContainer(bounds: NavBarBounds): Boolean {
        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val gap = bounds.minGapPx.coerceAtLeast(0f)
        return bounds.containerWidthPx < 2f * margin + sw + pw + gap
    }

    private fun availableSlackPx(bounds: NavBarBounds): Float {
        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val gap = bounds.minGapPx.coerceAtLeast(0f)
        return (bounds.containerWidthPx - (2f * margin + sw + pw + gap)).coerceAtLeast(0f)
    }

    private fun defaultRestingCenters(bounds: NavBarBounds): Pair<Float, Float> {
        if (isTightContainer(bounds)) {
            return symmetricTightCenters(bounds)
        }
        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val w = bounds.containerWidthPx
        return (margin + sw * 0.5f) to (w - margin - pw * 0.5f)
    }

    private fun symmetricTightCenters(bounds: NavBarBounds): Pair<Float, Float> {
        val w = bounds.containerWidthPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val gap = bounds.minGapPx.coerceAtLeast(0f)
        val totalControls = sw + pw

        return if (w >= totalControls) {
            val slack = w - totalControls
            val actualGap = min(gap, slack).coerceAtLeast(0f)
            val actualMargin = ((slack - actualGap) * 0.5f).coerceAtLeast(0f)
            (actualMargin + sw * 0.5f) to (w - actualMargin - pw * 0.5f)
        } else {
            val leftEdge = (w - totalControls) * 0.5f
            (leftEdge + sw * 0.5f) to (leftEdge + sw + pw * 0.5f)
        }
    }

    private fun clampPairToSubtleZones(
        searchX: Float,
        pillX: Float,
        bounds: NavBarBounds
    ): Pair<Float, Float> {
        if (isTightContainer(bounds)) {
            return symmetricTightCenters(bounds)
        }
        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val gap = bounds.minGapPx.coerceAtLeast(0f)
        val travelRoom = computeTravelRoomPx(bounds)

        val searchMin = margin + sw * 0.5f
        val searchMax = searchMin + travelRoom
        val pillMax = bounds.containerWidthPx - margin - pw * 0.5f
        val pillMin = pillMax - travelRoom

        var sx = (if (searchX.isFinite()) searchX else searchMin).coerceIn(searchMin, searchMax)
        var px = (if (pillX.isFinite()) pillX else pillMax).coerceIn(pillMin, pillMax)

        // Belt-and-suspenders guard: guarantee searchRight + minGapPx <= pillLeft.
        val minCenterDist = (sw + pw) * 0.5f + gap
        if (px - sx < minCenterDist) {
            sx = searchMin
            px = pillMax
        }

        return sx to px
    }

    private fun pickSubtleDriftPair(
        bounds: NavBarBounds,
        currentSearchX: Float,
        currentPillX: Float
    ): Pair<Float, Float> {
        if (isTightContainer(bounds)) {
            return symmetricTightCenters(bounds)
        }

        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val travelRoom = computeTravelRoomPx(bounds)

        val searchMin = margin + sw * 0.5f
        val pillMax = bounds.containerWidthPx - margin - pw * 0.5f
        if (travelRoom <= 0f) {
            return searchMin to pillMax
        }

        val minDesiredDelta = travelRoom * 0.45f
        var bestSearch = searchMin
        var bestPill = pillMax
        var bestDelta = -1f

        repeat(SHIFT_CANDIDATE_ATTEMPTS) {
            val candS = searchMin + random.nextFloat() * travelRoom
            val candP = pillMax - random.nextFloat() * travelRoom
            val delta = abs(candS - currentSearchX) + abs(candP - currentPillX)
            if (delta > bestDelta) {
                bestDelta = delta
                bestSearch = candS
                bestPill = candP
            }
            if (delta >= minDesiredDelta) {
                return candS to candP
            }
        }

        return bestSearch to bestPill
    }

    private fun isPairValidInBounds(
        searchX: Float,
        pillX: Float,
        bounds: NavBarBounds
    ): Boolean {
        if (!searchX.isFinite() || !pillX.isFinite()) return false
        if (isTightContainer(bounds)) {
            val (sx, px) = symmetricTightCenters(bounds)
            return abs(searchX - sx) <= BOUNDS_EPS && abs(pillX - px) <= BOUNDS_EPS
        }
        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val gap = bounds.minGapPx.coerceAtLeast(0f)
        val travelRoom = computeTravelRoomPx(bounds)

        val searchMin = margin + sw * 0.5f
        val searchMax = searchMin + travelRoom
        val pillMax = bounds.containerWidthPx - margin - pw * 0.5f
        val pillMin = pillMax - travelRoom

        if (searchX < searchMin - BOUNDS_EPS || searchX > searchMax + BOUNDS_EPS) return false
        if (pillX < pillMin - BOUNDS_EPS || pillX > pillMax + BOUNDS_EPS) return false

        val minCenterDist = (sw + pw) * 0.5f + gap
        return (pillX - searchX) >= minCenterDist - BOUNDS_EPS
    }

    private fun scheduleNextDwell(aggressiveness: Float, nowMs: Long) {
        val range = computeDwellRangeMs(aggressiveness)
        nextMoveAtMs = nowMs + randomInRange(range)
        dwellScheduled = true
    }

    private fun randomInRange(range: LongRange): Long {
        val span = (range.last - range.first).coerceAtLeast(0L)
        if (span == 0L) return range.first
        return range.first + random.nextLong(span + 1L)
    }

    private fun smoothStep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * c * (c * (c * 6f - 15f) + 10f)
    }

    companion object {
        const val MAX_SUBTLE_DRIFT_PX = 24f
        const val SUBTLE_DRIFT_SLACK_FRACTION = 0.28f

        private const val CALM_DWELL_MIN_MS = 7_000L
        private const val CALM_DWELL_MAX_MS = 12_000L
        private const val ACTIVE_DWELL_MIN_MS = 2_400L
        private const val ACTIVE_DWELL_MAX_MS = 4_800L

        private const val MAX_TRANSITION_DURATION_MS = 2_600L
        private const val MIN_TRANSITION_DURATION_MS = 2_200L

        private const val MIN_SHIFT_TRAVEL_PX = 1f
        private const val SHIFT_CANDIDATE_ATTEMPTS = 8
        private const val BOUNDS_EPS = 1e-3f
    }
}
