package de.volab.app.ui.importflow

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.volab.app.R
import de.volab.app.privacy.Box as PxBox
import de.volab.app.ui.common.BigButton
import de.volab.app.ui.common.KidTouchTarget
import kotlin.math.abs
import kotlin.math.roundToInt

const val REDACTION_EDITOR_TAG = "redactionEditor"

private const val MAX_ZOOM = 6f
private const val EDITOR_LOUPE_ZOOM = 2f
private val LINE_COLOR = Color(0xFF1F6B5B)

/**
 * Zoom state of the editor: screen = base * scale + offset, where "base" is the image fitted into the view.
 * Kept pure so the mapping can be checked without a device.
 */
internal data class Viewport(val scale: Float = 1f, val offset: Offset = Offset.Zero) {
    fun toBase(screen: Offset) = (screen - offset) / scale

    /** Zooms by [zoom] around [centroid] and moves by [pan]; the image never leaves the view. */
    fun transform(centroid: Offset, pan: Offset, zoom: Float, view: Size): Viewport {
        val s = (scale * zoom).coerceIn(1f, MAX_ZOOM)
        val o = centroid - (centroid - offset) * (s / scale) + pan
        return Viewport(s, clamp(o, s, view))
    }

    private fun clamp(o: Offset, s: Float, view: Size) =
        Offset(o.x.coerceIn(view.width * (1 - s), 0f), o.y.coerceIn(view.height * (1 - s), 0f))
}

/** Image pixel box for the screen points [a] and [b]. */
internal fun boxFor(a: Offset, b: Offset, v: Viewport, f: Fit, imgW: Int, imgH: Int): PxBox {
    fun ix(x: Float) = ((x - f.left) / f.width * imgW).roundToInt().coerceIn(0, imgW)
    fun iy(y: Float) = ((y - f.top) / f.height * imgH).roundToInt().coerceIn(0, imgH)
    val p = v.toBase(a)
    val q = v.toBase(b)
    return PxBox(ix(minOf(p.x, q.x)), iy(minOf(p.y, q.y)), ix(maxOf(p.x, q.x)), iy(maxOf(p.y, q.y)))
}

private enum class Gesture { PENDING, DRAW, ZOOM }

/**
 * Full-screen editor for blacking out more (Kai: the small preview made drawing hard and inaccurate).
 *
 * - One finger draws a box that starts exactly where the finger went down (no touch slop, no lag).
 * - A magnifier above the finger shows the corner that is being drawn.
 * - Tapping a recognised text line blacks out the whole line: precise without drawing.
 * - Two fingers zoom (up to 6×) and move; a second finger cancels a box that was just started.
 */
@Composable
fun RedactionEditor(image: Bitmap, lines: List<PxBox>, onBox: (PxBox) -> Unit, canUndo: Boolean, onUndo: () -> Unit, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.redact_hint),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        var viewport by remember { mutableStateOf(Viewport()) }
        RedactionCanvas(
            image = image,
            lines = lines,
            viewport = viewport,
            onViewport = { viewport = it },
            onBox = onBox,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(KidTouchTarget)) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.preview_undo))
            }
            IconButton(onClick = { viewport = Viewport() }, enabled = viewport.scale > 1f, modifier = Modifier.size(KidTouchTarget)) {
                Icon(Icons.Filled.ZoomOutMap, contentDescription = stringResource(R.string.redact_fit))
            }
            BigButton(
                stringResource(R.string.action_done),
                onClick = onDone,
                icon = Icons.Filled.Check,
                modifier = Modifier.weight(1f).heightIn(min = KidTouchTarget),
            )
        }
    }
}

@Composable
internal fun RedactionCanvas(
    image: Bitmap,
    lines: List<PxBox>,
    viewport: Viewport,
    onViewport: (Viewport) -> Unit,
    onBox: (PxBox) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bmp = remember(image) { image.asImageBitmap() }
    val density = LocalDensity.current
    val tapSlop = with(density) { 6.dp.toPx() }
    val lineTolerance = with(density) { 12.dp.toPx() }
    val loupeRadius = with(density) { 56.dp.toPx() }
    val loupeGap = with(density) { 40.dp.toPx() }
    val desc = stringResource(R.string.redact_editor_desc)
    BoxWithConstraints(modifier.clipToBounds()) {
        val view = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val f = fit(view.width, view.height, image.width, image.height)
        var start by remember { mutableStateOf<Offset?>(null) }
        var end by remember { mutableStateOf<Offset?>(null) }
        val vp by rememberUpdatedState(viewport)
        val currentLines by rememberUpdatedState(lines)
        val currentOnBox by rememberUpdatedState(onBox)
        val currentOnViewport by rememberUpdatedState(onViewport)
        val currentFit by rememberUpdatedState(f)
        val currentImage by rememberUpdatedState(image)

        fun lineAt(screen: Offset): PxBox? {
            val v = vp
            val base = v.toBase(screen)
            val fit = currentFit
            val img = currentImage
            val px = (base.x - fit.left) / fit.width * img.width
            val py = (base.y - fit.top) / fit.height * img.height
            // Tolerance in image pixels: a finger is wide, more so when zoomed out.
            val tol = lineTolerance / v.scale / fit.width * img.width
            return currentLines
                .filter { px >= it.left - tol && px <= it.right + tol && py >= it.top - tol && py <= it.bottom + tol }
                .minByOrNull { abs(py - (it.top + it.bottom) / 2f) }
        }

        Canvas(
            Modifier.fillMaxSize()
                .testTag(REDACTION_EDITOR_TAG)
                .semantics { contentDescription = desc }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        var mode = Gesture.PENDING
                        // Accumulated locally: several pointer events can arrive before the next recomposition.
                        var local = vp
                        start = down.position
                        end = down.position
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2 || mode == Gesture.ZOOM) {
                                if (mode != Gesture.ZOOM) {
                                    mode = Gesture.ZOOM
                                    start = null
                                    end = null
                                }
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (centroid.isSpecified) {
                                    local = local.transform(centroid, pan, zoom, Size(size.width.toFloat(), size.height.toFloat()))
                                    currentOnViewport(local)
                                }
                            } else {
                                val pos = pressed.first().position
                                end = pos
                                if (mode == Gesture.PENDING && (pos - down.position).getDistance() > tapSlop) mode = Gesture.DRAW
                            }
                            event.changes.forEach { it.consume() }
                        }
                        val s = start
                        val e = end
                        when (mode) {
                            Gesture.DRAW -> if (s != null && e != null && abs(s.x - e.x) > 2 && abs(s.y - e.y) > 2) {
                                val box = boxFor(s, e, vp, currentFit, currentImage.width, currentImage.height)
                                if (box.right > box.left && box.bottom > box.top) currentOnBox(box)
                            }
                            Gesture.PENDING -> s?.let(::lineAt)?.let { line ->
                                val pad = 2
                                val img = currentImage
                                currentOnBox(
                                    PxBox(
                                        (line.left - pad).coerceAtLeast(0),
                                        (line.top - pad).coerceAtLeast(0),
                                        (line.right + pad).coerceAtMost(img.width),
                                        (line.bottom + pad).coerceAtMost(img.height),
                                    ),
                                )
                            }
                            Gesture.ZOOM -> Unit
                        }
                        start = null
                        end = null
                    }
                },
        ) {
            val s = start
            val e = end
            val drawing = s != null && e != null && (e - s).getDistance() > tapSlop
            val scene: DrawScope.() -> Unit = {
                withTransform({
                    translate(viewport.offset.x, viewport.offset.y)
                    scale(viewport.scale, viewport.scale, pivot = Offset.Zero)
                }) {
                    drawImage(
                        bmp,
                        dstOffset = IntOffset(f.left.roundToInt(), f.top.roundToInt()),
                        dstSize = IntSize(f.width.roundToInt(), f.height.roundToInt()),
                    )
                    // Tappable text lines.
                    val k = f.width / image.width
                    lines.forEach {
                        drawRect(
                            LINE_COLOR.copy(alpha = 0.7f),
                            topLeft = Offset(f.left + it.left * k, f.top + it.top * k),
                            size = Size((it.right - it.left) * k, (it.bottom - it.top) * k),
                            style = Stroke(width = 1.5.dp.toPx() / viewport.scale),
                        )
                    }
                }
                if (drawing && s != null && e != null) {
                    val r = Rect(minOf(s.x, e.x), minOf(s.y, e.y), maxOf(s.x, e.x), maxOf(s.y, e.y))
                    drawRect(Color.Black.copy(alpha = 0.75f), topLeft = r.topLeft, size = r.size)
                    drawRect(Color.White, topLeft = r.topLeft, size = r.size, style = Stroke(width = 2.dp.toPx()))
                }
            }
            scene()
            if (drawing && e != null) drawEditorLoupe(scene, e, loupeRadius, loupeGap)
        }
    }
}

/** Magnified copy of the scene around the finger, drawn above it (or below near the top edge). */
private fun DrawScope.drawEditorLoupe(scene: DrawScope.() -> Unit, finger: Offset, radius: Float, gap: Float) {
    val above = finger.y - gap - radius
    val cy = if (above - radius >= 0f) above else finger.y + gap + radius
    val center = Offset(finger.x.coerceIn(radius, size.width - radius), cy)
    clipPath(Path().apply { addOval(Rect(center, radius)) }) {
        drawRect(Color.DarkGray, topLeft = center - Offset(radius, radius), size = Size(radius * 2, radius * 2))
        withTransform({
            translate(center.x - finger.x * EDITOR_LOUPE_ZOOM, center.y - finger.y * EDITOR_LOUPE_ZOOM)
            scale(EDITOR_LOUPE_ZOOM, EDITOR_LOUPE_ZOOM, pivot = Offset.Zero)
        }) { scene() }
        val arm = radius * 0.25f
        drawLine(LINE_COLOR, center - Offset(arm, 0f), center + Offset(arm, 0f), strokeWidth = 1.dp.toPx())
        drawLine(LINE_COLOR, center - Offset(0f, arm), center + Offset(0f, arm), strokeWidth = 1.dp.toPx())
    }
    // Dark outer ring: the white one alone disappears on white paper.
    drawCircle(Color.Black.copy(alpha = 0.6f), radius = radius + 2.dp.toPx(), center = center, style = Stroke(2.dp.toPx()))
    drawCircle(Color.White, radius = radius, center = center, style = Stroke(3.dp.toPx()))
}
