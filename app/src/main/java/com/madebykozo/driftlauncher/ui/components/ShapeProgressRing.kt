package com.madebykozo.driftlauncher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.madebykozo.driftlauncher.ui.theme.CachedExpressiveShapePath
import com.madebykozo.driftlauncher.ui.theme.getCachedExpressiveShapePath
import kotlin.math.roundToInt

private class ProgressRingDrawCache {
    var pathMeasure: PathMeasure? = null
    var progressPath: Path? = null
    var boundPath: Path? = null
    var cachedShapeIndex: Int = Int.MIN_VALUE
    var cachedWidthPxInt: Int = -1
    var cachedHeightPxInt: Int = -1
    var cachedShape: CachedExpressiveShapePath? = null

    fun resolveShape(
        shapeIndex: Int,
        outlineWidth: Float,
        outlineHeight: Float
    ): CachedExpressiveShapePath {
        val widthPxInt = outlineWidth.roundToInt().coerceAtLeast(1)
        val heightPxInt = outlineHeight.roundToInt().coerceAtLeast(1)
        val existing = cachedShape
        if (
            existing != null &&
            cachedShapeIndex == shapeIndex &&
            cachedWidthPxInt == widthPxInt &&
            cachedHeightPxInt == heightPxInt
        ) {
            return existing
        }
        val resolved = getCachedExpressiveShapePath(
            shapeIndex = shapeIndex,
            widthPx = widthPxInt.toFloat(),
            heightPx = heightPxInt.toFloat()
        )
        cachedShapeIndex = shapeIndex
        cachedWidthPxInt = widthPxInt
        cachedHeightPxInt = heightPxInt
        cachedShape = resolved
        return resolved
    }
}

@Composable
fun ShapeProgressRing(
    shapeIndex: Int,
    size: Dp,
    progressProvider: () -> Float,
    rotationDegreesProvider: () -> Float = { 0f },
    modifier: Modifier = Modifier,
    strokeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
    strokeWidth: Dp = 4.dp
) {
    ShapeProgressRing(
        shapeIndex = shapeIndex,
        progress = 0f,
        progressProvider = progressProvider,
        modifier = modifier.size(size),
        strokeColor = strokeColor,
        trackColor = trackColor,
        strokeWidth = strokeWidth,
        rotationDegrees = 0f,
        rotationDegreesProvider = rotationDegreesProvider
    )
}

@Composable
fun ShapeProgressRing(
    shapeIndex: Int,
    progress: Float = 0f,
    progressProvider: (() -> Float)? = null,
    modifier: Modifier = Modifier,
    strokeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
    strokeWidth: Dp = 4.dp,
    rotationDegrees: Float = 0f,
    rotationDegreesProvider: (() -> Float)? = null
) {
    if (progressProvider == null && progress <= 0f) return

    val density = LocalDensity.current
    val strokePx = with(density) { strokeWidth.toPx().coerceAtLeast(1f) }
    val strokeStyle = remember(strokePx) {
        Stroke(
            width = strokePx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    }
    val drawCache = remember { ProgressRingDrawCache() }

    Canvas(
        modifier = modifier.graphicsLayer {
            val activeProgress = progressProvider?.invoke() ?: progress
            if (activeProgress > 0f) {
                alpha = 1f
                rotationZ = rotationDegreesProvider?.invoke() ?: rotationDegrees
            } else {
                // Fast-reject idle RenderNode and avoid subscribing to rotationDegreesProvider while progress <= 0f.
                alpha = 0f
            }
        }
    ) {
        val activeProgress = (progressProvider?.invoke() ?: progress).coerceIn(0f, 1f)
        if (activeProgress <= 0f) return@Canvas
        if (size.width <= 0f || size.height <= 0f) return@Canvas

        val inset = strokePx * 0.5f
        val outlineWidth = (size.width - strokePx).coerceAtLeast(1f)
        val outlineHeight = (size.height - strokePx).coerceAtLeast(1f)

        val cachedShape = drawCache.resolveShape(
            shapeIndex = shapeIndex,
            outlineWidth = outlineWidth,
            outlineHeight = outlineHeight
        )
        val totalLength = cachedShape.totalLength
        if (totalLength <= 0f) return@Canvas

        val shapePath = cachedShape.path

        translate(left = inset, top = inset) {
            if (activeProgress >= 0.999f) {
                if (strokeColor.alpha < 0.999f) {
                    drawPath(
                        path = shapePath,
                        color = trackColor,
                        style = strokeStyle
                    )
                }
                drawPath(
                    path = shapePath,
                    color = strokeColor,
                    style = strokeStyle
                )
            } else {
                drawPath(
                    path = shapePath,
                    color = trackColor,
                    style = strokeStyle
                )

                val pathMeasure = drawCache.pathMeasure ?: PathMeasure().also {
                    drawCache.pathMeasure = it
                }
                if (drawCache.boundPath !== shapePath) {
                    pathMeasure.setPath(shapePath, forceClosed = true)
                    drawCache.boundPath = shapePath
                }

                val progressPath = drawCache.progressPath ?: Path().also {
                    drawCache.progressPath = it
                }
                progressPath.rewind()
                val hasSegment = pathMeasure.getSegment(
                    startDistance = 0f,
                    stopDistance = totalLength * activeProgress,
                    destination = progressPath,
                    startWithMoveTo = true
                )
                if (hasSegment) {
                    drawPath(
                        path = progressPath,
                        color = strokeColor,
                        style = strokeStyle
                    )
                }
            }
        }
    }
}
