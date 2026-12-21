package com.madebykozo.driftlauncher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.madebykozo.driftlauncher.ui.theme.rememberExpressiveIconShape

@Composable
fun ShapeProgressRing(
    shapeIndex: Int,
    progress: Float,
    modifier: Modifier = Modifier,
    strokeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
    strokeWidth: Dp = 4.dp,
    rotationDegrees: Float = 0f
) {
    if (progress <= 0f) return

    val clampedProgress = progress.coerceIn(0f, 1f)
    val shape = rememberExpressiveIconShape(shapeIndex)
    val shapePath = remember { Path() }
    val progressPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Canvas(
        modifier = modifier.graphicsLayer {
            rotationZ = rotationDegrees
        }
    ) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas

        val strokePx = strokeWidth.toPx().coerceAtLeast(1f)
        val inset = strokePx / 2f
        val outlineSize = Size(
            width = (size.width - strokePx).coerceAtLeast(1f),
            height = (size.height - strokePx).coerceAtLeast(1f)
        )

        shapePath.reset()
        when (val outline = shape.createOutline(outlineSize, layoutDirection, this)) {
            is Outline.Generic -> shapePath.addPath(outline.path)
            is Outline.Rounded -> shapePath.addRoundRect(outline.roundRect)
            is Outline.Rectangle -> shapePath.addRect(outline.rect)
        }

        pathMeasure.setPath(shapePath, forceClosed = true)
        val totalLength = pathMeasure.length
        if (totalLength <= 0f) return@Canvas

        val strokeStyle = Stroke(
            width = strokePx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        translate(left = inset, top = inset) {
            drawPath(
                path = shapePath,
                color = trackColor,
                style = strokeStyle
            )

            if (clampedProgress >= 0.999f) {
                drawPath(
                    path = shapePath,
                    color = strokeColor,
                    style = strokeStyle
                )
            } else {
                progressPath.reset()
                val hasSegment = pathMeasure.getSegment(
                    startDistance = 0f,
                    stopDistance = totalLength * clampedProgress,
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
