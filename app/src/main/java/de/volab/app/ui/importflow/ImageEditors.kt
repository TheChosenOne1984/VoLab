package de.volab.app.ui.importflow

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import de.volab.app.privacy.Box as PxBox
import kotlin.math.abs
import kotlin.math.roundToInt

/** Normalised crop rectangle (0..1 in image space). */
data class CropRect(val l: Float = 0.05f, val t: Float = 0.05f, val r: Float = 0.95f, val b: Float = 0.95f)

private enum class Handle { TL, TR, BL, BR, MOVE, NONE }

/** Where the image sits inside the available space (aspect fit). */
private data class Fit(val left: Float, val top: Float, val width: Float, val height: Float)

private fun fit(containerW: Float, containerH: Float, imgW: Int, imgH: Int): Fit {
    val scale = minOf(containerW / imgW, containerH / imgH)
    val w = imgW * scale
    val h = imgH * scale
    return Fit((containerW - w) / 2, (containerH - h) / 2, w, h)
}

/** Shows [image] with a draggable crop frame (corners resize, inside moves). */
@Composable
fun CropEditor(image: Bitmap, rect: CropRect, onRect: (CropRect) -> Unit, modifier: Modifier = Modifier, contentDescription: String) {
    val bmp = remember(image) { image.asImageBitmap() }
    val handleRadiusPx = with(LocalDensity.current) { 28.dp.toPx() }
    BoxWithConstraints(modifier) {
        val cw = constraints.maxWidth.toFloat()
        val ch = constraints.maxHeight.toFloat()
        val f = fit(cw, ch, image.width, image.height)
        var current by remember(rect) { mutableStateOf(rect) }
        var handle by remember { mutableStateOf(Handle.NONE) }
        Image(bmp, contentDescription = contentDescription, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        Canvas(
            Modifier.fillMaxSize().pointerInput(f) {
                detectDragGestures(
                    onDragStart = { p ->
                        val r = toPx(current, f)
                        val corners = mapOf(
                            Handle.TL to r.topLeft,
                            Handle.TR to r.topRight,
                            Handle.BL to r.bottomLeft,
                            Handle.BR to r.bottomRight,
                        )
                        handle = corners.minByOrNull { (it.value - p).getDistance() }
                            ?.takeIf { (it.value - p).getDistance() <= handleRadiusPx * 1.6f }?.key
                            ?: if (r.contains(p)) Handle.MOVE else Handle.NONE
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        val dx = drag.x / f.width
                        val dy = drag.y / f.height
                        val min = 0.08f
                        val c = current
                        current = when (handle) {
                            Handle.TL -> c.copy(l = (c.l + dx).coerceIn(0f, c.r - min), t = (c.t + dy).coerceIn(0f, c.b - min))
                            Handle.TR -> c.copy(r = (c.r + dx).coerceIn(c.l + min, 1f), t = (c.t + dy).coerceIn(0f, c.b - min))
                            Handle.BL -> c.copy(l = (c.l + dx).coerceIn(0f, c.r - min), b = (c.b + dy).coerceIn(c.t + min, 1f))
                            Handle.BR -> c.copy(r = (c.r + dx).coerceIn(c.l + min, 1f), b = (c.b + dy).coerceIn(c.t + min, 1f))
                            Handle.MOVE -> {
                                val w = c.r - c.l
                                val h = c.b - c.t
                                val nl = (c.l + dx).coerceIn(0f, 1f - w)
                                val nt = (c.t + dy).coerceIn(0f, 1f - h)
                                CropRect(nl, nt, nl + w, nt + h)
                            }
                            Handle.NONE -> c
                        }
                    },
                    onDragEnd = { onRect(current) },
                )
            },
        ) {
            val r = toPx(current, f)
            // Dim everything outside the frame.
            clipRect(r.left, r.top, r.right, r.bottom, clipOp = ClipOp.Difference) {
                drawRect(Color.Black.copy(alpha = 0.55f), topLeft = Offset(f.left, f.top), size = Size(f.width, f.height))
            }
            drawRect(Color.White, topLeft = r.topLeft, size = r.size, style = Stroke(width = 3.dp.toPx()))
            listOf(r.topLeft, r.topRight, r.bottomLeft, r.bottomRight).forEach {
                drawCircle(Color.White, radius = handleRadiusPx / 2, center = it)
                drawCircle(Color(0xFF1F6B5B), radius = handleRadiusPx / 2, center = it, style = Stroke(3.dp.toPx()))
            }
        }
    }
}

private fun toPx(c: CropRect, f: Fit) = Rect(
    f.left + c.l * f.width,
    f.top + c.t * f.height,
    f.left + c.r * f.width,
    f.top + c.b * f.height,
)

fun CropRect.toPixels(image: Bitmap) = PxBox(
    (l * image.width).roundToInt(),
    (t * image.height).roundToInt(),
    (r * image.width).roundToInt(),
    (b * image.height).roundToInt(),
)

/** Shows the redacted image; in draw mode, dragging adds a black box. */
@Composable
fun RedactionPreview(image: Bitmap, drawMode: Boolean, onBox: (PxBox) -> Unit, modifier: Modifier = Modifier, contentDescription: String) {
    val bmp = remember(image) { image.asImageBitmap() }
    BoxWithConstraints(modifier) {
        val f = fit(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), image.width, image.height)
        var start by remember { mutableStateOf<Offset?>(null) }
        var end by remember { mutableStateOf<Offset?>(null) }
        Image(bmp, contentDescription = contentDescription, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        if (drawMode) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(f) {
                    detectDragGestures(
                        onDragStart = {
                            start = it
                            end = it
                        },
                        onDrag = { change, d ->
                            change.consume()
                            end = end?.plus(d)
                        },
                        onDragEnd = {
                            val s = start
                            val e = end
                            if (s != null && e != null && abs(s.x - e.x) > 8 && abs(s.y - e.y) > 8) {
                                fun ix(x: Float) = ((x - f.left) / f.width * image.width).roundToInt().coerceIn(0, image.width)
                                fun iy(y: Float) = ((y - f.top) / f.height * image.height).roundToInt().coerceIn(0, image.height)
                                onBox(PxBox(ix(minOf(s.x, e.x)), iy(minOf(s.y, e.y)), ix(maxOf(s.x, e.x)), iy(maxOf(s.y, e.y))))
                            }
                            start = null
                            end = null
                        },
                    )
                },
            ) {
                val s = start
                val e = end
                if (s != null && e != null) {
                    drawRect(
                        Color.Black.copy(alpha = 0.7f),
                        topLeft = Offset(minOf(s.x, e.x), minOf(s.y, e.y)),
                        size = Size(abs(s.x - e.x), abs(s.y - e.y)),
                    )
                }
            }
        }
    }
}
