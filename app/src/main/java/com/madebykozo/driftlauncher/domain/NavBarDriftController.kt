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
    private var searchCenterX: Float = 0f
    private var pillCenterX: Float = 0f
    private var searchWidth: Float = 0f
    private var pillWidth: Float = 0f
    private var searchOnLeft: Boolean = true
    private var isMoving: Boolean = false

    private var isSwapTransition: Boolean = false
    private var startSearchX: Float = 0f
    private var startPillX: Float = 0f
    private var targetSearchX: Float = 0f
    private var targetPillX: Float = 0f
    private var targetSearchOnLeft: Boolean = true
    private var transitionStartMs: Long = 0L
    private var transitionDurationMs: Long = MAX_TRANSITION_DURATION_MS

    private var dwellScheduled: Boolean = false
    private var dwellAnchorMs: Long = 0L
    private var nextMoveAtMs: Long = 0L

    fun initialize(bounds: NavBarBounds, nowMs: Long = 0L): NavBarDriftState {
        searchWidth = bounds.searchWidthPx.coerceAtLeast(0f)
        pillWidth = bounds.pillWidthPx.coerceAtLeast(0f)

        if (!initialized) {
            searchOnLeft = true
            targetSearchOnLeft = true
            val (sx, px) = defaultRestingCenters(bounds, searchOnLeft = true)
            searchCenterX = sx
            pillCenterX = px
            startSearchX = sx
            startPillX = px
            targetSearchX = sx
            targetPillX = px
            isMoving = false
            isSwapTransition = false
            dwellScheduled = false
            dwellAnchorMs = nowMs
            initialized = true
        } else {
            val (clampedS, clampedP) = clampPairToBounds(
                searchX = searchCenterX,
                pillX = pillCenterX,
                onLeft = searchOnLeft,
                bounds = bounds
            )
            searchCenterX = clampedS
            pillCenterX = clampedP
            startSearchX = clampedS
            startPillX = clampedP
            targetSearchX = clampedS
            targetPillX = clampedP
            isMoving = false
            isSwapTransition = false
            targetSearchOnLeft = searchOnLeft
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

    fun step(
        bounds: NavBarBounds,
        aggressiveness: Float,
        isPaused: Boolean,
        nowMs: Long
    ): NavBarDriftState {
        if (!initialized) {
            initialize(bounds, nowMs)
        }

        searchWidth = bounds.searchWidthPx.coerceAtLeast(0f)
        pillWidth = bounds.pillWidthPx.coerceAtLeast(0f)

        if (isPaused) {
            isMoving = false
            isSwapTransition = false
            dwellScheduled = false
            dwellAnchorMs = nowMs
            return currentState()
        }

        val agg = aggressiveness.coerceIn(0f, 1f)

        if (isTightContainer(bounds)) {
            val (sx, px) = symmetricTightCenters(bounds, searchOnLeft)
            searchCenterX = sx
            pillCenterX = px
            startSearchX = sx
            startPillX = px
            targetSearchX = sx
            targetPillX = px
            isMoving = false
            isSwapTransition = false
            dwellScheduled = false
            dwellAnchorMs = nowMs
            return currentState()
        }

        if (isMoving) {
            if (!isSwapTransition) {
                // Keep normal shift strictly clamped and non-overlapping even if bounds changed.
                val (s0, p0) = clampPairToBounds(startSearchX, startPillX, searchOnLeft, bounds)
                val (s1, p1) = clampPairToBounds(targetSearchX, targetPillX, searchOnLeft, bounds)
                startSearchX = s0
                startPillX = p0
                targetSearchX = s1
                targetPillX = p1
            } else {
                startSearchX = clampCenterWithinMargins(startSearchX, searchWidth, bounds)
                startPillX = clampCenterWithinMargins(startPillX, pillWidth, bounds)
                val (s1, p1) = clampPairToBounds(targetSearchX, targetPillX, targetSearchOnLeft, bounds)
                targetSearchX = s1
                targetPillX = p1
            }

            val duration = transitionDurationMs.coerceAtLeast(1L)
            val elapsed = (nowMs - transitionStartMs).coerceAtLeast(0L)
            val t = (elapsed.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

            if (t >= 1f) {
                searchCenterX = targetSearchX
                pillCenterX = targetPillX
                searchOnLeft = targetSearchOnLeft
                isMoving = false
                isSwapTransition = false
                scheduleNextDwell(agg, nowMs)
            } else {
                val eased = smoothStep(t)
                searchCenterX = startSearchX + (targetSearchX - startSearchX) * eased
                pillCenterX = startPillX + (targetPillX - startPillX) * eased
                if (isSwapTransition && t >= 0.5f) {
                    searchOnLeft = targetSearchOnLeft
                }
            }
            return currentState()
        }

        // Stationary dwell state: enforce bounds/non-overlap before checking dwell timer.
        val (clampedS, clampedP) = clampPairToBounds(searchCenterX, pillCenterX, searchOnLeft, bounds)
        searchCenterX = clampedS
        pillCenterX = clampedP

        if (!dwellScheduled) {
            val dwellRange = computeDwellRangeMs(agg)
            val dwellMs = randomInRange(dwellRange)
            val anchor = resolveInitialDwellAnchor(dwellAnchorMs, nowMs)
            nextMoveAtMs = anchor + dwellMs
            dwellScheduled = true
        }

        if (nowMs >= nextMoveAtMs) {
            val extraSlack = extraSlackPx(bounds)
            val shouldSwap = random.nextFloat() < SWAP_PROBABILITY || extraSlack < MIN_SHIFT_SLACK_PX
            val durationMs = computeTransitionDurationMs(agg)

            if (shouldSwap) {
                val nextSide = !searchOnLeft
                val (destS, destP) = pickValidPairForSide(
                    bounds = bounds,
                    onLeft = nextSide,
                    currentSearchX = searchCenterX,
                    currentPillX = pillCenterX
                )
                startSearchX = searchCenterX
                startPillX = pillCenterX
                targetSearchX = destS
                targetPillX = destP
                targetSearchOnLeft = nextSide
                transitionStartMs = nowMs
                transitionDurationMs = durationMs
                isSwapTransition = true
                isMoving = true
            } else {
                val (destS, destP) = pickValidPairForSide(
                    bounds = bounds,
                    onLeft = searchOnLeft,
                    currentSearchX = searchCenterX,
                    currentPillX = pillCenterX
                )
                startSearchX = searchCenterX
                startPillX = pillCenterX
                targetSearchX = destS
                targetPillX = destP
                targetSearchOnLeft = searchOnLeft
                transitionStartMs = nowMs
                transitionDurationMs = durationMs
                isSwapTransition = false
                isMoving = true
            }
        }

        return currentState()
    }

    fun currentState(): NavBarDriftState = NavBarDriftState(
        searchCenterX = searchCenterX,
        pillCenterX = pillCenterX,
        searchWidth = searchWidth,
        pillWidth = pillWidth,
        isMoving = isMoving,
        searchOnLeft = searchOnLeft
    )

    private fun isTightContainer(bounds: NavBarBounds): Boolean {
        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val gap = bounds.minGapPx.coerceAtLeast(0f)
        return bounds.containerWidthPx < 2f * margin + sw + pw + gap
    }

    private fun extraSlackPx(bounds: NavBarBounds): Float {
        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val gap = bounds.minGapPx.coerceAtLeast(0f)
        return (bounds.containerWidthPx - (2f * margin + sw + pw + gap)).coerceAtLeast(0f)
    }

    private fun defaultRestingCenters(bounds: NavBarBounds, searchOnLeft: Boolean): Pair<Float, Float> {
        if (isTightContainer(bounds)) {
            return symmetricTightCenters(bounds, searchOnLeft)
        }
        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val w = bounds.containerWidthPx
        return if (searchOnLeft) {
            (margin + sw * 0.5f) to (w - margin - pw * 0.5f)
        } else {
            (w - margin - sw * 0.5f) to (margin + pw * 0.5f)
        }
    }

    private fun symmetricTightCenters(bounds: NavBarBounds, searchOnLeft: Boolean): Pair<Float, Float> {
        val w = bounds.containerWidthPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val gap = bounds.minGapPx.coerceAtLeast(0f)
        val totalControls = sw + pw

        return if (w >= totalControls) {
            val slack = w - totalControls
            val actualGap = min(gap, slack).coerceAtLeast(0f)
            val actualMargin = ((slack - actualGap) * 0.5f).coerceAtLeast(0f)
            if (searchOnLeft) {
                (actualMargin + sw * 0.5f) to (w - actualMargin - pw * 0.5f)
            } else {
                (w - actualMargin - sw * 0.5f) to (actualMargin + pw * 0.5f)
            }
        } else {
            val leftEdge = (w - totalControls) * 0.5f
            if (searchOnLeft) {
                (leftEdge + sw * 0.5f) to (leftEdge + sw + pw * 0.5f)
            } else {
                (leftEdge + pw + sw * 0.5f) to (leftEdge + pw * 0.5f)
            }
        }
    }

    private fun clampCenterWithinMargins(centerX: Float, controlWidth: Float, bounds: NavBarBounds): Float {
        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val half = controlWidth.coerceAtLeast(0f) * 0.5f
        val minC = margin + half
        val maxC = (bounds.containerWidthPx - margin - half).coerceAtLeast(minC)
        val safe = if (centerX.isFinite()) centerX else (minC + maxC) * 0.5f
        return safe.coerceIn(minC, maxC)
    }

    private fun clampPairToBounds(
        searchX: Float,
        pillX: Float,
        onLeft: Boolean,
        bounds: NavBarBounds
    ): Pair<Float, Float> {
        if (isTightContainer(bounds)) {
            return symmetricTightCenters(bounds, onLeft)
        }
        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val gap = bounds.minGapPx.coerceAtLeast(0f)
        val minCenterDist = (sw + pw) * 0.5f + gap

        val leftW = if (onLeft) sw else pw
        val rightW = if (onLeft) pw else sw
        val rawLeftX = if (onLeft) searchX else pillX
        val rawRightX = if (onLeft) pillX else searchX

        val minLeft = margin + leftW * 0.5f
        val maxRight = bounds.containerWidthPx - margin - rightW * 0.5f
        val maxLeft = (maxRight - minCenterDist).coerceAtLeast(minLeft)
        val minRight = (minLeft + minCenterDist).coerceAtMost(maxRight)

        var lx = (if (rawLeftX.isFinite()) rawLeftX else minLeft).coerceIn(minLeft, maxLeft)
        var rx = (if (rawRightX.isFinite()) rawRightX else maxRight).coerceIn(minRight, maxRight)

        if (rx - lx < minCenterDist) {
            val mid = (lx + rx) * 0.5f
            var newLx = mid - minCenterDist * 0.5f
            var newRx = mid + minCenterDist * 0.5f
            if (newLx < minLeft) {
                newLx = minLeft
                newRx = minLeft + minCenterDist
            }
            if (newRx > maxRight) {
                newRx = maxRight
                newLx = maxRight - minCenterDist
            }
            lx = newLx.coerceIn(minLeft, maxLeft)
            rx = newRx.coerceIn(minRight, maxRight)
        }

        return if (onLeft) lx to rx else rx to lx
    }

    private fun pickValidPairForSide(
        bounds: NavBarBounds,
        onLeft: Boolean,
        currentSearchX: Float,
        currentPillX: Float
    ): Pair<Float, Float> {
        if (isTightContainer(bounds)) {
            return symmetricTightCenters(bounds, onLeft)
        }

        val margin = bounds.sideMarginPx.coerceAtLeast(0f)
        val sw = bounds.searchWidthPx.coerceAtLeast(0f)
        val pw = bounds.pillWidthPx.coerceAtLeast(0f)
        val gap = bounds.minGapPx.coerceAtLeast(0f)
        val minCenterDist = (sw + pw) * 0.5f + gap

        val leftW = if (onLeft) sw else pw
        val rightW = if (onLeft) pw else sw
        val minLeft = margin + leftW * 0.5f
        val maxRight = bounds.containerWidthPx - margin - rightW * 0.5f
        val maxLeft = (maxRight - minCenterDist).coerceAtLeast(minLeft)
        val slack = (maxLeft - minLeft).coerceAtLeast(0f)

        val minDesiredDelta = min(slack * 0.25f, 16f)
        var bestSearch = if (onLeft) minLeft else maxRight
        var bestPill = if (onLeft) maxRight else minLeft
        var bestDelta = -1f

        repeat(SHIFT_CANDIDATE_ATTEMPTS) {
            val lx: Float
            val rx: Float
            if (random.nextBoolean()) {
                lx = minLeft + random.nextFloat() * slack
                val rLow = lx + minCenterDist
                val rSpan = (maxRight - rLow).coerceAtLeast(0f)
                rx = rLow + random.nextFloat() * rSpan
            } else {
                val minRight = minLeft + minCenterDist
                rx = minRight + random.nextFloat() * slack
                val lHigh = rx - minCenterDist
                val lSpan = (lHigh - minLeft).coerceAtLeast(0f)
                lx = minLeft + random.nextFloat() * lSpan
            }

            val candS = if (onLeft) lx else rx
            val candP = if (onLeft) rx else lx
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

    private fun scheduleNextDwell(aggressiveness: Float, nowMs: Long) {
        val range = computeDwellRangeMs(aggressiveness)
        nextMoveAtMs = nowMs + randomInRange(range)
        dwellScheduled = true
    }

    private fun resolveInitialDwellAnchor(dwellAnchorMs: Long, nowMs: Long): Long {
        if (dwellAnchorMs > 0L) return dwellAnchorMs
        return if (nowMs > CLOCK_EPOCH_JUMP_THRESHOLD_MS) nowMs else 0L
    }

    private fun randomInRange(range: LongRange): Long {
        val span = (range.last - range.first).coerceAtLeast(0L)
        if (span == 0L) return range.first
        return range.first + random.nextLong(span + 1L)
    }

    private fun smoothStep(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return clamped * clamped * (3f - 2f * clamped)
    }

    companion object {
        const val SWAP_PROBABILITY = 0.35f

        private const val CALM_DWELL_MIN_MS = 6_500L
        private const val CALM_DWELL_MAX_MS = 12_000L
        private const val ACTIVE_DWELL_MIN_MS = 1_800L
        private const val ACTIVE_DWELL_MAX_MS = 3_800L

        private const val MAX_TRANSITION_DURATION_MS = 900L
        private const val MIN_TRANSITION_DURATION_MS = 300L

        private const val MIN_SHIFT_SLACK_PX = 4f
        private const val SHIFT_CANDIDATE_ATTEMPTS = 8
        private const val CLOCK_EPOCH_JUMP_THRESHOLD_MS = 60_000L
    }
}
