package de.volab.app.privacy

/** Axis-aligned box in image pixels. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top

    fun verticalOverlap(other: Box): Int = minOf(bottom, other.bottom) - maxOf(top, other.top)

    fun expanded(fraction: Float, maxW: Int, maxH: Int): Box {
        val dx = (width * fraction).toInt()
        val dy = (height * fraction).toInt()
        return Box(
            (left - dx).coerceAtLeast(0),
            (top - dy).coerceAtLeast(0),
            (right + dx).coerceAtMost(maxW),
            (bottom + dy).coerceAtMost(maxH),
        )
    }
}

/** One recognised word. [confidence] 0..1 from ML Kit (1 if unknown). */
data class OcrElement(val text: String, val box: Box, val confidence: Float = 1f)

/** One recognised line. [angle] in degrees, positive = clockwise (ML Kit), 0 if unknown. */
data class OcrLine(val elements: List<OcrElement>, val box: Box, val angle: Float = 0f) {
    val text: String get() = elements.joinToString(" ") { it.text }
}

/** Identifies one element: line index + element index. */
data class ElementRef(val line: Int, val element: Int)

enum class PiiKind { EMAIL, PHONE, IBAN, URL, DATE, ADDRESS, LABELLED }

/**
 * On-device, rule-based detection of personal data on a vocabulary sheet.
 *
 * Replaces ML Kit Entity Extraction (see docs/DECISIONS.md): no model download, no extra
 * permissions. It favours over-redaction: a blacked-out word costs little, a leaked name a lot.
 */
object PiiDetector {
    private val EMAIL = Regex("[\\p{L}0-9._%+-]+@[\\p{L}0-9.-]+\\.[\\p{L}]{2,}")
    private val URL =
        Regex("(https?://\\S+|www\\.\\S+|\\b[\\p{L}0-9-]+\\.(de|com|org|net|at|ch|eu|io)(/\\S*)?\\b)", RegexOption.IGNORE_CASE)
    private val IBAN = Regex("\\b[A-Z]{2}\\d{2}(?:\\s?[A-Z0-9]{4}){2,7}(?:\\s?[A-Z0-9]{1,4})?\\b")
    private val PHONE = Regex("(?<![\\p{L}\\d])(\\+\\d{1,3}|0)[\\d\\s/()\\-.]{6,}\\d")
    private val DATE = Regex(
        "\\b(\\d{1,2}\\.\\s?\\d{1,2}\\.\\s?(\\d{4}|\\d{2})|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{2,4}|" +
            "\\d{1,2}\\.\\s?(Jan|Feb|Mär|Mar|Apr|Mai|May|Jun|Jul|Aug|Sep|Okt|Oct|Nov|Dez|Dec)[\\p{L}]*\\.?\\s?\\d{2,4})\\b",
        RegexOption.IGNORE_CASE,
    )
    private val STREET = Regex(
        "\\b[\\p{L}.-]+(straße|strasse|str\\.|weg|gasse|platz|allee|ring|damm|ufer|chaussee|street|st\\.|road|rd\\.|avenue|ave\\.)\\s*\\d+\\s?[a-z]?\\b",
        RegexOption.IGNORE_CASE,
    )
    private val POSTCODE_CITY = Regex("\\b\\d{5}\\s+[\\p{Lu}][\\p{L}-]+")

    /** Field labels whose value (to the right) is personal. Must be followed by a colon. */
    private val LABEL = Regex(
        "^(name|vorname|nachname|schüler|schülerin|klasse|kl|schule|lehrer|lehrerin|lehrkraft|datum|geburtsdatum|geb|" +
            "adresse|anschrift|wohnort|telefon|tel|handy|e-mail|email|unterschrift|" +
            "first name|last name|surname|class|form|school|teacher|date|address|phone|signature)\\.?$",
        RegexOption.IGNORE_CASE,
    )

    private val patterns = listOf(
        PiiKind.EMAIL to EMAIL,
        PiiKind.URL to URL,
        PiiKind.IBAN to IBAN,
        PiiKind.PHONE to PHONE,
        PiiKind.DATE to DATE,
        PiiKind.ADDRESS to STREET,
        PiiKind.ADDRESS to POSTCODE_CITY,
    )

    fun detect(lines: List<OcrLine>): Map<ElementRef, PiiKind> {
        val result = mutableMapOf<ElementRef, PiiKind>()
        lines.forEachIndexed { li, line -> detectPatterns(li, line, result) }
        lines.forEachIndexed { li, line -> detectLabels(li, line, lines, result) }
        return result
    }

    private fun detectPatterns(li: Int, line: OcrLine, out: MutableMap<ElementRef, PiiKind>) {
        // Character offsets of each element inside the joined line text.
        val starts = IntArray(line.elements.size)
        var pos = 0
        line.elements.forEachIndexed { i, e ->
            starts[i] = pos
            pos += e.text.length + 1
        }
        val text = line.text
        for ((kind, regex) in patterns) {
            for (m in regex.findAll(text)) {
                if (kind == PiiKind.PHONE && m.value.count(Char::isDigit) < 7) continue
                line.elements.indices.forEach { i ->
                    val s = starts[i]
                    val e = s + line.elements[i].text.length
                    if (s < m.range.last + 1 && e > m.range.first) out.putIfAbsent(ElementRef(li, i), kind)
                }
            }
        }
    }

    private fun detectLabels(li: Int, line: OcrLine, all: List<OcrLine>, out: MutableMap<ElementRef, PiiKind>) {
        line.elements.forEachIndexed { i, e ->
            val raw = e.text.trim()
            val next = line.elements.getOrNull(i + 1)?.text?.trim()
            val hasColon = raw.endsWith(":") || next == ":" || next?.startsWith(":") == true
            if (!hasColon) return@forEachIndexed
            val word = raw.trimEnd(':').trim()
            // OCR gives words, so "First name:" arrives as "First" + "name:" (audit: two-word labels).
            val twoWords = line.elements.getOrNull(i - 1)?.text?.trim()?.let { "$it $word" }
            if (!LABEL.matches(word) && (twoWords == null || !LABEL.matches(twoWords))) return@forEachIndexed
            val valueStart = if (raw.endsWith(":")) i + 1 else i + 1
            val rest = (valueStart until line.elements.size).filter { line.elements[it].text.trim() != ":" }
            if (rest.isNotEmpty()) {
                rest.forEach { out.putIfAbsent(ElementRef(li, it), PiiKind.LABELLED) }
            } else {
                // Value may be recognised as a separate line to the right (same height band).
                val labelBox = e.box
                all.forEachIndexed { oi, other ->
                    if (oi == li) return@forEachIndexed
                    val overlap = other.box.verticalOverlap(labelBox)
                    if (other.box.left >= labelBox.right && overlap >= minOf(other.box.height, labelBox.height) / 2) {
                        other.elements.indices.forEach { out.putIfAbsent(ElementRef(oi, it), PiiKind.LABELLED) }
                    }
                }
            }
        }
    }
}
