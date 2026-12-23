package com.madebykozo.driftlauncher.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix as AndroidMatrix
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.RectF as AndroidRectF
import android.util.LongSparseArray
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import kotlin.math.roundToInt

private const val MaxCachedShapePaths = 96
private const val MaxCachedShapeBitmaps = 64

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val ExpressiveIconPolygons: List<RoundedPolygon> = listOf(
    MaterialShapes.Circle,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.Cookie9Sided,
    MaterialShapes.Flower,
    MaterialShapes.Puffy,
    MaterialShapes.Pill,
    MaterialShapes.Cookie6Sided,
    MaterialShapes.Oval
)

val MonochromeColorFilter: ColorFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply { setToSaturation(0f) }
)

data class CachedExpressiveShapePath(
    val path: Path,
    val totalLength: Float
)

private data class ShapeBitmapKey(
    val safeIndex: Int,
    val colorArgb: Int,
    val sizePxInt: Int
)

private val ExpressiveIconAndroidUnitPaths: Array<AndroidPath> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    Array(ExpressiveIconPolygons.size) { index ->
        ExpressiveIconPolygons[index].toPath()
    }
}

private val ExpressiveIconUnitPaths: Array<Path> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    Array(ExpressiveIconPolygons.size) { index ->
        AndroidPath(ExpressiveIconAndroidUnitPaths[index]).asComposePath()
    }
}

private val shapePathCacheLock = Any()
private val shapePathCache = LongSparseArray<CachedExpressiveShapePath>(MaxCachedShapePaths)
private val shapePathEvictionRing = LongArray(MaxCachedShapePaths)
private var shapePathRingCursor = 0

private val shapeBitmapCacheLock = Any()
private val shapeBitmapCache = object : LinkedHashMap<ShapeBitmapKey, ImageBitmap>(
    MaxCachedShapeBitmaps + 1,
    0.75f,
    true
) {
    override fun removeEldestEntry(
        eldest: MutableMap.MutableEntry<ShapeBitmapKey, ImageBitmap>?
    ): Boolean = size > MaxCachedShapeBitmaps
}

private fun packShapePathKey(safeIndex: Int, widthPxInt: Int, heightPxInt: Int): Long {
    val w = widthPxInt.coerceIn(1, 0xFFFFF).toLong()
    val h = heightPxInt.coerceIn(1, 0xFFFFF).toLong()
    return (safeIndex.toLong() shl 40) or (w shl 20) or h
}

fun getCachedExpressiveShapePath(
    shapeIndex: Int,
    widthPx: Float,
    heightPx: Float
): CachedExpressiveShapePath {
    val safeIndex = Math.floorMod(shapeIndex, ExpressiveIconPolygons.size)
    val widthPxInt = widthPx.roundToInt().coerceAtLeast(1)
    val heightPxInt = heightPx.roundToInt().coerceAtLeast(1)
    val key = packShapePathKey(safeIndex, widthPxInt, heightPxInt)

    synchronized(shapePathCacheLock) {
        val existing = shapePathCache.get(key)
        if (existing != null) return existing
    }

    val unitPath = ExpressiveIconUnitPaths[safeIndex]
    val targetWidth = widthPxInt.toFloat()
    val targetHeight = heightPxInt.toFloat()
    val scaledPath = Path().apply {
        addPath(unitPath)
        val matrix = Matrix()
        matrix.scale(x = targetWidth, y = targetHeight)
        transform(matrix)
        val boundsCenter = getBounds().center
        val targetCenter = Offset(targetWidth * 0.5f, targetHeight * 0.5f)
        translate(targetCenter - boundsCenter)
    }
    val totalLength = PathMeasure().run {
        setPath(scaledPath, forceClosed = true)
        length
    }
    val created = CachedExpressiveShapePath(
        path = scaledPath,
        totalLength = totalLength
    )

    synchronized(shapePathCacheLock) {
        val raced = shapePathCache.get(key)
        if (raced != null) return raced

        if (shapePathCache.size() >= MaxCachedShapePaths) {
            val evictedKey = shapePathEvictionRing[shapePathRingCursor]
            shapePathCache.remove(evictedKey)
        }
        shapePathCache.put(key, created)
        shapePathEvictionRing[shapePathRingCursor] = key
        shapePathRingCursor = (shapePathRingCursor + 1) % MaxCachedShapePaths
    }
    return created
}

fun getCachedExpressiveShapeBitmap(
    shapeIndex: Int,
    colorArgb: Int,
    sizePxInt: Int
): ImageBitmap {
    val safeIndex = Math.floorMod(shapeIndex, ExpressiveIconPolygons.size)
    val clampedSizePx = sizePxInt.coerceAtLeast(1)
    val key = ShapeBitmapKey(
        safeIndex = safeIndex,
        colorArgb = colorArgb,
        sizePxInt = clampedSizePx
    )

    synchronized(shapeBitmapCacheLock) {
        val existing = shapeBitmapCache[key]
        if (existing != null) return existing
    }

    val created = renderExpressiveShapeBitmap(
        safeIndex = safeIndex,
        colorArgb = colorArgb,
        sizePxInt = clampedSizePx
    )

    synchronized(shapeBitmapCacheLock) {
        val raced = shapeBitmapCache[key]
        if (raced != null) return raced
        shapeBitmapCache[key] = created
        return created
    }
}

private fun renderExpressiveShapeBitmap(
    safeIndex: Int,
    colorArgb: Int,
    sizePxInt: Int
): ImageBitmap {
    val bitmap = Bitmap.createBitmap(sizePxInt, sizePxInt, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.DITHER_FLAG).apply {
        style = AndroidPaint.Style.FILL
        color = colorArgb
    }

    // Leave a 1px transparent gutter so GPU bilinear sampling during arbitrary rotationZ never clips tangent edges.
    val insetPx = if (sizePxInt >= 4) 1f else 0f
    val drawSpan = (sizePxInt - insetPx * 2f).coerceAtLeast(1f)
    val scaledPath = AndroidPath(ExpressiveIconAndroidUnitPaths[safeIndex])
    val matrix = AndroidMatrix()
    matrix.setScale(drawSpan, drawSpan)
    scaledPath.transform(matrix)

    val bounds = AndroidRectF()
    @Suppress("DEPRECATION")
    scaledPath.computeBounds(bounds, true)
    val targetCenter = sizePxInt * 0.5f
    scaledPath.offset(
        targetCenter - bounds.centerX(),
        targetCenter - bounds.centerY()
    )

    canvas.drawPath(scaledPath, paint)
    val imageBitmap = bitmap.asImageBitmap()
    imageBitmap.prepareToDraw()
    return imageBitmap
}

@Immutable
private class CachedExpressivePolygonShape(
    private val safeIndex: Int
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        if (size.width <= 0f || size.height <= 0f) {
            return Outline.Rectangle(Rect.Zero)
        }
        val cached = getCachedExpressiveShapePath(
            shapeIndex = safeIndex,
            widthPx = size.width,
            heightPx = size.height
        )
        return Outline.Generic(cached.path)
    }
}

private val CachedExpressiveIconShapes: Array<Shape> = Array(ExpressiveIconPolygons.size) { index ->
    CachedExpressivePolygonShape(index)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun expressiveIconPolygon(index: Int): RoundedPolygon {
    val safeIndex = Math.floorMod(index, ExpressiveIconPolygons.size)
    return ExpressiveIconPolygons[safeIndex]
}

fun expressiveIconShape(index: Int): Shape {
    val safeIndex = Math.floorMod(index, CachedExpressiveIconShapes.size)
    return CachedExpressiveIconShapes[safeIndex]
}

@Composable
fun rememberExpressiveIconShape(index: Int): Shape {
    return expressiveIconShape(index)
}

@Composable
fun ExpressiveAppIcon(
    icon: ImageBitmap?,
    label: String,
    shapeIndex: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    iconSize: Dp? = null,
    shapeRotationDegrees: Float = 0f,
    shapeRotationDegreesProvider: (() -> Float)? = null,
    monochrome: Boolean = false
) {
    val density = LocalDensity.current
    val sizePxInt = with(density) { size.roundToPx().coerceAtLeast(1) }
    val colorArgb = containerColor.toArgb()
    val shapeBitmap = remember(shapeIndex, colorArgb, sizePxInt) {
        getCachedExpressiveShapeBitmap(
            shapeIndex = shapeIndex,
            colorArgb = colorArgb,
            sizePxInt = sizePxInt
        )
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Hardware-textured silhouette quad rotated strictly on GPU RenderNode with zero stencil clipping or path tessellation.
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = shapeRotationDegreesProvider?.invoke() ?: shapeRotationDegrees
                }
        ) {
            val dstWidth = this.size.width.roundToInt().coerceAtLeast(1)
            val dstHeight = this.size.height.roundToInt().coerceAtLeast(1)
            if (shapeBitmap.width == dstWidth && shapeBitmap.height == dstHeight) {
                drawImage(
                    image = shapeBitmap,
                    topLeft = Offset.Zero
                )
            } else {
                drawImage(
                    image = shapeBitmap,
                    dstSize = IntSize(dstWidth, dstHeight)
                )
            }
        }

        if (icon != null) {
            val imageModifier = if (iconSize != null) {
                Modifier.size(iconSize)
            } else {
                Modifier.fillMaxSize(0.56f)
            }
            Image(
                bitmap = icon,
                contentDescription = label,
                modifier = imageModifier,
                contentScale = ContentScale.Fit,
                colorFilter = if (monochrome) MonochromeColorFilter else null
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
