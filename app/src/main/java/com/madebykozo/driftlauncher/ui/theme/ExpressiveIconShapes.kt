package com.madebykozo.driftlauncher.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val ExpressiveIconPolygons: List<RoundedPolygon> = listOf(
    MaterialShapes.Circle,
    MaterialShapes.Cookie9Sided,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.SoftBurst,
    MaterialShapes.Pill,
    MaterialShapes.Slanted,
    MaterialShapes.Gem,
    MaterialShapes.Cookie6Sided
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun expressiveIconPolygon(index: Int): RoundedPolygon {
    val safeIndex = Math.floorMod(index, ExpressiveIconPolygons.size)
    return ExpressiveIconPolygons[safeIndex]
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberExpressiveIconShape(index: Int): Shape {
    return expressiveIconPolygon(index).toShape()
}

@Composable
fun ExpressiveAppIcon(
    icon: ImageBitmap?,
    label: String,
    shapeIndex: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    val shape = rememberExpressiveIconShape(shapeIndex)

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = label,
                modifier = Modifier.fillMaxSize(0.68f),
                contentScale = ContentScale.Fit
            )
        } else {
            val monogram = label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            val textStyle = if (size < 44.dp) {
                MaterialTheme.typography.titleMedium
            } else {
                MaterialTheme.typography.titleLarge
            }
            Text(
                text = monogram,
                style = textStyle,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
