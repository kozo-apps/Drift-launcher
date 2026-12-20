package com.madebykozo.driftlauncher.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

data class ArenaBounds(
    val widthPx: Float,
    val heightPx: Float,
    val topExclusionPx: Float,
    val bottomExclusionPx: Float,
    val iconSizePx: Float,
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
}

data class FloatingIconState(
    val packageName: String,
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val lastEvadeTimeMs: Long = 0L,
    val evadeCount: Int = 0,
    val shakeTrigger: Long = 0L
)

class FloatingPhysicsEngine(
    private val random: Random = Random.Default
) {
    private val states = LinkedHashMap<String, FloatingIconState>()
    private val nextWanderTimeMs = HashMap<String, Long>()

    fun syncApps(packageNames: List<String>, bounds: ArenaBounds): List<FloatingIconState> {
        val targetPackages = packageNames
            .asSequence()
            .filter { it.isNotBlank() }
            .distinct()
            .take(MAX_FLOATING_APPS)
            .toList()

        val updated = LinkedHashMap<String, FloatingIconState>(targetPackages.size)

        // Retain existing tracked apps first (clamped to current bounds) so newly spawned
        // icons can space themselves away from already-positioned icons.
        for (pkg in targetPackages) {
            val existing = states[pkg]
            if (existing != null) {
                val safeX = sanitize(existing.x, bounds.minX).coerceIn(bounds.minX, bounds.maxX)
                val safeY = sanitize(existing.y, bounds.minY).coerceIn(bounds.minY, bounds.maxY)
                val safeVx = sanitize(existing.vx, 0f)
                val safeVy = sanitize(existing.vy, 0f)
                updated[pkg] = existing.copy(x = safeX, y = safeY, vx = safeVx, vy = safeVy)
            }
        }

        val ordered = LinkedHashMap<String, FloatingIconState>(targetPackages.size)
        for (pkg in targetPackages) {
            val existing = updated[pkg]
            if (existing != null) {
                ordered[pkg] = existing
            } else {
                val (spawnX, spawnY) = findSpacedSpawnPosition(
                    existing = updated.values,
                    bounds = bounds
                )
                val angle = random.nextDouble(0.0, TWO_PI)
                val speed = BASE_DRIFT_SPEED_PX_PER_SEC * (0.65f + random.nextFloat() * 0.45f)
                val state = FloatingIconState(
                    packageName = pkg,
                    x = spawnX,
                    y = spawnY,
                    vx = (cos(angle) * speed).toFloat(),
                    vy = (sin(angle) * speed).toFloat()
                )
                updated[pkg] = state
                ordered[pkg] = state
            }
        }

        states.clear()
        states.putAll(ordered)
        nextWanderTimeMs.keys.retainAll(ordered.keys)

        return currentStates()
    }

    fun computeSpeedMultiplier(aggressiveness: Float, usageMillis: Long): Float {
        val agg = aggressiveness.coerceIn(0f, 1f)
        val usageMinutes = usageMillis.coerceAtLeast(0L) / MILLIS_PER_MINUTE
        val usageFactor = (usageMinutes / 30f).coerceAtMost(2.5f)
        val multiplier = 0.45f + agg * 1.15f + usageFactor * (0.4f + 0.8f * agg)
        return multiplier.coerceIn(0.25f, MAX_SPEED_MULTIPLIER)
    }

    fun shouldEvade(aggressiveness: Float, usageMillis: Long): Boolean {
        val agg = aggressiveness.coerceIn(0f, 1f)
        val usageMinutes = usageMillis.coerceAtLeast(0L) / MILLIS_PER_MINUTE
        val evadeScore = usageMinutes * agg
        return evadeScore >= EVADE_SCORE_THRESHOLD
    }

    fun step(
        dtSeconds: Float,
        bounds: ArenaBounds,
        aggressiveness: Float,
        usageMillisByPackage: Map<String, Long>,
        nowMs: Long
    ): List<FloatingIconState> {
        if (states.isEmpty()) return emptyList()

        val dt = if (dtSeconds.isFinite()) dtSeconds.coerceIn(0f, MAX_DT_SECONDS) else 0f
        val agg = aggressiveness.coerceIn(0f, 1f)
        val bodies = states.values.map { MutableBody(it) }

        // 1. Periodic wander impulses and per-app speed regulation
        for (body in bodies) {
            val usageMs = (usageMillisByPackage[body.packageName] ?: 0L).coerceAtLeast(0L)
            val speedMultiplier = computeSpeedMultiplier(agg, usageMs)
            val targetSpeed = (BASE_DRIFT_SPEED_PX_PER_SEC * speedMultiplier)
                .coerceAtMost(MAX_SPEED_PX_PER_SEC)

            val intervalMs = (WANDER_INTERVAL_BASE_MS / (0.6f + 0.5f * speedMultiplier))
                .toLong()
                .coerceIn(500L, 3_000L)

            val scheduledWander = nextWanderTimeMs[body.packageName]
            if (scheduledWander == null) {
                nextWanderTimeMs[body.packageName] =
                    nowMs + (intervalMs / 2L) + random.nextLong(intervalMs.coerceAtLeast(1L))
            } else if (nowMs >= scheduledWander) {
                val baseAngle = if (hypot(body.vx, body.vy) > 1e-3f) {
                    atan2(body.vy.toDouble(), body.vx.toDouble())
                } else {
                    random.nextDouble(0.0, TWO_PI)
                }
                val usageBoost = (usageMs / 3_600_000f).coerceAtMost(1f)
                val maxTurn = (0.45 + 0.85 * agg + 0.45 * usageBoost) * (PI / 2.0)
                val deltaAngle = (random.nextDouble() * 2.0 - 1.0) * maxTurn
                val newAngle = baseAngle + deltaAngle
                val currentSpeed = hypot(body.vx, body.vy).coerceAtLeast(targetSpeed * 0.7f)
                body.vx = (cos(newAngle) * currentSpeed).toFloat()
                body.vy = (sin(newAngle) * currentSpeed).toFloat()
                nextWanderTimeMs[body.packageName] = nowMs + intervalMs
            }

            val currentSpeed = hypot(body.vx, body.vy)
            if (currentSpeed < 1e-3f) {
                val angle = random.nextDouble(0.0, TWO_PI)
                body.vx = (cos(angle) * targetSpeed).toFloat()
                body.vy = (sin(angle) * targetSpeed).toFloat()
            } else if (dt > 0f) {
                val blend = (dt * 3.5f).coerceIn(0f, 1f)
                val regulatedSpeed = (currentSpeed + (targetSpeed - currentSpeed) * blend)
                    .coerceAtMost(MAX_SPEED_PX_PER_SEC)
                val scale = regulatedSpeed / currentSpeed
                body.vx *= scale
                body.vy *= scale
            }
        }

        // 2. Pairwise icon-to-icon elastic repulsion
        val minSeparation = bounds.iconSizePx * REPULSION_DISTANCE_MULTIPLIER
        if (minSeparation > 0f && bodies.size > 1) {
            for (i in 0 until bodies.size - 1) {
                val a = bodies[i]
                for (j in i + 1 until bodies.size) {
                    val b = bodies[j]
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val dist = hypot(dx, dy)
                    if (dist < minSeparation) {
                        val nx: Float
                        val ny: Float
                        if (dist > 1e-4f) {
                            nx = dx / dist
                            ny = dy / dist
                        } else {
                            val angle = random.nextDouble(0.0, TWO_PI)
                            nx = cos(angle).toFloat()
                            ny = sin(angle).toFloat()
                        }

                        val overlap = minSeparation - dist
                        // Positional nudge so overlapping icons separate cleanly without teleporting
                        val push = (overlap * 0.35f).coerceAtMost(bounds.iconSizePx * 0.25f)
                        a.x -= nx * push
                        a.y -= ny * push
                        b.x += nx * push
                        b.y += ny * push

                        // Elastic velocity exchange along collision normal if approaching
                        val relVn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny
                        if (relVn < 0f) {
                            val impulse = -0.95f * relVn
                            a.vx -= nx * impulse
                            a.vy -= ny * impulse
                            b.vx += nx * impulse
                            b.vy += ny * impulse
                        }

                        // Soft continuous repulsive acceleration
                        if (dt > 0f) {
                            val accel = (overlap / minSeparation) * (280f + 180f * agg) * dt
                            a.vx -= nx * accel
                            a.vy -= ny * accel
                            b.vx += nx * accel
                            b.vy += ny * accel
                        }
                    }
                }
            }
        }

        // 3. Velocity cap, integration, and strict arena boundary bounce
        for (body in bodies) {
            val speed = hypot(body.vx, body.vy)
            if (speed > MAX_SPEED_PX_PER_SEC) {
                val scale = MAX_SPEED_PX_PER_SEC / speed
                body.vx *= scale
                body.vy *= scale
            }

            body.x += body.vx * dt
            body.y += body.vy * dt

            if (body.x < bounds.minX) {
                body.x = bounds.minX
                body.vx = abs(body.vx)
            } else if (body.x > bounds.maxX) {
                body.x = bounds.maxX
                body.vx = -abs(body.vx)
            }

            if (body.y < bounds.minY) {
                body.y = bounds.minY
                body.vy = abs(body.vy)
            } else if (body.y > bounds.maxY) {
                body.y = bounds.maxY
                body.vy = -abs(body.vy)
            }

            body.x = body.x.coerceIn(bounds.minX, bounds.maxX)
            body.y = body.y.coerceIn(bounds.minY, bounds.maxY)

            states[body.packageName] = body.toState()
        }

        return currentStates()
    }

    fun onPointerTouch(
        packageName: String,
        pointerX: Float,
        pointerY: Float,
        bounds: ArenaBounds,
        aggressiveness: Float,
        usageMillis: Long,
        nowMs: Long
    ): Boolean {
        val current = states[packageName] ?: return false
        val agg = aggressiveness.coerceIn(0f, 1f)

        if (!shouldEvade(agg, usageMillis)) {
            states[packageName] = current.copy(shakeTrigger = nowMs)
            return false
        }

        val effectiveEvadeCount = if (current.evadeCount > 0) {
            val elapsed = (nowMs - current.lastEvadeTimeMs).coerceAtLeast(0L)
            if (elapsed >= EVADE_WINDOW_MS) 0 else current.evadeCount
        } else {
            0
        }

        if (effectiveEvadeCount >= MAX_CONSECUTIVE_EVADES) {
            states[packageName] = current.copy(shakeTrigger = nowMs)
            return false
        }

        val halfIcon = bounds.iconSizePx * 0.5f
        val centerX = current.x + halfIcon
        val centerY = current.y + halfIcon
        val arenaCenterX = (bounds.minX + bounds.maxX) * 0.5f + halfIcon
        val arenaCenterY = (bounds.minY + bounds.maxY) * 0.5f + halfIcon

        val rawDx = centerX - pointerX
        val rawDy = centerY - pointerY
        val rawDist = hypot(rawDx, rawDy)

        val dirX: Float
        val dirY: Float
        if (rawDist > 1e-3f) {
            dirX = rawDx / rawDist
            dirY = rawDy / rawDist
        } else {
            val toCenterX = arenaCenterX - centerX
            val toCenterY = arenaCenterY - centerY
            val toCenterDist = hypot(toCenterX, toCenterY)
            val angle = if (toCenterDist > 1e-3f) {
                atan2(toCenterY.toDouble(), toCenterX.toDouble()) +
                    (random.nextDouble() * 0.8 - 0.4)
            } else {
                random.nextDouble(0.0, TWO_PI)
            }
            dirX = cos(angle).toFloat()
            dirY = sin(angle).toFloat()
        }

        val jumpDistance = bounds.iconSizePx * (1.8f + agg * 1.4f)
        var targetX = (current.x + dirX * jumpDistance).coerceIn(bounds.minX, bounds.maxX)
        var targetY = (current.y + dirY * jumpDistance).coerceIn(bounds.minY, bounds.maxY)

        val newDistFromPointer = hypot(targetX + halfIcon - pointerX, targetY + halfIcon - pointerY)
        val movedDist = hypot(targetX - current.x, targetY - current.y)

        // If clamping against a wall or corner trapped the icon near the pointer, bounce into
        // the open opposite quadrant of the playable arena so net escape is guaranteed.
        val arenaSpan = hypot(bounds.maxX - bounds.minX, bounds.maxY - bounds.minY)
        if (arenaSpan > 1e-2f &&
            (movedDist < jumpDistance * 0.5f || newDistFromPointer <= rawDist + bounds.iconSizePx * 0.4f)
        ) {
            val spanX = bounds.maxX - bounds.minX
            val spanY = bounds.maxY - bounds.minY
            val oppX = if (pointerX < arenaCenterX) {
                bounds.maxX - random.nextFloat() * spanX * 0.2f
            } else {
                bounds.minX + random.nextFloat() * spanX * 0.2f
            }
            val oppY = if (pointerY < arenaCenterY) {
                bounds.maxY - random.nextFloat() * spanY * 0.2f
            } else {
                bounds.minY + random.nextFloat() * spanY * 0.2f
            }

            val candidates = listOf(
                Pair(
                    (current.x - dirX * jumpDistance).coerceIn(bounds.minX, bounds.maxX),
                    (current.y + dirY * jumpDistance).coerceIn(bounds.minY, bounds.maxY)
                ),
                Pair(
                    (current.x + dirX * jumpDistance).coerceIn(bounds.minX, bounds.maxX),
                    (current.y - dirY * jumpDistance).coerceIn(bounds.minY, bounds.maxY)
                ),
                Pair(
                    (current.x - dirX * jumpDistance).coerceIn(bounds.minX, bounds.maxX),
                    (current.y - dirY * jumpDistance).coerceIn(bounds.minY, bounds.maxY)
                ),
                Pair(oppX.coerceIn(bounds.minX, bounds.maxX), oppY.coerceIn(bounds.minY, bounds.maxY))
            )

            var bestX = targetX
            var bestY = targetY
            var bestDist = newDistFromPointer
            for ((cx, cy) in candidates) {
                val dist = hypot(cx + halfIcon - pointerX, cy + halfIcon - pointerY)
                if (dist > bestDist) {
                    bestDist = dist
                    bestX = cx
                    bestY = cy
                }
            }
            targetX = bestX
            targetY = bestY
        }

        val escapeDx = (targetX + halfIcon) - pointerX
        val escapeDy = (targetY + halfIcon) - pointerY
        val escapeDist = hypot(escapeDx, escapeDy)
        val velDirX = if (escapeDist > 1e-3f) escapeDx / escapeDist else dirX
        val velDirY = if (escapeDist > 1e-3f) escapeDy / escapeDist else dirY
        val evadeSpeed = (BASE_DRIFT_SPEED_PX_PER_SEC * computeSpeedMultiplier(agg, usageMillis) * 1.45f)
            .coerceAtMost(MAX_SPEED_PX_PER_SEC)

        states[packageName] = current.copy(
            x = targetX,
            y = targetY,
            vx = velDirX * evadeSpeed,
            vy = velDirY * evadeSpeed,
            lastEvadeTimeMs = nowMs,
            evadeCount = effectiveEvadeCount + 1
        )
        return true
    }

    fun currentStates(): List<FloatingIconState> = states.values.toList()

    private fun findSpacedSpawnPosition(
        existing: Collection<FloatingIconState>,
        bounds: ArenaBounds
    ): Pair<Float, Float> {
        val spanX = bounds.maxX - bounds.minX
        val spanY = bounds.maxY - bounds.minY
        if (spanX <= 0f && spanY <= 0f) {
            return bounds.minX to bounds.minY
        }

        val desiredClearance = bounds.iconSizePx * 1.6f
        var bestX = bounds.minX + random.nextFloat() * spanX
        var bestY = bounds.minY + random.nextFloat() * spanY
        var bestMinDist = minDistanceToExisting(bestX, bestY, existing)

        if (existing.isEmpty() || bestMinDist >= desiredClearance) {
            return bestX to bestY
        }

        repeat(SPAWN_CANDIDATE_ATTEMPTS) {
            val cx = bounds.minX + random.nextFloat() * spanX
            val cy = bounds.minY + random.nextFloat() * spanY
            val dist = minDistanceToExisting(cx, cy, existing)
            if (dist > bestMinDist) {
                bestMinDist = dist
                bestX = cx
                bestY = cy
                if (bestMinDist >= desiredClearance) {
                    return bestX to bestY
                }
            }
        }

        return bestX to bestY
    }

    private fun minDistanceToExisting(
        x: Float,
        y: Float,
        existing: Collection<FloatingIconState>
    ): Float {
        if (existing.isEmpty()) return Float.MAX_VALUE
        var minDist = Float.MAX_VALUE
        for (other in existing) {
            val d = hypot(x - other.x, y - other.y)
            if (d < minDist) minDist = d
        }
        return minDist
    }

    private fun sanitize(value: Float, fallback: Float): Float =
        if (value.isFinite()) value else fallback

    private class MutableBody(state: FloatingIconState) {
        val packageName: String = state.packageName
        var x: Float = state.x
        var y: Float = state.y
        var vx: Float = state.vx
        var vy: Float = state.vy
        val lastEvadeTimeMs: Long = state.lastEvadeTimeMs
        val evadeCount: Int = state.evadeCount
        val shakeTrigger: Long = state.shakeTrigger

        fun toState(): FloatingIconState = FloatingIconState(
            packageName = packageName,
            x = x,
            y = y,
            vx = vx,
            vy = vy,
            lastEvadeTimeMs = lastEvadeTimeMs,
            evadeCount = evadeCount,
            shakeTrigger = shakeTrigger
        )
    }

    companion object {
        const val MAX_FLOATING_APPS = 6
        const val MAX_CONSECUTIVE_EVADES = 3
        const val EVADE_WINDOW_MS = 12_000L
        const val EVADE_COOLDOWN_MS = 250L
        const val EVADE_SCORE_THRESHOLD = 10f
        const val MAX_SPEED_MULTIPLIER = 4.2f

        private const val MILLIS_PER_MINUTE = 60_000f
        private const val MAX_DT_SECONDS = 0.05f
        private const val BASE_DRIFT_SPEED_PX_PER_SEC = 58f
        private const val MAX_SPEED_PX_PER_SEC = 420f
        private const val REPULSION_DISTANCE_MULTIPLIER = 1.25f
        private const val WANDER_INTERVAL_BASE_MS = 2_400L
        private const val SPAWN_CANDIDATE_ATTEMPTS = 24
        private const val TWO_PI = PI * 2.0
    }
}
