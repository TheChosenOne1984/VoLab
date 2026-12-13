package de.volab.app.ui.importflow

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.volab.app.privacy.Box as PxBox
import kotlin.math.abs
import kotlin.math.roundToInt

/** Normalised crop rectangle (0..1 in image space). */
data class CropRect(val l: Float = 0.05f, val t: Float = 0.05f, val r: Float = 0.95f, val b: Float = 0.95f)

internal enum class Handle { TL, TR, BL, BR, MOVE, NONE }

/** Smallest crop size (fraction of the image). */
private const val MIN_CROP = 0.08f

/**
 * Puts [handle] at the normalised position ([x], [y]) – for MOVE that is the new top-left corner.
 * Absolute instead of adding up drag steps: the corner stays under the finger even after it hit an edge.
 */
internal fun moveHandle(c: CropRect, handle: Handle, x: Float, y: Float): CropRect = when (handle) {
    Handle.TL -> c.copy(l = x.coerceIn(0f, c.r - MIN_CROP), t = y.coerceIn(0f, c.b - MIN_CROP))
    Handle.TR -> c.copy(r = x.coerceIn(c.l + MIN_CROP, 1f), t = y.coerceIn(0f, c.b - MIN_CROP))
    Handle.BL -> c.copy(l = x.coerceIn(0f, c.r - MIN_CROP), b = y.coerceIn(c.t + MIN_CROP, 1f))
    Handle.BR -> c.copy(r = x.coerceIn(c.l + MIN_CROP, 1f), b = y.coerceIn(c.t + MIN_CROP, 1f))
    Handle.MOVE -> {
        val w = c.r - c.l
        val h = c.b - c.t
        val nl = x.coerceIn(0f, 1f - w)
        val nt = y.coerceIn(0f, 1f - h)
        CropRect(nl, nt, nl + w, nt + h)
    }
    Handle.NONE -> c
}

/** Where the image sits inside the available space (aspect fit). */
private data class Fit(val left: Float, val top: Float, val width: Float, val height: Float)

private fun fit(containerW: Float, containerH: Float, imgW: Int, imgH: Int): Fit {
    val scale = minOf(containerW / imgW, containerH / imgH)
    val w = imgW * scale
    val h = imgH * scale
    return Fit((containerW - w) / 2, (containerH - h) / 2, w, h)
}

private fun Rect.point(h: Handle) = when (h) {
    Handle.TL -> topLeft
    Handle.TR -> topRight
    Handle.BL -> bottomLeft
    Handle.BR -> bottomRight
    Handle.MOVE, Handle.NONE -> topLeft
}

/**
 * Shows [image] with a draggable crop frame (corners resize, inside moves).
 *
 * Responsiveness: a corner reacts on touch-down (no touch slop), follows the finger by absolute position, and only
 * the frame layer is redrawn while dragging. While a corner is dragged, a magnifier shows the area under the finger,
 * placed so the finger does not cover it.
 */
@Composable
fun CropEditor(image: Bitmap, rect: CropRect, onRect: (CropRect) -> Unit, modifier: Modifier = Modifier, contentDescription: String) {
    val bmp = remember(image) { image.asImageBitmap() }
    val density = LocalDensity.current
    val handleRadiusPx = with(density) { 28.dp.toPx() }
    val loupeRadiusPx = with(density) { 56.dp.toPx() }
    val loupeGapPx = with(density) { 48.dp.toPx() }
    BoxWithConstraints(modifier) {
        val cw = constraints.maxWidth.toFloat()
        val ch = constraints.maxHeight.toFloat()
        val f = fit(cw, ch, image.width, image.height)
        // ONE state for the editor's lifetime: the gesture coroutine (keyed only on the layout) keeps writing to it.
        // A `remember(rect)` here would create a new state after every drag, and from the second drag on the
        // gesture would move a frame that is no longer drawn (it only jumped into place when the finger lifted).
        var current by remember { mutableStateOf(rect) }
        var dragging by remember { mutableStateOf(Handle.NONE) }
        // Changes from outside (new photo, rotation, reset) – never while a finger is down.
        LaunchedEffect(rect) { if (dragging == Handle.NONE) current = rect }
        var finger by remember { mutableStateOf(Offset.Zero) }
        val latestOnRect by rememberUpdatedState(onRect)
        Image(bmp, contentDescription = contentDescription, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        Canvas(
            Modifier
                .fillMaxSize()
                .testTag(CROP_EDITOR_TAG)
                .graphicsLayer()
                .pointerInput(f) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val r = toPx(current, f)
                        val corner = listOf(Handle.TL, Handle.TR, Handle.BL, Handle.BR)
                            .minBy { (r.point(it) - down.position).getDistance() }
                        val handle = when {
                            (r.point(corner) - down.position).getDistance() <= handleRadiusPx * 1.6f -> corner
                            r.contains(down.position) -> Handle.MOVE
                            else -> Handle.NONE
                        }
                        if (handle == Handle.NONE) return@awaitEachGesture
                        down.consume()
                        // Keep the offset between finger and corner, so the corner does not jump.
                        val grab = r.point(handle) - down.position
                        dragging = handle
                        finger = down.position
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            finger = change.position
                            val p = change.position + grab
                            current = moveHandle(current, handle, (p.x - f.left) / f.width, (p.y - f.top) / f.height)
                        }
                        dragging = Handle.NONE
                        latestOnRect(current)
                    }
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
            val h = dragging
            if (h != Handle.NONE && h != Handle.MOVE) {
                drawLoupe(bmp, f, r, r.point(h), finger, loupeRadiusPx, loupeGapPx)
            }
        }
    }
}

const val CROP_EDITOR_TAG = "cropEditor"

private const val LOUPE_ZOOM = 2.5f
private val LOUPE_ACCENT = Color(0xFF1F6B5B)

/** Magnified view of the area around [target], drawn above the finger (or below it near the top edge). */
private fun DrawScope.drawLoupe(bmp: ImageBitmap, f: Fit, frame: Rect, target: Offset, finger: Offset, radius: Float, gap: Float) {
    val above = finger.y - gap - radius
    val cy = if (above - radius >= 0f) above else finger.y + gap + radius
    val cx = finger.x.coerceIn(radius, size.width - radius)
    val center = Offset(cx, cy)
    val circle = Path().apply { addOval(Rect(center, radius)) }
    clipPath(circle) {
        drawRect(Color.DarkGray, topLeft = center - Offset(radius, radius), size = Size(radius * 2, radius * 2))
        withTransform({
            translate(center.x - target.x * LOUPE_ZOOM, center.y - target.y * LOUPE_ZOOM)
            scale(LOUPE_ZOOM, LOUPE_ZOOM, pivot = Offset.Zero)
        }) {
            drawImage(
                bmp,
                dstOffset = IntOffset(f.left.roundToInt(), f.top.roundToInt()),
                dstSize = IntSize(f.width.roundToInt(), f.height.roundToInt()),
            )
            clipRect(frame.left, frame.top, frame.right, frame.bottom, clipOp = ClipOp.Difference) {
                drawRect(Color.Black.copy(alpha = 0.55f), topLeft = Offset(f.left, f.top), size = Size(f.width, f.height))
            }
            drawRect(LOUPE_ACCENT, topLeft = frame.topLeft, size = frame.size, style = Stroke(width = 2.dp.toPx() / LOUPE_ZOOM))
        }
        // Crosshair on the exact corner.
        val arm = radius * 0.25f
        drawLine(LOUPE_ACCENT, center - Offset(arm, 0f), center + Offset(arm, 0f), strokeWidth = 1.dp.toPx())
        drawLine(LOUPE_ACCENT, center - Offset(0f, arm), center + Offset(0f, arm), strokeWidth = 1.dp.toPx())
    }
    drawCircle(Color.White, radius = radius, center = center, style = Stroke(3.dp.toPx()))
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
