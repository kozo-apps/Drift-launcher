package com.madebykozo.driftlauncher.domain

import com.madebykozo.driftlauncher.model.GridAppState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

data class ArenaBounds(
    val widthPx: Float,
    val heightPx: Float,
    val topExclusionPx: Float,
    val bottomExclusionPx: Float,
    val iconSizePx: Float,
    val gridSpacingPx: Float,
    val paddingPx: Float = 16f
) {
    val minX: Float
        get() = paddingPx

    val maxX: Float
        get() = (widthPx - paddingPx - iconSizePx).coerceAtLeast(minX)

    val minY: Float
        get() = topExclusionPx + paddingPx

    val maxY: Float
        get() = (heightPx - bottomExclusionPx - paddingPx - iconSizePx).coerceAtLeast(minY)

    fun cellCenterX(col: Int): Float = (col + 0.5f) * safeGridSpacingPx()

    fun cellCenterY(row: Int): Float = (row + 0.5f) * safeGridSpacingPx()

    fun cellTopLeftX(col: Int): Float = cellCenterX(col) - iconSizePx * 0.5f

    fun cellTopLeftY(row: Int): Float = cellCenterY(row) - iconSizePx * 0.5f

    fun validColumnRange(): IntRange {
        val spacing = safeGridSpacingPx()
        val halfIcon = iconSizePx * 0.5f
        val leftLimit = paddingPx + halfIcon
        val rightLimit = widthPx - paddingPx - halfIcon
        if (!leftLimit.isFinite() || !rightLimit.isFinite() || rightLimit < leftLimit) {
            return IntRange.EMPTY
        }
        val rawMin = ceil(((leftLimit / spacing) - 0.5f).toDouble() - CELL_EPS).toInt().coerceAtLeast(0)
        val rawMax = floor(((rightLimit / spacing) - 0.5f).toDouble() + CELL_EPS).toInt()
        if (rawMin > rawMax) return IntRange.EMPTY

        var start = rawMin
        while (start <= rawMax && !isColStrictlyInside(start)) start++
        var end = rawMax
        while (end >= start && !isColStrictlyInside(end)) end--
        return if (start <= end) start..end else IntRange.EMPTY
    }

    fun validRowRange(): IntRange {
        val spacing = safeGridSpacingPx()
        val halfIcon = iconSizePx * 0.5f
        val topLimit = topExclusionPx + paddingPx + halfIcon
        val bottomLimit = heightPx - bottomExclusionPx - paddingPx - halfIcon
        if (!topLimit.isFinite() || !bottomLimit.isFinite() || bottomLimit < topLimit) {
            return IntRange.EMPTY
        }
        val rawMin = ceil(((topLimit / spacing) - 0.5f).toDouble() - CELL_EPS).toInt().coerceAtLeast(0)
        val rawMax = floor(((bottomLimit / spacing) - 0.5f).toDouble() + CELL_EPS).toInt()
        if (rawMin > rawMax) return IntRange.EMPTY

        var start = rawMin
        while (start <= rawMax && !isRowStrictlyInside(start)) start++
        var end = rawMax
        while (end >= start && !isRowStrictlyInside(end)) end--
        return if (start <= end) start..end else IntRange.EMPTY
    }

    fun isCellValid(col: Int, row: Int): Boolean =
        col >= 0 && row >= 0 && isColStrictlyInside(col) && isRowStrictlyInside(row)

    internal fun fallbackCell(): Pair<Int, Int> {
        val spacing = safeGridSpacingPx()
        val centerCol = (((widthPx * 0.5f) / spacing) - 0.5f).roundToInt().coerceAtLeast(0)
        val playableCenterY = (topExclusionPx + (heightPx - bottomExclusionPx)) * 0.5f
        val centerRow = ((playableCenterY / spacing) - 0.5f).roundToInt().coerceAtLeast(0)
        return centerCol to centerRow
    }

    internal fun safeGridSpacingPx(): Float =
        if (gridSpacingPx.isFinite() && gridSpacingPx > 1e-3f) gridSpacingPx else 1f

    private fun isColStrictlyInside(col: Int): Boolean {
        val x = cellTopLeftX(col)
        return x >= paddingPx && x + iconSizePx <= widthPx - paddingPx
    }

    private fun isRowStrictlyInside(row: Int): Boolean {
        val y = cellTopLeftY(row)
        return y >= topExclusionPx + paddingPx &&
            y + iconSizePx <= heightPx - bottomExclusionPx - paddingPx
    }

    companion object {
        private const val CELL_EPS = 1e-6
    }
}

class FloatingPhysicsEngine(
    private val random: Random = Random.Default
) {
    private val bodies = LinkedHashMap<String, GridAppBody>()
    private var lastBounds: ArenaBounds? = null
    private var simTimeMs: Long = 0L
    private var paused: Boolean = false

    fun setPaused(paused: Boolean) {
        this.paused = paused
    }

    fun isPaused(): Boolean = paused

    fun syncApps(
        packageNames: List<String>,
        bounds: ArenaBounds
    ): List<GridAppState> {
        val targetPackages = packageNames
            .asSequence()
            .filter { it.isNotBlank() }
            .distinct()
            .take(MAX_FLOATING_APPS)
            .toList()

        // Fast-path: identical package order and identical bounds preserve every body untouched.
        if (bounds == lastBounds && hasExactPackageOrder(targetPackages)) {
            return currentStates()
        }

        lastBounds = bounds
        val validCells = enumerateValidCells(bounds)
        val retained = LinkedHashMap<String, GridAppBody>(targetPackages.size)
        val occupiedCells = ArrayList<Pair<Int, Int>>(targetPackages.size)

        // Retain existing apps whose anchor cell is still valid and non-overlapping,
        // preserving exact positions, in-flight transition progress, cooldowns, and dwell timers.
        for (pkg in targetPackages) {
            val existing = bodies[pkg] ?: continue
            if (bounds.isCellValid(existing.gridCol, existing.gridRow) &&
                isCellNonOverlapping(existing.gridCol, existing.gridRow, occupiedCells, bounds)
            ) {
                val anchorX = bounds.cellTopLeftX(existing.gridCol)
                val anchorY = bounds.cellTopLeftY(existing.gridRow)
                if (existing.isMoving) {
                    val curInBounds = isTopLeftInsideBounds(existing.currentX, existing.currentY, bounds)
                    if (curInBounds) {
                        existing.targetX = anchorX
                        existing.targetY = anchorY
                    } else {
                        existing.currentX = anchorX
                        existing.currentY = anchorY
                        existing.startX = anchorX
                        existing.startY = anchorY
                        existing.targetX = anchorX
                        existing.targetY = anchorY
                        existing.isMoving = false
                    }
                } else if (!existing.isHeld) {
                    existing.currentX = anchorX
                    existing.currentY = anchorY
                    existing.startX = anchorX
                    existing.startY = anchorY
                    existing.targetX = anchorX
                    existing.targetY = anchorY
                }
                retained[pkg] = existing
                occupiedCells.add(existing.gridCol to existing.gridRow)
            }
        }

        val ordered = LinkedHashMap<String, GridAppBody>(targetPackages.size)
        for (pkg in targetPackages) {
            val kept = retained[pkg]
            if (kept != null) {
                ordered[pkg] = kept
            } else {
                val (spawnCol, spawnRow) = pickSpawnCell(validCells, occupiedCells, bounds)
                val spawnX = bounds.cellTopLeftX(spawnCol)
                val spawnY = bounds.cellTopLeftY(spawnRow)
                val existing = bodies[pkg]
                val body = if (existing != null) {
                    existing.gridCol = spawnCol
                    existing.gridRow = spawnRow
                    existing.currentX = spawnX
                    existing.currentY = spawnY
                    existing.startX = spawnX
                    existing.startY = spawnY
                    existing.targetX = spawnX
                    existing.targetY = spawnY
                    existing.isMoving = false
                    existing.interruptedMidHop = false
                    existing.dwellScheduled = false
                    existing.dwellAnchorMs = simTimeMs
                    existing
                } else {
                    GridAppBody(
                        packageName = pkg,
                        gridCol = spawnCol,
                        gridRow = spawnRow,
                        currentX = spawnX,
                        currentY = spawnY,
                        startX = spawnX,
                        startY = spawnY,
                        targetX = spawnX,
                        targetY = spawnY,
                        dwellAnchorMs = simTimeMs
                    )
                }
                ordered[pkg] = body
                occupiedCells.add(spawnCol to spawnRow)
            }
        }

        bodies.clear()
        bodies.putAll(ordered)
        return currentStates()
    }

    fun setHeld(packageName: String, held: Boolean): List<GridAppState> {
        val body = bodies[packageName] ?: return currentStates()

        if (held) {
            if (body.isMoving) {
                body.isMoving = false
                body.interruptedMidHop = true
            }
            body.isHeld = true
            body.dwellScheduled = false
            body.dwellAnchorMs = simTimeMs
        } else if (body.isHeld) {
            body.isHeld = false
            val bounds = lastBounds
            if (bounds != null) {
                val anchorX = bounds.cellTopLeftX(body.gridCol)
                val anchorY = bounds.cellTopLeftY(body.gridRow)
                if (body.interruptedMidHop ||
                    body.currentX != anchorX ||
                    body.currentY != anchorY
                ) {
                    body.currentX = anchorX
                    body.currentY = anchorY
                    body.startX = anchorX
                    body.startY = anchorY
                    body.targetX = anchorX
                    body.targetY = anchorY
                }
            }
            body.interruptedMidHop = false
            body.isMoving = false
            body.dwellScheduled = false
            body.dwellAnchorMs = simTimeMs
        }

        return currentStates()
    }

    fun computeDwellRangeMs(aggressiveness: Float, usageMillis: Long): LongRange {
        val intensity = computeIntensity(aggressiveness, usageMillis)
        val minDwell = (CALM_DWELL_MIN_MS - intensity * (CALM_DWELL_MIN_MS - ACTIVE_DWELL_MIN_MS))
            .roundToLong()
            .coerceIn(ACTIVE_DWELL_MIN_MS, CALM_DWELL_MIN_MS)
        val maxDwell = (CALM_DWELL_MAX_MS - intensity * (CALM_DWELL_MAX_MS - ACTIVE_DWELL_MAX_MS))
            .roundToLong()
            .coerceIn(ACTIVE_DWELL_MAX_MS, CALM_DWELL_MAX_MS)
        return minDwell..max(minDwell, maxDwell)
    }

    @Suppress("UNUSED_PARAMETER")
    fun computeTransitionDurationMs(aggressiveness: Float, usageMillis: Long): Long =
        CALM_TRANSITION_DURATION_MS

    fun computeMaxHopCells(aggressiveness: Float, usageMillis: Long): Int {
        val intensity = computeIntensity(aggressiveness, usageMillis)
        return (MIN_HOP_CELLS + intensity * (MAX_HOP_CELLS - MIN_HOP_CELLS))
            .roundToInt()
            .coerceIn(MIN_HOP_CELLS, MAX_HOP_CELLS)
    }

    fun shouldEvade(aggressiveness: Float, usageMillis: Long): Boolean {
        val agg = aggressiveness.coerceIn(0f, 1f)
        val usageMinutes = usageMillis.coerceAtLeast(0L) / MILLIS_PER_MINUTE
        return usageMinutes * agg >= EVADE_SCORE_THRESHOLD
    }

    fun computeEvadeProbability(aggressiveness: Float, usageMillis: Long): Float {
        val agg = aggressiveness.coerceIn(0f, 1f)
        val usageMinutes = usageMillis.coerceAtLeast(0L) / MILLIS_PER_MINUTE
        val score = usageMinutes * agg
        if (score < EVADE_SCORE_THRESHOLD) return 0f
        val excess = ((score - EVADE_SCORE_THRESHOLD) / EVADE_PROBABILITY_SATURATION_DELTA)
            .coerceIn(0f, 1f)
        return (MIN_EVADE_PROBABILITY + excess * (1f - MIN_EVADE_PROBABILITY))
            .coerceIn(0f, 1f)
    }

    fun step(
        deltaMs: Long,
        bounds: ArenaBounds,
        aggressiveness: Float,
        usageMillisByPackage: Map<String, Long>,
        isPaused: Boolean = this.paused
    ): List<GridAppState> {
        lastBounds = bounds
        if (bodies.isEmpty()) return emptyList()
        if (isPaused) {
            // Completely freeze simulation clock, coordinates, dwell timers, cooldowns, and in-flight hops.
            return currentStates()
        }

        simTimeMs += deltaMs.coerceAtLeast(0L)
        val nowMs = simTimeMs
        val agg = aggressiveness.coerceIn(0f, 1f)
        val validCells = enumerateValidCells(bounds)

        // Ensure all anchor cells remain valid in the current bounds.
        ensureValidAnchors(bounds, validCells, nowMs)

        val bodyList = bodies.values.toList()
        for (body in bodyList) {
            val usageMs = (usageMillisByPackage[body.packageName] ?: 0L).coerceAtLeast(0L)
            body.evasionCooldownMs = (body.evadeCooldownUntilMs - nowMs).coerceAtLeast(0L)

            if (body.isHeld) {
                body.isMoving = false
                body.dwellScheduled = false
                body.dwellAnchorMs = nowMs
                continue
            }

            if (body.isMoving) {
                val targetX = bounds.cellTopLeftX(body.gridCol)
                val targetY = bounds.cellTopLeftY(body.gridRow)
                body.targetX = targetX
                body.targetY = targetY

                val duration = body.transitionDurationMs.coerceAtLeast(1L)
                val elapsed = (nowMs - body.transitionStartMs).coerceAtLeast(0L)
                val t = (elapsed.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

                if (t >= 1f) {
                    body.currentX = targetX
                    body.currentY = targetY
                    body.startX = targetX
                    body.startY = targetY
                    body.isMoving = false
                    scheduleNextDwell(body, agg, usageMs, nowMs)
                } else {
                    val eased = smoothStep(t)
                    body.currentX = body.startX + (targetX - body.startX) * eased
                    body.currentY = body.startY + (targetY - body.startY) * eased
                }
            } else {
                // Keep stationary position locked to its grid anchor cell.
                body.currentX = bounds.cellTopLeftX(body.gridCol)
                body.currentY = bounds.cellTopLeftY(body.gridRow)

                if (!body.dwellScheduled) {
                    val dwellRange = computeDwellRangeMs(agg, usageMs)
                    val dwellMs = randomInRange(dwellRange)
                    body.nextMoveAtMs = body.dwellAnchorMs + dwellMs
                    body.dwellScheduled = true
                }

                if (nowMs >= body.nextMoveAtMs) {
                    val maxHop = computeMaxHopCells(agg, usageMs)
                    val durationMs = computeTransitionDurationMs(agg, usageMs)
                    val destination = pickHopDestination(
                        mover = body,
                        allBodies = bodyList,
                        validCells = validCells,
                        bounds = bounds,
                        maxHopCells = maxHop,
                        nowMs = nowMs,
                        durationMs = durationMs
                    )

                    if (destination != null) {
                        val (destCol, destRow) = destination
                        body.startX = body.currentX
                        body.startY = body.currentY
                        body.gridCol = destCol
                        body.gridRow = destRow
                        body.targetX = bounds.cellTopLeftX(destCol)
                        body.targetY = bounds.cellTopLeftY(destRow)
                        body.transitionStartMs = nowMs
                        body.transitionDurationMs = durationMs.coerceAtLeast(1L)
                        body.isMoving = true
                    } else {
                        // Temporarily boxed in: retry after a brief dwell without colliding.
                        body.nextMoveAtMs = nowMs + BOXED_RETRY_DWELL_MS
                    }
                }
            }
        }

        return currentStates()
    }

    fun onPointerTouch(
        packageName: String,
        pointerX: Float,
        pointerY: Float,
        bounds: ArenaBounds,
        aggressiveness: Float,
        usageMillis: Long
    ): Boolean {
        lastBounds = bounds
        val nowMs = simTimeMs

        val body = bodies[packageName] ?: return false
        body.evasionCooldownMs = (body.evadeCooldownUntilMs - nowMs).coerceAtLeast(0L)

        if (body.isHeld) {
            body.shakeTrigger = nextShakeTrigger(body, nowMs)
            return false
        }

        val agg = aggressiveness.coerceIn(0f, 1f)
        if (!shouldEvade(agg, usageMillis)) {
            body.shakeTrigger = nextShakeTrigger(body, nowMs)
            return false
        }

        if (nowMs < body.evadeCooldownUntilMs) {
            body.shakeTrigger = nextShakeTrigger(body, nowMs)
            return false
        }

        val effectiveEvadeCount = if (body.evadeCount > 0) {
            val elapsed = (nowMs - body.lastEvadeTimeMs).coerceAtLeast(0L)
            if (elapsed >= EVADE_WINDOW_MS) 0 else body.evadeCount
        } else {
            0
        }

        if (effectiveEvadeCount >= MAX_CONSECUTIVE_EVADES) {
            body.shakeTrigger = nextShakeTrigger(body, nowMs)
            return false
        }

        val evadeProbability = computeEvadeProbability(agg, usageMillis)
        if (evadeProbability < 1f && random.nextFloat() >= evadeProbability) {
            body.shakeTrigger = nextShakeTrigger(body, nowMs)
            return false
        }

        val validCells = enumerateValidCells(bounds)
        val allBodies = bodies.values.toList()
        val destination = pickEvadeDestination(
            mover = body,
            pointerX = pointerX,
            pointerY = pointerY,
            allBodies = allBodies,
            validCells = validCells,
            bounds = bounds,
            aggressiveness = agg,
            usageMillis = usageMillis,
            nowMs = nowMs
        )

        if (destination == null) {
            body.shakeTrigger = nextShakeTrigger(body, nowMs)
            return false
        }

        val (destCol, destRow) = destination
        body.startX = body.currentX
        body.startY = body.currentY
        body.gridCol = destCol
        body.gridRow = destRow
        body.targetX = bounds.cellTopLeftX(destCol)
        body.targetY = bounds.cellTopLeftY(destRow)
        body.transitionStartMs = nowMs
        body.transitionDurationMs = EVADE_TRANSITION_DURATION_MS
        body.isMoving = true
        body.lastEvadeTimeMs = nowMs
        body.evadeCooldownUntilMs = nowMs + EVADE_COOLDOWN_MS
        body.evasionCooldownMs = EVADE_COOLDOWN_MS
        body.evadeCount = effectiveEvadeCount + 1
        return true
    }

    fun currentStates(): List<GridAppState> = bodies.values.map { it.toState() }

    private fun hasExactPackageOrder(targetPackages: List<String>): Boolean {
        if (targetPackages.size != bodies.size) return false
        val iter = bodies.keys.iterator()
        for (pkg in targetPackages) {
            if (!iter.hasNext() || iter.next() != pkg) return false
        }
        return true
    }

    private fun nextShakeTrigger(body: GridAppBody, nowMs: Long): Long =
        max(nowMs, body.shakeTrigger + 1L)

    private fun computeIntensity(aggressiveness: Float, usageMillis: Long): Float {
        val agg = aggressiveness.coerceIn(0f, 1f)
        val usageMinutes = usageMillis.coerceAtLeast(0L) / MILLIS_PER_MINUTE
        val usageNorm = usageMinutes / (usageMinutes + USAGE_HALF_SATURATION_MINUTES)
        return (AGGRESSIVENESS_WEIGHT * agg + USAGE_WEIGHT * usageNorm).coerceIn(0f, 1f)
    }

    private fun scheduleNextDwell(
        body: GridAppBody,
        aggressiveness: Float,
        usageMillis: Long,
        nowMs: Long
    ) {
        val range = computeDwellRangeMs(aggressiveness, usageMillis)
        body.nextMoveAtMs = nowMs + randomInRange(range)
        body.dwellScheduled = true
    }

    private fun randomInRange(range: LongRange): Long {
        val span = (range.last - range.first).coerceAtLeast(0L)
        if (span == 0L) return range.first
        return range.first + random.nextLong(span + 1L)
    }

    private fun ensureValidAnchors(
        bounds: ArenaBounds,
        validCells: List<Pair<Int, Int>>,
        nowMs: Long
    ) {
        val occupied = ArrayList<Pair<Int, Int>>(bodies.size)
        for (body in bodies.values) {
            val anchorValid = bounds.isCellValid(body.gridCol, body.gridRow) &&
                isCellNonOverlapping(body.gridCol, body.gridRow, occupied, bounds)
            if (anchorValid) {
                occupied.add(body.gridCol to body.gridRow)
            } else {
                val (col, row) = pickSpawnCell(validCells, occupied, bounds)
                val x = bounds.cellTopLeftX(col)
                val y = bounds.cellTopLeftY(row)
                body.gridCol = col
                body.gridRow = row
                body.currentX = x
                body.currentY = y
                body.startX = x
                body.startY = y
                body.targetX = x
                body.targetY = y
                body.isMoving = false
                body.interruptedMidHop = false
                body.dwellScheduled = false
                body.dwellAnchorMs = nowMs
                occupied.add(col to row)
            }
        }
    }

    private fun enumerateValidCells(bounds: ArenaBounds): List<Pair<Int, Int>> {
        val cols = bounds.validColumnRange()
        val rows = bounds.validRowRange()
        if (cols.isEmpty() || rows.isEmpty()) return emptyList()
        val cells = ArrayList<Pair<Int, Int>>(cols.count() * rows.count())
        for (row in rows) {
            for (col in cols) {
                cells.add(col to row)
            }
        }
        return cells
    }

    private fun pickSpawnCell(
        validCells: List<Pair<Int, Int>>,
        occupiedCells: List<Pair<Int, Int>>,
        bounds: ArenaBounds
    ): Pair<Int, Int> {
        if (validCells.isEmpty()) return bounds.fallbackCell()
        if (occupiedCells.isEmpty()) {
            return validCells[random.nextInt(validCells.size)]
        }

        val minSep = minCenterSeparationPx(bounds)
        val preferredSep = max(minSep, bounds.iconSizePx * SPAWN_PREFERRED_SEPARATION_MULTIPLIER)
        val nonOverlapping = ArrayList<Pair<Int, Int>>()
        val wellSpaced = ArrayList<Pair<Int, Int>>()

        var fallbackBestCell = validCells.first()
        var fallbackBestDist = -1f

        for (cell in validCells) {
            val (col, row) = cell
            val dist = minCenterDistanceToCells(col, row, occupiedCells, bounds)
            if (dist > fallbackBestDist) {
                fallbackBestDist = dist
                fallbackBestCell = cell
            }
            if (isCellNonOverlapping(col, row, occupiedCells, bounds)) {
                nonOverlapping.add(cell)
                if (dist >= preferredSep) {
                    wellSpaced.add(cell)
                }
            }
        }

        if (wellSpaced.isNotEmpty()) {
            return wellSpaced[random.nextInt(wellSpaced.size)]
        }
        if (nonOverlapping.isNotEmpty()) {
            return nonOverlapping[random.nextInt(nonOverlapping.size)]
        }
        return fallbackBestCell
    }

    private fun pickHopDestination(
        mover: GridAppBody,
        allBodies: List<GridAppBody>,
        validCells: List<Pair<Int, Int>>,
        bounds: ArenaBounds,
        maxHopCells: Int,
        nowMs: Long,
        durationMs: Long
    ): Pair<Int, Int>? {
        if (validCells.isEmpty()) return null

        val others = allBodies.filter { it.packageName != mover.packageName }
        val otherReservedCells = others.map { it.gridCol to it.gridRow }
        val maxRadius = maxHopCells.toFloat() + HOP_RADIUS_EPS

        val pathClearCandidates = ArrayList<Pair<Int, Int>>()
        for ((col, row) in validCells) {
            if (col == mover.gridCol && row == mover.gridRow) continue
            val cellDist = hypot((col - mover.gridCol).toFloat(), (row - mover.gridRow).toFloat())
            if (cellDist > maxRadius) continue
            if (!isCellNonOverlapping(col, row, otherReservedCells, bounds)) continue

            val targetX = bounds.cellTopLeftX(col)
            val targetY = bounds.cellTopLeftY(row)
            if (isTrajectoryClear(
                    startX = mover.currentX,
                    startY = mover.currentY,
                    targetX = targetX,
                    targetY = targetY,
                    startMs = nowMs,
                    durationMs = durationMs,
                    others = others,
                    bounds = bounds
                )
            ) {
                pathClearCandidates.add(col to row)
            }
        }

        if (pathClearCandidates.isEmpty()) return null
        return pathClearCandidates[random.nextInt(pathClearCandidates.size)]
    }

    private fun pickEvadeDestination(
        mover: GridAppBody,
        pointerX: Float,
        pointerY: Float,
        allBodies: List<GridAppBody>,
        validCells: List<Pair<Int, Int>>,
        bounds: ArenaBounds,
        aggressiveness: Float,
        usageMillis: Long,
        nowMs: Long
    ): Pair<Int, Int>? {
        if (validCells.isEmpty()) return null

        val others = allBodies.filter { it.packageName != mover.packageName }
        val otherReservedCells = others.map { it.gridCol to it.gridRow }
        val halfIcon = bounds.iconSizePx * 0.5f
        val curCenterX = mover.currentX + halfIcon
        val curCenterY = mover.currentY + halfIcon
        val curPointerDist = hypot(curCenterX - pointerX, curCenterY - pointerY)
        val normalHopCells = computeMaxHopCells(aggressiveness, usageMillis).toFloat()

        data class ScoredCell(
            val col: Int,
            val row: Int,
            val pointerDist: Float,
            val hopCells: Float,
            val pathClear: Boolean
        )

        val candidates = ArrayList<ScoredCell>()
        for ((col, row) in validCells) {
            if (col == mover.gridCol && row == mover.gridRow) continue
            if (!isCellNonOverlapping(col, row, otherReservedCells, bounds)) continue

            val cx = bounds.cellCenterX(col)
            val cy = bounds.cellCenterY(row)
            val pointerDist = hypot(cx - pointerX, cy - pointerY)
            val hopCells = hypot((col - mover.gridCol).toFloat(), (row - mover.gridRow).toFloat())
            val clear = isTrajectoryClear(
                startX = mover.currentX,
                startY = mover.currentY,
                targetX = cx - halfIcon,
                targetY = cy - halfIcon,
                startMs = nowMs,
                durationMs = EVADE_TRANSITION_DURATION_MS,
                others = others,
                bounds = bounds
            )
            candidates.add(ScoredCell(col, row, pointerDist, hopCells, clear))
        }

        if (candidates.isEmpty()) return null

        // Prefer path-clear candidates that move farther from the pointer and farther than a normal hop.
        val clearCandidates = candidates.filter { it.pathClear }
        val pool = when {
            clearCandidates.any { it.pointerDist > curPointerDist + bounds.iconSizePx * 0.5f } ->
                clearCandidates
            clearCandidates.isNotEmpty() -> clearCandidates
            else -> candidates
        }

        val maxPointerDist = pool.maxOf { it.pointerDist }
        val fartherThreshold = curPointerDist + (maxPointerDist - curPointerDist) * 0.65f
        val farFromPointer = pool.filter { it.pointerDist >= fartherThreshold }
        val farAndLongHop = farFromPointer.filter { it.hopCells >= normalHopCells }

        val finalPool = when {
            farAndLongHop.isNotEmpty() -> farAndLongHop
            farFromPointer.isNotEmpty() -> farFromPointer
            else -> pool
        }

        val chosen = finalPool[random.nextInt(finalPool.size)]
        return chosen.col to chosen.row
    }

    private fun isTrajectoryClear(
        startX: Float,
        startY: Float,
        targetX: Float,
        targetY: Float,
        startMs: Long,
        durationMs: Long,
        others: List<GridAppBody>,
        bounds: ArenaBounds
    ): Boolean {
        val minSep = minCenterSeparationPx(bounds)
        val halfIcon = bounds.iconSizePx * 0.5f
        val ax0 = startX + halfIcon
        val ay0 = startY + halfIcon
        val ax1 = targetX + halfIcon
        val ay1 = targetY + halfIcon
        val aEndMs = startMs + durationMs.coerceAtLeast(1L)

        for (other in others) {
            if (!other.isMoving) {
                val bx = other.currentX + halfIcon
                val by = other.currentY + halfIcon
                if (distancePointToSegment(bx, by, ax0, ay0, ax1, ay1) < minSep) {
                    return false
                }
                if (other.isHeld && other.interruptedMidHop) {
                    val anchorBx = bounds.cellCenterX(other.gridCol)
                    val anchorBy = bounds.cellCenterY(other.gridRow)
                    if (distancePointToSegment(anchorBx, anchorBy, ax0, ay0, ax1, ay1) < minSep) {
                        return false
                    }
                }
            } else {
                val bStartMs = other.transitionStartMs
                val bDur = other.transitionDurationMs.coerceAtLeast(1L)
                val bEndMs = bStartMs + bDur
                val checkEndMs = max(aEndMs, bEndMs)
                val spanMs = (checkEndMs - startMs).coerceAtLeast(1L)

                val bx0 = other.startX + halfIcon
                val by0 = other.startY + halfIcon
                val bx1 = other.targetX + halfIcon
                val by1 = other.targetY + halfIcon

                var prevRelX = 0f
                var prevRelY = 0f
                for (i in 0..TRAJECTORY_SAMPLE_STEPS) {
                    val sampleMs = startMs + (spanMs * i) / TRAJECTORY_SAMPLE_STEPS
                    val tA = ((sampleMs - startMs).toFloat() / durationMs.coerceAtLeast(1L).toFloat())
                        .coerceIn(0f, 1f)
                    val eA = smoothStep(tA)
                    val pxA = ax0 + (ax1 - ax0) * eA
                    val pyA = ay0 + (ay1 - ay0) * eA

                    val tB = ((sampleMs - bStartMs).toFloat() / bDur.toFloat()).coerceIn(0f, 1f)
                    val eB = smoothStep(tB)
                    val pxB = bx0 + (bx1 - bx0) * eB
                    val pyB = by0 + (by1 - by0) * eB

                    val relX = pxA - pxB
                    val relY = pyA - pyB
                    if (hypot(relX, relY) < minSep) {
                        return false
                    }
                    if (i > 0 && distancePointToSegment(0f, 0f, prevRelX, prevRelY, relX, relY) < minSep) {
                        return false
                    }
                    prevRelX = relX
                    prevRelY = relY
                }
            }
        }
        return true
    }

    private fun distancePointToSegment(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float
    ): Float {
        val abx = bx - ax
        val aby = by - ay
        val abLenSq = abx * abx + aby * aby
        if (abLenSq <= 1e-6f) {
            return hypot(px - ax, py - ay)
        }
        val t = (((px - ax) * abx + (py - ay) * aby) / abLenSq).coerceIn(0f, 1f)
        val closestX = ax + abx * t
        val closestY = ay + aby * t
        return hypot(px - closestX, py - closestY)
    }

    private fun isCellNonOverlapping(
        col: Int,
        row: Int,
        occupiedCells: List<Pair<Int, Int>>,
        bounds: ArenaBounds
    ): Boolean {
        val spacing = bounds.safeGridSpacingPx()
        val minSep = minCenterSeparationPx(bounds)
        for ((oc, or) in occupiedCells) {
            if (oc == col && or == row) return false
            val dist = hypot((col - oc) * spacing, (row - or) * spacing)
            if (dist < minSep) return false
        }
        return true
    }

    private fun minCenterDistanceToCells(
        col: Int,
        row: Int,
        occupiedCells: List<Pair<Int, Int>>,
        bounds: ArenaBounds
    ): Float {
        if (occupiedCells.isEmpty()) return Float.MAX_VALUE
        val spacing = bounds.safeGridSpacingPx()
        var minDist = Float.MAX_VALUE
        for ((oc, or) in occupiedCells) {
            val dist = hypot((col - oc) * spacing, (row - or) * spacing)
            if (dist < minDist) minDist = dist
        }
        return minDist
    }

    private fun isTopLeftInsideBounds(x: Float, y: Float, bounds: ArenaBounds): Boolean {
        if (!x.isFinite() || !y.isFinite()) return false
        return x >= bounds.paddingPx - BOUNDS_EPS &&
            x + bounds.iconSizePx <= bounds.widthPx - bounds.paddingPx + BOUNDS_EPS &&
            y >= bounds.topExclusionPx + bounds.paddingPx - BOUNDS_EPS &&
            y + bounds.iconSizePx <= bounds.heightPx - bounds.bottomExclusionPx - bounds.paddingPx + BOUNDS_EPS
    }

    private fun minCenterSeparationPx(bounds: ArenaBounds): Float =
        bounds.iconSizePx.coerceAtLeast(0f) * MIN_SEPARATION_MULTIPLIER

    private fun smoothStep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * c * (c * (c * 6f - 15f) + 10f)
    }

    private class GridAppBody(
        val packageName: String,
        var gridCol: Int,
        var gridRow: Int,
        var currentX: Float,
        var currentY: Float,
        var startX: Float,
        var startY: Float,
        var targetX: Float,
        var targetY: Float,
        var isMoving: Boolean = false,
        var isHeld: Boolean = false,
        var interruptedMidHop: Boolean = false,
        var transitionStartMs: Long = 0L,
        var transitionDurationMs: Long = CALM_TRANSITION_DURATION_MS,
        var nextMoveAtMs: Long = 0L,
        var dwellScheduled: Boolean = false,
        var dwellAnchorMs: Long = 0L,
        var lastEvadeTimeMs: Long = 0L,
        var evadeCooldownUntilMs: Long = 0L,
        var evasionCooldownMs: Long = 0L,
        var evadeCount: Int = 0,
        var shakeTrigger: Long = 0L
    ) {
        fun toState(): GridAppState = GridAppState(
            packageName = packageName,
            gridCol = gridCol,
            gridRow = gridRow,
            currentX = currentX,
            currentY = currentY,
            isMoving = isMoving,
            isHeld = isHeld,
            evasionCooldownMs = evasionCooldownMs,
            shakeTrigger = shakeTrigger
        )
    }

    companion object {
        const val MAX_FLOATING_APPS = 6
        const val MAX_CONSECUTIVE_EVADES = 3
        const val EVADE_WINDOW_MS = 12_000L
        const val EVADE_COOLDOWN_MS = 1_000L
        const val EVADE_TRANSITION_DURATION_MS = 650L
        const val EVADE_SCORE_THRESHOLD = 10f
        const val MIN_SEPARATION_MULTIPLIER = 1.12f
        const val CALM_TRANSITION_DURATION_MS = 2_200L

        private const val MILLIS_PER_MINUTE = 60_000f
        private const val USAGE_HALF_SATURATION_MINUTES = 30f
        private const val AGGRESSIVENESS_WEIGHT = 0.55f
        private const val USAGE_WEIGHT = 0.45f

        private const val MIN_EVADE_PROBABILITY = 0.45f
        private const val EVADE_PROBABILITY_SATURATION_DELTA = 25f

        private const val CALM_DWELL_MIN_MS = 7_000L
        private const val CALM_DWELL_MAX_MS = 13_000L
        private const val ACTIVE_DWELL_MIN_MS = 1_600L
        private const val ACTIVE_DWELL_MAX_MS = 3_400L

        private const val MIN_HOP_CELLS = 1
        private const val MAX_HOP_CELLS = 5
        private const val HOP_RADIUS_EPS = 1e-3f
        private const val BOUNDS_EPS = 1e-3f

        private const val SPAWN_PREFERRED_SEPARATION_MULTIPLIER = 1.45f
        private const val BOXED_RETRY_DWELL_MS = 500L
        private const val TRAJECTORY_SAMPLE_STEPS = 24
    }
}
