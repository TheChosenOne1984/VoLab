package de.volab.app.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import de.volab.app.domain.offline.OcrPage
import de.volab.app.privacy.Box
import de.volab.app.privacy.OcrElement
import de.volab.app.privacy.OcrLine
import de.volab.app.privacy.await
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * On-device text recognition (ML Kit v2, bundled Latin model: works offline from the first start).
 * Other scripts (Chinese, Japanese, Korean, Devanagari) would be separate bundled models of ~several MB each;
 * not added while VoLab's language list is Latin script only. Cyrillic and Greek are not supported by ML Kit at
 * all: a later recognizer (e.g. Tesseract) can implement the same `scan` and be chosen per language here.
 */
@Singleton
class TextScanner @Inject constructor() {
    suspend fun scan(bitmap: Bitmap): OcrPage = withContext(Dispatchers.Default) {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val text = try {
            recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        } finally {
            recognizer.close()
        }
        val lines = text.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line ->
                val box = line.boundingBox ?: return@mapNotNull null
                val elements = line.elements.mapNotNull { el ->
                    el.boundingBox?.let { OcrElement(el.text, Box(it.left, it.top, it.right, it.bottom), el.confidence) }
                }
                if (elements.isEmpty()) null else OcrLine(elements, Box(box.left, box.top, box.right, box.bottom), line.angle)
            }
        }
        OcrPage(bitmap.width, bitmap.height, lines)
    }
}
