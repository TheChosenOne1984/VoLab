package de.volab.app.privacy

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.add

/** Builds the TEXT_ONLY payload: lines with bounding boxes so the model can rebuild columns. */
object OcrJson {
    fun build(width: Int, height: Int, lines: List<OcrLine>): String = buildJsonObject {
        put("imageWidth", width)
        put("imageHeight", height)
        putJsonArray("lines") {
            lines.forEach { line ->
                addJsonObject {
                    put("text", line.text)
                    putJsonArray("box") {
                        add(line.box.left)
                        add(line.box.top)
                        add(line.box.right)
                        add(line.box.bottom)
                    }
                }
            }
        }
    }.toString()

    /** Removes redacted elements; lines left empty are dropped; boxes shrink to what remains. */
    fun withoutRedacted(lines: List<OcrLine>, redacted: Set<ElementRef>): List<OcrLine> =
        lines.mapIndexedNotNull { li, line ->
            val kept = line.elements.filterIndexed { ei, _ -> ElementRef(li, ei) !in redacted }
            if (kept.isEmpty()) {
                null
            } else {
                OcrLine(
                    kept,
                    Box(kept.minOf { it.box.left }, kept.minOf { it.box.top }, kept.maxOf { it.box.right }, kept.maxOf { it.box.bottom }),
                )
            }
        }
}
