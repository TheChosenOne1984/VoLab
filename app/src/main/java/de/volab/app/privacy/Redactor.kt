package de.volab.app.privacy

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

data class RedactionResult(
    /** Copy of the input with all sensitive areas painted black. */
    val image: Bitmap,
    /** OCR lines without the redacted words (for TEXT_ONLY). */
    val lines: List<OcrLine>,
    val faces: Int,
    val personalData: Int,
    /** Boxes that were painted, in image pixels. */
    val boxes: List<Box>,
)

/**
 * On-device privacy pass (ML Kit bundled models, nothing is uploaded by this step):
 * 1. Face detection -> black out faces.
 * 2. Text recognition -> [PiiDetector] (e-mail, phone, IBAN, address, dates, "Name:" fields) -> black out.
 */
@Singleton
class Redactor @Inject constructor() {
    suspend fun redact(input: Bitmap): RedactionResult = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(input, 0)
        val w = input.width
        val h = input.height

        val faceDetector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setMinFaceSize(0.05f)
                .build(),
        )
        val faces = try {
            faceDetector.process(image).await()
        } finally {
            faceDetector.close()
        }
        val faceBoxes = faces.map { it.boundingBox.toBox().expanded(0.25f, w, h) }

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val text = try {
            recognizer.process(image).await()
        } finally {
            recognizer.close()
        }
        val lines = text.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line ->
                val lineBox = line.boundingBox?.toBox() ?: return@mapNotNull null
                val elements = line.elements.mapNotNull { el -> el.boundingBox?.let { OcrElement(el.text, it.toBox()) } }
                if (elements.isEmpty()) null else OcrLine(elements, lineBox)
            }
        }.sortedWith(compareBy({ it.box.top }, { it.box.left }))

        val pii = PiiDetector.detect(lines)
        // Text inside a face area is treated as redacted too.
        val inFace = lines.flatMapIndexed { li, line ->
            line.elements.mapIndexedNotNull { ei, el -> ElementRef(li, ei).takeIf { faceBoxes.any { f -> f.intersects(el.box) } } }
        }
        val redactedRefs = pii.keys + inFace
        val textBoxes = redactedRefs.map { ref -> lines[ref.line].elements[ref.element].box.expanded(0.15f, w, h) }

        val out = input.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        (faceBoxes + textBoxes).forEach { canvas.drawRect(Rect(it.left, it.top, it.right, it.bottom), paint) }

        RedactionResult(
            image = out,
            lines = OcrJson.withoutRedacted(lines, redactedRefs),
            faces = faces.size,
            personalData = pii.size,
            boxes = faceBoxes + textBoxes,
        )
    }

    private fun Rect.toBox() = Box(left, top, right, bottom)

    private fun Box.intersects(o: Box) = left < o.right && o.left < right && top < o.bottom && o.top < bottom
}

suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { if (cont.isActive) cont.resume(it) }
    addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
