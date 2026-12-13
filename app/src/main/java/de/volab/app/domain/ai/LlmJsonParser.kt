package de.volab.app.domain.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Tolerant parser for LLM output. Handles: code fences, prose around the JSON, a bare array
 * instead of the object, alternative field names, and truncated output (keeps complete items).
 */
object LlmJsonParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(raw: String): Extraction? {
        val text = stripFences(raw).trim()
        val element = parseLenient(text) ?: return null
        return toExtraction(element)
    }

    private fun stripFences(s: String): String {
        val fence = Regex("```(?:json|JSON)?\\s*([\\s\\S]*?)(```|$)")
        return fence.find(s)?.groupValues?.get(1) ?: s
    }

    private fun parseLenient(text: String): JsonElement? {
        tryParse(text)?.let { return it }
        // Take the outermost object/array found in the text.
        val start = text.indexOfFirst { it == '{' || it == '[' }
        if (start < 0) return null
        val body = text.substring(start)
        tryParse(body)?.let { return it }
        val end = body.lastIndexOfAny(charArrayOf('}', ']'))
        if (end > 0) tryParse(body.substring(0, end + 1))?.let { return it }
        // Truncated: repair by closing at the last complete item.
        return repairTruncated(body)
    }

    private fun tryParse(s: String): JsonElement? = runCatching { json.parseToJsonElement(s) }.getOrNull()

    /**
     * Walks the text, tracking strings and nesting; remembers positions where an item of the
     * vocabulary array ended. Cuts there and closes the open brackets.
     */
    internal fun repairTruncated(s: String): JsonElement? {
        val stack = ArrayDeque<Char>()
        var inString = false
        var escaped = false
        val cutPoints = mutableListOf<Pair<Int, String>>()
        for ((i, c) in s.withIndex()) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{', '[' -> stack.addLast(c)
                '}', ']' -> {
                    if (stack.isNotEmpty()) stack.removeLast()
                    // An object just closed inside an array: a complete item.
                    if (c == '}' && stack.lastOrNull() == '[') {
                        val closing = stack.reversed().joinToString("") { if (it == '[') "]" else "}" }
                        cutPoints += i to closing
                    }
                }
            }
        }
        for ((pos, closing) in cutPoints.asReversed()) {
            tryParse(s.substring(0, pos + 1) + closing)?.let { return it }
        }
        return null
    }

    private fun toExtraction(element: JsonElement): Extraction? {
        val (items, obj) = when (element) {
            is JsonArray -> element to null
            is JsonObject -> {
                val arr = ITEM_KEYS.firstNotNullOfOrNull { element[it] as? JsonArray }
                    ?: element.values.firstOrNull { it is JsonArray } as? JsonArray
                (arr ?: return null) to element
            }
            else -> return null
        }
        val candidates = items.mapNotNull { (it as? JsonObject)?.let(::toCandidate) }
        return Extraction(
            candidates = candidates,
            sourceLocale = obj?.string("sourceLocale", "source_locale", "sourceLanguage"),
            targetLocale = obj?.string("targetLocale", "target_locale", "targetLanguage"),
        )
    }

    private fun toCandidate(o: JsonObject): VocabCandidate? {
        // Phonetic transcriptions are never taken over (Kai): removed here even if the AI ignored the rule.
        val source = o.string("source", "src", "word", "term", "de")?.let(Phonetics::strip).orEmpty()
        val target = o.string("target", "tgt", "translation", "meaning")?.let(Phonetics::strip).orEmpty()
        if (source.isEmpty() || target.isEmpty()) return null
        val alts = (o["alternatives"] ?: o["alts"] ?: o["altTargets"])
            ?.let { el ->
                when (el) {
                    is JsonArray -> el.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    is JsonPrimitive -> el.contentOrNull?.split(',', ';')
                    else -> null
                }
            }
            .orEmpty()
            .map { Phonetics.strip(it) }
            .filter { it.isNotEmpty() && !it.equals(target, ignoreCase = true) }
            .distinct()
        return VocabCandidate(
            source = source,
            target = target,
            alternatives = alts,
            notes = o.string("notes", "note")?.let(Phonetics::strip).orEmpty(),
            sourceFix = SpellingGuard.accept(source, o.string("sourceCorrection", "source_correction", "sourceFix")),
            targetFix = SpellingGuard.accept(target, o.string("targetCorrection", "target_correction", "targetFix")),
        )
    }

    private fun JsonObject.string(vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
        (this[k] as? JsonPrimitive)?.takeIf { it.isString || it.contentOrNull != "null" }?.jsonPrimitive?.contentOrNull
    }
        ?.takeIf { it.isNotBlank() && it != "null" }

    private val ITEM_KEYS = listOf("items", "vocabulary", "vocab", "pairs", "entries", "words")
}
