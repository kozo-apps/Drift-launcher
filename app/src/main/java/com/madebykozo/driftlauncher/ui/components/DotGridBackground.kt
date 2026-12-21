package com.madebykozo.driftlauncher.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp as lerpOffset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.madebykozo.driftlauncher.model.GRID_SPACING_DP
import com.madebykozo.driftlauncher.ui.theme.DarkGridBackgroundColor
import com.madebykozo.driftlauncher.ui.theme.DarkGridDotColor
import com.madebykozo.driftlauncher.ui.theme.DarkGridLineColor
import com.madebykozo.driftlauncher.ui.theme.LightGridBackgroundColor
import com.madebykozo.driftlauncher.ui.theme.LightGridDotColor
import com.madebykozo.driftlauncher.ui.theme.LightGridLineColor
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private val BaseDotRadius = 1.5.dp
private val WarpInfluenceRadius = 175.dp
private val MaxWarpDisplacement = 28.dp
private val WanderingLineStrokeWidth = 1.4.dp

private const val WanderingSegmentDurationMs = 1600f
private const val MaxTrailSegments = 7
private const val MaxWanderingLineAlpha = 0.45f

private val DarkGridHighlightDotColor = Color(0xFF7D8294)
private val LightGridHighlightDotColor = Color(0xFF747A8A)

// Peak of (1 - t)^2 * sin(PI * t) on [0, 1] occurs near t = 0.273 with value ~0.4005.
private const val FalloffPeakNormalization = 0.4005f

private data class GridPoint(val col: Int, val row: Int)

private data class GridSegment(val from: GridPoint, val to: GridPoint)

private data class WarpedDotResult(
    val offset: Offset,
    val normalizedFalloff: Float
)

@Composable
fun DotGridBackground(
    isDarkTheme: Boolean,
    touchPosition: Offset?,
    warpIntensity: Float,
    modifier: Modifier = Modifier,
    gridSpacingDp: Dp = GRID_SPACING_DP.dp
) {
    val backgroundColor = if (isDarkTheme) DarkGridBackgroundColor else LightGridBackgroundColor
    val baseDotColor = if (isDarkTheme) DarkGridDotColor else LightGridDotColor
    val highlightDotColor = if (isDarkTheme) DarkGridHighlightDotColor else LightGridHighlightDotColor
    val lineColor = if (isDarkTheme) DarkGridLineColor else LightGridLineColor

    val density = LocalDensity.current
    val spacingPxForBounds = with(density) { gridSpacingDp.toPx() }

    var visibleCols by remember { mutableIntStateOf(0) }
    var visibleRows by remember { mutableIntStateOf(0) }

    var trailSegments by remember { mutableStateOf<List<GridSegment>>(emptyList()) }
    var activeSegment by remember { mutableStateOf<GridSegment?>(null) }
    var activeProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(visibleCols, visibleRows) {
        if (visibleCols < 2 || visibleRows < 2) {
            activeSegment = null
            trailSegments = emptyList()
            activeProgress = 0f
            return@LaunchedEffect
        }

        val rng = Random(System.nanoTime())
        val existing = activeSegment
        var currentFrom: GridPoint
        var currentTo: GridPoint
        var previousPoint: GridPoint?

        if (
            existing != null &&
            existing.from.isInside(visibleCols, visibleRows) &&
            existing.to.isInside(visibleCols, visibleRows)
        ) {
            currentFrom = existing.from
            currentTo = existing.to
            previousPoint = trailSegments.lastOrNull()?.from
        } else {
            val startCol = (visibleCols / 2).coerceIn(0, visibleCols - 1)
            val startRow = (visibleRows / 2).coerceIn(0, visibleRows - 1)
            currentFrom = GridPoint(startCol, startRow)
            previousPoint = null
            currentTo = pickNextNeighbor(
                from = currentFrom,
                previous = null,
                recentSegments = emptyList(),
                cols = visibleCols,
                rows = visibleRows,
                random = rng
            )
            trailSegments = emptyList()
            activeProgress = 0f
            activeSegment = GridSegment(currentFrom, currentTo)
        }

        var progress = activeProgress.coerceIn(0f, 1f)
        var lastFrameNanos = 0L

        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dtMs = ((frameNanos - lastFrameNanos) / 1_000_000f).coerceIn(0f, 100f)
                    progress += dtMs / WanderingSegmentDurationMs

                    while (progress >= 1f) {
                        progress -= 1f
                        val finished = GridSegment(currentFrom, currentTo)
                        val updatedTrail = (trailSegments + finished).takeLast(MaxTrailSegments)
                        trailSegments = updatedTrail

                        previousPoint = currentFrom
                        currentFrom = currentTo
                        currentTo = pickNextNeighbor(
                            from = currentFrom,
                            previous = previousPoint,
                            recentSegments = updatedTrail,
                            cols = visibleCols,
                            rows = visibleRows,
                            random = rng
                        )
                        activeSegment = GridSegment(currentFrom, currentTo)
                    }
                    activeProgress = progress
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    var lastAnchor by remember { mutableStateOf(touchPosition) }
    var wasTouching by remember { mutableStateOf(touchPosition != null) }
    val anchorAnim = remember { Animatable(touchPosition ?: Offset.Zero, Offset.VectorConverter) }

    LaunchedEffect(touchPosition) {
        if (touchPosition != null) {
            val isFreshTouch = !wasTouching || lastAnchor == null
            lastAnchor = touchPosition
            wasTouching = true
            if (isFreshTouch) {
                anchorAnim.snapTo(touchPosition)
            } else {
                anchorAnim.animateTo(
                    targetValue = touchPosition,
                    animationSpec = spring(
                        dampingRatio = 0.85f,
                        stiffness = 420f
                    )
                )
            }
        } else {
            wasTouching = false
        }
    }

    val targetWarp = if (touchPosition != null) warpIntensity.coerceIn(0f, 1f) else 0f
    val animatedWarp by animateFloatAsState(
        targetValue = targetWarp,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = 200f
        ),
        label = "dotGridWarpIntensity"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { intSize ->
                if (spacingPxForBounds > 0f) {
                    val cols = ((intSize.width / spacingPxForBounds - 0.5f).toInt() + 1).coerceAtLeast(0)
                    val rows = ((intSize.height / spacingPxForBounds - 0.5f).toInt() + 1).coerceAtLeast(0)
                    if (cols != visibleCols) visibleCols = cols
                    if (rows != visibleRows) visibleRows = rows
                }
            }
    ) {
        drawRect(color = backgroundColor)

        val spacingPx = gridSpacingDp.toPx()
        if (spacingPx <= 0f) return@Canvas

        val baseRadiusPx = BaseDotRadius.toPx()
        val radiusPx = WarpInfluenceRadius.toPx()
        val maxDisplacementPx = MaxWarpDisplacement.toPx() * animatedWarp
        val positiveWarp = animatedWarp.coerceIn(0f, 1f)
        val anchor = if (lastAnchor != null) anchorAnim.value else touchPosition
        val applyWarp = anchor != null && abs(animatedWarp) > 0.001f

        fun warpedDot(col: Int, row: Int): WarpedDotResult {
            val baseX = (col + 0.5f) * spacingPx
            val baseY = (row + 0.5f) * spacingPx
            if (!applyWarp || anchor == null) {
                return WarpedDotResult(Offset(baseX, baseY), 0f)
            }
            val dx = baseX - anchor.x
            val dy = baseY - anchor.y
            val dist = hypot(dx, dy)
            if (dist <= 0.001f || dist >= radiusPx) {
                return WarpedDotResult(Offset(baseX, baseY), 0f)
            }
            val t = (dist / radiusPx).coerceIn(0f, 1f)
            val oneMinusT = 1f - t
            val rawFalloff = oneMinusT * oneMinusT * sin(t * PI).toFloat()
            val normalizedFalloff = (rawFalloff / FalloffPeakNormalization).coerceIn(0f, 1f)
            val push = maxDisplacementPx * normalizedFalloff
            val invDist = 1f / dist
            return WarpedDotResult(
                offset = Offset(
                    x = baseX + dx * invDist * push,
                    y = baseY + dy * invDist * push
                ),
                normalizedFalloff = normalizedFalloff
            )
        }

        // Draw subtle wandering background line trail using the same warped dot coordinates.
        val currentActive = activeSegment
        val lineStrokePx = WanderingLineStrokeWidth.toPx()
        val p = activeProgress.coerceIn(0f, 1f)
        val trail = trailSegments
        val trailCount = trail.size

        for (i in 0 until trailCount) {
            val seg = trail[i]
            val stepsBack = trailCount - i
            val continuousAge = (stepsBack - 1) + p
            val alphaFraction = (1f - continuousAge / MaxTrailSegments.toFloat()).coerceIn(0f, 1f)
            val segAlpha = MaxWanderingLineAlpha * alphaFraction
            if (segAlpha > 0.004f) {
                val startPos = warpedDot(seg.from.col, seg.from.row).offset
                val endPos = warpedDot(seg.to.col, seg.to.row).offset
                drawLine(
                    color = lineColor.copy(alpha = segAlpha),
                    start = startPos,
                    end = endPos,
                    strokeWidth = lineStrokePx,
                    cap = StrokeCap.Round
                )
            }
        }

        if (currentActive != null && p > 0.001f) {
            val smoothStep = p * p * (3f - 2f * p)
            val easedP = 0.6f * p + 0.4f * smoothStep
            val startPos = warpedDot(currentActive.from.col, currentActive.from.row).offset
            val targetPos = warpedDot(currentActive.to.col, currentActive.to.row).offset
            val headPos = lerpOffset(startPos, targetPos, easedP)
            drawLine(
                color = lineColor.copy(alpha = MaxWanderingLineAlpha),
                start = startPos,
                end = headPos,
                strokeWidth = lineStrokePx,
                cap = StrokeCap.Round
            )
        }

        val maxCol = (size.width / spacingPx).toInt() + 1
        val maxRow = (size.height / spacingPx).toInt() + 1

        for (row in 0..maxRow) {
            for (col in 0..maxCol) {
                val warped = warpedDot(col, row)
                val drawX = warped.offset.x
                val drawY = warped.offset.y
                val emphasis = warped.normalizedFalloff * positiveWarp
                val dotRadius = if (emphasis > 0.001f) {
                    baseRadiusPx * (1f + 0.55f * emphasis)
                } else {
                    baseRadiusPx
                }
                val dotColor = if (emphasis > 0.001f) {
                    lerp(baseDotColor, highlightDotColor, (emphasis * 0.7f).coerceIn(0f, 1f))
                } else {
                    baseDotColor
                }

                if (
                    drawX >= -dotRadius &&
                    drawX <= size.width + dotRadius &&
                    drawY >= -dotRadius &&
                    drawY <= size.height + dotRadius
                ) {
                    drawCircle(
                        color = dotColor,
                        radius = dotRadius,
                        center = Offset(drawX, drawY)
                    )
                }
            }
        }
    }
}

private fun GridPoint.isInside(cols: Int, rows: Int): Boolean {
    return col in 0 until cols && row in 0 until rows
}

private fun pickNextNeighbor(
    from: GridPoint,
    previous: GridPoint?,
    recentSegments: List<GridSegment>,
    cols: Int,
    rows: Int,
    random: Random
): GridPoint {
    val validNeighbors = ArrayList<GridPoint>(8)
    for (dr in -1..1) {
        for (dc in -1..1) {
            if (dc == 0 && dr == 0) continue
            val nc = from.col + dc
            val nr = from.row + dr
            if (nc in 0 until cols && nr in 0 until rows) {
                validNeighbors.add(GridPoint(nc, nr))
            }
        }
    }

    if (validNeighbors.isEmpty()) return from

    val nonBacktrack = if (previous != null) {
        validNeighbors.filter { it != previous }
    } else {
        validNeighbors
    }
    val candidates = nonBacktrack.ifEmpty { validNeighbors }

    val recentlyVisited = buildSet {
        for (seg in recentSegments) {
            add(seg.from)
            add(seg.to)
        }
    }
    val freshCandidates = candidates.filter { it !in recentlyVisited }
    val pool = freshCandidates.ifEmpty { candidates }

    return pool[random.nextInt(pool.size)]
}
