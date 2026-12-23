package com.madebykozo.driftlauncher.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private val BaseDotRadius = 1.5.dp
private val WarpInfluenceRadius = 175.dp
private val MaxWarpDisplacement = 28.dp
private val WanderingLineStrokeWidth = 1.4.dp

private const val WanderingSegmentDurationMs = 1600f
private const val MaxTrailSegments = 7
private const val MaxWanderingLineAlpha = 0.45f
private const val PiFloat = PI.toFloat()

private val DarkGridHighlightDotColor = Color(0xFF7D8294)
private val LightGridHighlightDotColor = Color(0xFF747A8A)

private val AnchorSpringSpec = spring<Offset>(
    dampingRatio = 0.85f,
    stiffness = 420f
)
private val WarpSpringSpec = spring<Float>(
    dampingRatio = 0.72f,
    stiffness = 200f
)

// Peak of (1 - t)^2 * sin(PI * t) on [0, 1] occurs near t = 0.273 with value ~0.4005.
private const val FalloffPeakNormalization = 0.4005f

private class StaticGridBitmapCache {
    private var imageBitmap: ImageBitmap? = null
    private var cachedWidthPx: Int = 0
    private var cachedHeightPx: Int = 0
    private var cachedBackgroundArgb: Int = 0
    private var cachedBaseDotArgb: Int = 0
    private var cachedSpacingPx: Float = 0f
    private var cachedBaseRadiusPx: Float = 0f

    fun getOrBuild(
        widthPx: Int,
        heightPx: Int,
        spacingPx: Float,
        baseRadiusPx: Float,
        backgroundColor: Color,
        baseDotColor: Color
    ): ImageBitmap? {
        if (widthPx <= 0 || heightPx <= 0 || spacingPx <= 0f) return null

        val backgroundArgb = backgroundColor.toArgb()
        val baseDotArgb = baseDotColor.toArgb()
        val existing = imageBitmap
        if (
            existing != null &&
            cachedWidthPx == widthPx &&
            cachedHeightPx == heightPx &&
            cachedBackgroundArgb == backgroundArgb &&
            cachedBaseDotArgb == baseDotArgb &&
            cachedSpacingPx == spacingPx &&
            cachedBaseRadiusPx == baseRadiusPx
        ) {
            return existing
        }

        val newBitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val androidCanvas = AndroidCanvas(newBitmap)
        androidCanvas.drawColor(backgroundArgb)

        val dotPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            style = AndroidPaint.Style.FILL
            color = baseDotArgb
        }

        val maxCol = (widthPx / spacingPx).toInt() + 1
        val maxRow = (heightPx / spacingPx).toInt() + 1
        val widthF = widthPx.toFloat()
        val heightF = heightPx.toFloat()

        for (row in 0..maxRow) {
            val cy = (row + 0.5f) * spacingPx
            if (cy < -baseRadiusPx || cy > heightF + baseRadiusPx) continue
            for (col in 0..maxCol) {
                val cx = (col + 0.5f) * spacingPx
                if (cx >= -baseRadiusPx && cx <= widthF + baseRadiusPx) {
                    androidCanvas.drawCircle(cx, cy, baseRadiusPx, dotPaint)
                }
            }
        }

        val newImageBitmap = newBitmap.asImageBitmap()
        newImageBitmap.prepareToDraw()
        imageBitmap = newImageBitmap
        cachedWidthPx = widthPx
        cachedHeightPx = heightPx
        cachedBackgroundArgb = backgroundArgb
        cachedBaseDotArgb = baseDotArgb
        cachedSpacingPx = spacingPx
        cachedBaseRadiusPx = baseRadiusPx
        return newImageBitmap
    }

    fun clear() {
        imageBitmap = null
        cachedWidthPx = 0
        cachedHeightPx = 0
        cachedBackgroundArgb = 0
        cachedBaseDotArgb = 0
        cachedSpacingPx = 0f
        cachedBaseRadiusPx = 0f
    }
}

private class WanderingLineState {
    val trailFromCol = IntArray(MaxTrailSegments)
    val trailFromRow = IntArray(MaxTrailSegments)
    val trailToCol = IntArray(MaxTrailSegments)
    val trailToRow = IntArray(MaxTrailSegments)
    var trailHead: Int = 0
    var trailCount: Int = 0

    var hasActive: Boolean = false
    var activeFromCol: Int = 0
    var activeFromRow: Int = 0
    var activeToCol: Int = 0
    var activeToRow: Int = 0

    // Pre-allocated scratch buffers for pickNextNeighbor (at most 8 neighbors).
    val validCols = IntArray(8)
    val validRows = IntArray(8)
    val candidateCols = IntArray(8)
    val candidateRows = IntArray(8)
    val freshCols = IntArray(8)
    val freshRows = IntArray(8)

    // Observed strictly inside Canvas draw block — zero recompositions per frame.
    val activeProgressState = mutableFloatStateOf(0f)

    fun clear() {
        trailHead = 0
        trailCount = 0
        hasActive = false
        activeProgressState.floatValue = 0f
    }

    fun pushTrailSegment(fromCol: Int, fromRow: Int, toCol: Int, toRow: Int) {
        val writeIndex = if (trailCount < MaxTrailSegments) {
            val idx = (trailHead + trailCount) % MaxTrailSegments
            trailCount++
            idx
        } else {
            val idx = trailHead
            trailHead = (trailHead + 1) % MaxTrailSegments
            idx
        }
        trailFromCol[writeIndex] = fromCol
        trailFromRow[writeIndex] = fromRow
        trailToCol[writeIndex] = toCol
        trailToRow[writeIndex] = toRow
    }

    private fun isRecentlyVisited(col: Int, row: Int): Boolean {
        for (i in 0 until trailCount) {
            val idx = (trailHead + i) % MaxTrailSegments
            if (
                (trailFromCol[idx] == col && trailFromRow[idx] == row) ||
                (trailToCol[idx] == col && trailToRow[idx] == row)
            ) {
                return true
            }
        }
        return false
    }

    fun pickNextNeighbor(
        fromCol: Int,
        fromRow: Int,
        prevCol: Int,
        prevRow: Int,
        hasPrev: Boolean,
        cols: Int,
        rows: Int,
        random: Random
    ) {
        var validCount = 0
        for (dr in -1..1) {
            for (dc in -1..1) {
                if (dc == 0 && dr == 0) continue
                val nc = fromCol + dc
                val nr = fromRow + dr
                if (nc in 0 until cols && nr in 0 until rows) {
                    validCols[validCount] = nc
                    validRows[validCount] = nr
                    validCount++
                }
            }
        }

        if (validCount == 0) {
            activeFromCol = fromCol
            activeFromRow = fromRow
            activeToCol = fromCol
            activeToRow = fromRow
            hasActive = true
            return
        }

        var candidateCount = 0
        if (hasPrev) {
            for (i in 0 until validCount) {
                if (validCols[i] != prevCol || validRows[i] != prevRow) {
                    candidateCols[candidateCount] = validCols[i]
                    candidateRows[candidateCount] = validRows[i]
                    candidateCount++
                }
            }
        }
        if (candidateCount == 0) {
            for (i in 0 until validCount) {
                candidateCols[i] = validCols[i]
                candidateRows[i] = validRows[i]
            }
            candidateCount = validCount
        }

        var freshCount = 0
        for (i in 0 until candidateCount) {
            val c = candidateCols[i]
            val r = candidateRows[i]
            if (!isRecentlyVisited(c, r)) {
                freshCols[freshCount] = c
                freshRows[freshCount] = r
                freshCount++
            }
        }

        val nextCol: Int
        val nextRow: Int
        if (freshCount > 0) {
            val chosen = random.nextInt(freshCount)
            nextCol = freshCols[chosen]
            nextRow = freshRows[chosen]
        } else {
            val chosen = random.nextInt(candidateCount)
            nextCol = candidateCols[chosen]
            nextRow = candidateRows[chosen]
        }

        activeFromCol = fromCol
        activeFromRow = fromRow
        activeToCol = nextCol
        activeToRow = nextRow
        hasActive = true
    }
}

private fun computeWarpedDotOffset(
    col: Int,
    row: Int,
    spacingPx: Float,
    applyWarp: Boolean,
    anchorX: Float,
    anchorY: Float,
    radiusPx: Float,
    radiusSq: Float,
    maxDisplacementPx: Float
): Offset {
    val baseX = (col + 0.5f) * spacingPx
    val baseY = (row + 0.5f) * spacingPx
    if (!applyWarp) return Offset(baseX, baseY)

    val dx = baseX - anchorX
    val dy = baseY - anchorY
    val distSq = dx * dx + dy * dy
    if (distSq <= 0.000001f || distSq >= radiusSq) return Offset(baseX, baseY)

    val dist = sqrt(distSq)
    val t = (dist / radiusPx).coerceIn(0f, 1f)
    val oneMinusT = 1f - t
    val rawFalloff = oneMinusT * oneMinusT * sin(t * PiFloat)
    val normalizedFalloff = (rawFalloff / FalloffPeakNormalization).coerceIn(0f, 1f)
    val push = maxDisplacementPx * normalizedFalloff
    val invDist = 1f / dist
    return Offset(
        x = baseX + dx * invDist * push,
        y = baseY + dy * invDist * push
    )
}

@Composable
fun DotGridBackground(
    isDarkTheme: Boolean,
    touchPositionProvider: () -> Offset?,
    warpIntensityProvider: () -> Float,
    modifier: Modifier = Modifier,
    gridSpacingDp: Dp = GRID_SPACING_DP.dp,
    isPaused: Boolean = false
) {
    val backgroundColor = if (isDarkTheme) DarkGridBackgroundColor else LightGridBackgroundColor
    val baseDotColor = if (isDarkTheme) DarkGridDotColor else LightGridDotColor
    val highlightDotColor = if (isDarkTheme) DarkGridHighlightDotColor else LightGridHighlightDotColor
    val lineColor = if (isDarkTheme) DarkGridLineColor else LightGridLineColor

    val density = LocalDensity.current
    val spacingPxForBounds = with(density) { gridSpacingDp.toPx() }

    var visibleCols by remember { mutableIntStateOf(0) }
    var visibleRows by remember { mutableIntStateOf(0) }

    val staticGridCache = remember { StaticGridBitmapCache() }
    DisposableEffect(staticGridCache) {
        onDispose {
            staticGridCache.clear()
        }
    }

    val wanderingLineState = remember { WanderingLineState() }

    LaunchedEffect(visibleCols, visibleRows, isPaused) {
        if (visibleCols < 2 || visibleRows < 2) {
            wanderingLineState.clear()
            return@LaunchedEffect
        }
        if (isPaused) {
            // Freeze exact trail & progress without scheduling VSync frames while offscreen/backgrounded.
            return@LaunchedEffect
        }

        val rng = Random(System.nanoTime())
        var prevCol = 0
        var prevRow = 0
        var hasPrev = false

        val canReuseActive = wanderingLineState.hasActive &&
            wanderingLineState.activeFromCol in 0 until visibleCols &&
            wanderingLineState.activeFromRow in 0 until visibleRows &&
            wanderingLineState.activeToCol in 0 until visibleCols &&
            wanderingLineState.activeToRow in 0 until visibleRows

        if (canReuseActive) {
            if (wanderingLineState.trailCount > 0) {
                val lastIdx = (wanderingLineState.trailHead + wanderingLineState.trailCount - 1) % MaxTrailSegments
                prevCol = wanderingLineState.trailFromCol[lastIdx]
                prevRow = wanderingLineState.trailFromRow[lastIdx]
                hasPrev = true
            }
        } else {
            val startCol = (visibleCols / 2).coerceIn(0, visibleCols - 1)
            val startRow = (visibleRows / 2).coerceIn(0, visibleRows - 1)
            wanderingLineState.clear()
            wanderingLineState.pickNextNeighbor(
                fromCol = startCol,
                fromRow = startRow,
                prevCol = 0,
                prevRow = 0,
                hasPrev = false,
                cols = visibleCols,
                rows = visibleRows,
                random = rng
            )
        }

        var progress = wanderingLineState.activeProgressState.floatValue.coerceIn(0f, 1f)
        var lastFrameNanos = 0L

        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dtMs = ((frameNanos - lastFrameNanos) / 1_000_000f).coerceIn(0f, 100f)
                    progress += dtMs / WanderingSegmentDurationMs

                    while (progress >= 1f) {
                        progress -= 1f
                        val finishedFromCol = wanderingLineState.activeFromCol
                        val finishedFromRow = wanderingLineState.activeFromRow
                        val finishedToCol = wanderingLineState.activeToCol
                        val finishedToRow = wanderingLineState.activeToRow

                        wanderingLineState.pushTrailSegment(
                            fromCol = finishedFromCol,
                            fromRow = finishedFromRow,
                            toCol = finishedToCol,
                            toRow = finishedToRow
                        )

                        prevCol = finishedFromCol
                        prevRow = finishedFromRow
                        hasPrev = true

                        wanderingLineState.pickNextNeighbor(
                            fromCol = finishedToCol,
                            fromRow = finishedToRow,
                            prevCol = prevCol,
                            prevRow = prevRow,
                            hasPrev = hasPrev,
                            cols = visibleCols,
                            rows = visibleRows,
                            random = rng
                        )
                    }
                    wanderingLineState.activeProgressState.floatValue = progress
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    val anchorAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val warpAnim = remember { Animatable(0f) }
    val hasAnchorState = remember { mutableStateOf(false) }

    val latestTouchProvider = rememberUpdatedState(touchPositionProvider)
    val latestWarpProvider = rememberUpdatedState(warpIntensityProvider)

    LaunchedEffect(isPaused) {
        if (isPaused) {
            if (warpAnim.value != 0f) {
                warpAnim.snapTo(0f)
            }
            return@LaunchedEffect
        }

        var wasTouching = false
        var lastTargetAnchor: Offset? = null
        var anchorJob: Job? = null
        var warpJob: Job? = null
        var lastTargetWarp = warpAnim.value

        snapshotFlow {
            latestTouchProvider.value() to latestWarpProvider.value()
        }.collect { (touchPos, intensity) ->
            val targetWarp = if (touchPos != null) intensity.coerceIn(0f, 1f) else 0f

            if (touchPos != null) {
                val isFreshTouch = !wasTouching || !hasAnchorState.value
                hasAnchorState.value = true
                wasTouching = true
                if (isFreshTouch) {
                    anchorJob?.cancel()
                    anchorJob = null
                    lastTargetAnchor = touchPos
                    anchorAnim.snapTo(touchPos)
                } else if (lastTargetAnchor != touchPos) {
                    lastTargetAnchor = touchPos
                    anchorJob?.cancel()
                    anchorJob = launch {
                        anchorAnim.animateTo(
                            targetValue = touchPos,
                            animationSpec = AnchorSpringSpec
                        )
                    }
                }
            } else {
                wasTouching = false
                lastTargetAnchor = null
            }

            if (targetWarp != lastTargetWarp || warpAnim.targetValue != targetWarp) {
                lastTargetWarp = targetWarp
                warpJob?.cancel()
                warpJob = launch {
                    warpAnim.animateTo(
                        targetValue = targetWarp,
                        animationSpec = WarpSpringSpec
                    )
                }
            }
        }
    }

    // Isolate background redraws onto a dedicated RenderNode so wandering-line/warp invalidations never dirty foreground display lists.
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {}
            .onSizeChanged { intSize ->
                if (spacingPxForBounds > 0f) {
                    val cols = ((intSize.width / spacingPxForBounds - 0.5f).toInt() + 1).coerceAtLeast(0)
                    val rows = ((intSize.height / spacingPxForBounds - 0.5f).toInt() + 1).coerceAtLeast(0)
                    if (cols != visibleCols) visibleCols = cols
                    if (rows != visibleRows) visibleRows = rows
                }
            }
    ) {
        val spacingPx = gridSpacingDp.toPx()
        if (spacingPx <= 0f) return@Canvas

        val canvasWidthPx = size.width.roundToInt()
        val canvasHeightPx = size.height.roundToInt()
        if (canvasWidthPx <= 0 || canvasHeightPx <= 0) return@Canvas

        val baseRadiusPx = BaseDotRadius.toPx()
        val staticGridBitmap = staticGridCache.getOrBuild(
            widthPx = canvasWidthPx,
            heightPx = canvasHeightPx,
            spacingPx = spacingPx,
            baseRadiusPx = baseRadiusPx,
            backgroundColor = backgroundColor,
            baseDotColor = baseDotColor
        )

        if (staticGridBitmap != null) {
            drawImage(image = staticGridBitmap, topLeft = Offset.Zero)
        } else {
            drawRect(color = backgroundColor)
        }

        val animatedWarp = warpAnim.value
        val applyWarp = abs(animatedWarp) > 0.001f && hasAnchorState.value

        var anchorX = 0f
        var anchorY = 0f
        var radiusPx = 0f
        var radiusSq = 0f
        var maxDisplacementPx = 0f
        var positiveWarp = 0f
        var maskRadius = 0f

        if (applyWarp) {
            val anchor = anchorAnim.value
            anchorX = anchor.x
            anchorY = anchor.y
            radiusPx = WarpInfluenceRadius.toPx()
            radiusSq = radiusPx * radiusPx
            maxDisplacementPx = MaxWarpDisplacement.toPx() * animatedWarp
            positiveWarp = animatedWarp.coerceIn(0f, 1f)
            maskRadius = radiusPx + baseRadiusPx * 2.5f

            // Erase only static dots inside the warp influence circle before redrawing warped dots.
            drawCircle(
                color = backgroundColor,
                radius = maskRadius,
                center = anchor
            )
        }

        // Draw subtle wandering background line trail using inline warped dot coordinates.
        val lineStrokePx = WanderingLineStrokeWidth.toPx()
        val p = wanderingLineState.activeProgressState.floatValue.coerceIn(0f, 1f)
        val trailCount = wanderingLineState.trailCount
        val trailHead = wanderingLineState.trailHead

        for (i in 0 until trailCount) {
            val idx = (trailHead + i) % MaxTrailSegments
            val stepsBack = trailCount - i
            val continuousAge = (stepsBack - 1) + p
            val alphaFraction = (1f - continuousAge / MaxTrailSegments.toFloat()).coerceIn(0f, 1f)
            val segAlpha = MaxWanderingLineAlpha * alphaFraction
            if (segAlpha > 0.004f) {
                val startPos = computeWarpedDotOffset(
                    col = wanderingLineState.trailFromCol[idx],
                    row = wanderingLineState.trailFromRow[idx],
                    spacingPx = spacingPx,
                    applyWarp = applyWarp,
                    anchorX = anchorX,
                    anchorY = anchorY,
                    radiusPx = radiusPx,
                    radiusSq = radiusSq,
                    maxDisplacementPx = maxDisplacementPx
                )
                val endPos = computeWarpedDotOffset(
                    col = wanderingLineState.trailToCol[idx],
                    row = wanderingLineState.trailToRow[idx],
                    spacingPx = spacingPx,
                    applyWarp = applyWarp,
                    anchorX = anchorX,
                    anchorY = anchorY,
                    radiusPx = radiusPx,
                    radiusSq = radiusSq,
                    maxDisplacementPx = maxDisplacementPx
                )
                drawLine(
                    color = lineColor.copy(alpha = segAlpha),
                    start = startPos,
                    end = endPos,
                    strokeWidth = lineStrokePx,
                    cap = StrokeCap.Round
                )
            }
        }

        if (wanderingLineState.hasActive && p > 0.001f) {
            val smoothStep = p * p * (3f - 2f * p)
            val easedP = 0.6f * p + 0.4f * smoothStep
            val startPos = computeWarpedDotOffset(
                col = wanderingLineState.activeFromCol,
                row = wanderingLineState.activeFromRow,
                spacingPx = spacingPx,
                applyWarp = applyWarp,
                anchorX = anchorX,
                anchorY = anchorY,
                radiusPx = radiusPx,
                radiusSq = radiusSq,
                maxDisplacementPx = maxDisplacementPx
            )
            val targetPos = computeWarpedDotOffset(
                col = wanderingLineState.activeToCol,
                row = wanderingLineState.activeToRow,
                spacingPx = spacingPx,
                applyWarp = applyWarp,
                anchorX = anchorX,
                anchorY = anchorY,
                radiusPx = radiusPx,
                radiusSq = radiusSq,
                maxDisplacementPx = maxDisplacementPx
            )
            val headPos = Offset(
                x = startPos.x + (targetPos.x - startPos.x) * easedP,
                y = startPos.y + (targetPos.y - startPos.y) * easedP
            )
            drawLine(
                color = lineColor.copy(alpha = MaxWanderingLineAlpha),
                start = startPos,
                end = headPos,
                strokeWidth = lineStrokePx,
                cap = StrokeCap.Round
            )
        }

        if (!applyWarp) return@Canvas

        // Redraw ONLY dots inside the localized warp circle (~30-45 dots instead of 200+).
        val redrawRadius = maskRadius + baseRadiusPx
        val redrawRadiusSq = redrawRadius * redrawRadius
        val maxCol = (size.width / spacingPx).toInt() + 1
        val maxRow = (size.height / spacingPx).toInt() + 1

        val minWarpCol = floor(((anchorX - redrawRadius) / spacingPx) - 0.5f).toInt().coerceIn(0, maxCol)
        val maxWarpCol = ceil(((anchorX + redrawRadius) / spacingPx) - 0.5f).toInt().coerceIn(0, maxCol)
        val minWarpRow = floor(((anchorY - redrawRadius) / spacingPx) - 0.5f).toInt().coerceIn(0, maxRow)
        val maxWarpRow = ceil(((anchorY + redrawRadius) / spacingPx) - 0.5f).toInt().coerceIn(0, maxRow)

        for (row in minWarpRow..maxWarpRow) {
            val baseY = (row + 0.5f) * spacingPx
            val dy = baseY - anchorY
            val dySq = dy * dy
            for (col in minWarpCol..maxWarpCol) {
                val baseX = (col + 0.5f) * spacingPx
                val dx = baseX - anchorX
                val distSq = dx * dx + dySq
                if (distSq > redrawRadiusSq) continue

                var drawX = baseX
                var drawY = baseY
                var normalizedFalloff = 0f

                if (distSq > 0.000001f && distSq < radiusSq) {
                    val dist = sqrt(distSq)
                    val t = (dist / radiusPx).coerceIn(0f, 1f)
                    val oneMinusT = 1f - t
                    val rawFalloff = oneMinusT * oneMinusT * sin(t * PiFloat)
                    normalizedFalloff = (rawFalloff / FalloffPeakNormalization).coerceIn(0f, 1f)
                    val push = maxDisplacementPx * normalizedFalloff
                    val invDist = 1f / dist
                    drawX = baseX + dx * invDist * push
                    drawY = baseY + dy * invDist * push
                }

                val emphasis = normalizedFalloff * positiveWarp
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
