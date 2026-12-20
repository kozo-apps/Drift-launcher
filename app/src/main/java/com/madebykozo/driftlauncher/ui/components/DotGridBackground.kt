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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.madebykozo.driftlauncher.model.GRID_SPACING_DP
import com.madebykozo.driftlauncher.ui.theme.DarkGridBackgroundColor
import com.madebykozo.driftlauncher.ui.theme.DarkGridDotColor
import com.madebykozo.driftlauncher.ui.theme.LightGridBackgroundColor
import com.madebykozo.driftlauncher.ui.theme.LightGridDotColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

private val BaseDotRadius = 1.7.dp
private val WarpInfluenceRadius = 175.dp
private val MaxWarpDisplacement = 28.dp

private val DarkGridHighlightDotColor = Color(0xFF9EA4B8)
private val LightGridHighlightDotColor = Color(0xFF6B7080)

// Peak of (1 - t)^2 * sin(PI * t) on [0, 1] occurs near t = 0.273 with value ~0.4005.
private const val FalloffPeakNormalization = 0.4005f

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
                        stiffness = 700f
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
            dampingRatio = 0.62f,
            stiffness = 360f
        ),
        label = "dotGridWarpIntensity"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = backgroundColor)

        val spacingPx = gridSpacingDp.toPx()
        if (spacingPx <= 0f) return@Canvas

        val baseRadiusPx = BaseDotRadius.toPx()
        val radiusPx = WarpInfluenceRadius.toPx()
        val maxDisplacementPx = MaxWarpDisplacement.toPx() * animatedWarp
        val positiveWarp = animatedWarp.coerceIn(0f, 1f)
        val anchor = if (lastAnchor != null) anchorAnim.value else touchPosition
        val applyWarp = anchor != null && abs(animatedWarp) > 0.001f

        val maxCol = (size.width / spacingPx).toInt() + 1
        val maxRow = (size.height / spacingPx).toInt() + 1

        for (row in 0..maxRow) {
            val baseY = (row + 0.5f) * spacingPx
            for (col in 0..maxCol) {
                val baseX = (col + 0.5f) * spacingPx
                var drawX = baseX
                var drawY = baseY
                var dotRadius = baseRadiusPx
                var dotColor = baseDotColor

                if (applyWarp && anchor != null) {
                    val dx = baseX - anchor.x
                    val dy = baseY - anchor.y
                    val dist = hypot(dx, dy)
                    if (dist > 0.001f && dist < radiusPx) {
                        val t = (dist / radiusPx).coerceIn(0f, 1f)
                        val oneMinusT = 1f - t
                        val rawFalloff = oneMinusT * oneMinusT * sin(t * PI).toFloat()
                        val normalizedFalloff = (rawFalloff / FalloffPeakNormalization).coerceIn(0f, 1f)
                        val push = maxDisplacementPx * normalizedFalloff
                        val invDist = 1f / dist
                        drawX = baseX + dx * invDist * push
                        drawY = baseY + dy * invDist * push

                        val emphasis = normalizedFalloff * positiveWarp
                        dotRadius = baseRadiusPx * (1f + 0.55f * emphasis)
                        if (emphasis > 0.001f) {
                            dotColor = lerp(baseDotColor, highlightDotColor, (emphasis * 0.7f).coerceIn(0f, 1f))
                        }
                    }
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
