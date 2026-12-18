package de.volab.app.domain.ai

import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal object Prompts {
    fun system(sourceHint: String?, targetHint: String?): String {
        val src = sourceHint?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) } ?: "the learner's native language"
        val tgt = targetHint?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) } ?: "the foreign language"
        return """
            You extract vocabulary pairs from a school vocabulary list for a language learner.
            Rules:
            - Extract ONLY vocabulary pairs: a word or short phrase and its translation.
            - Ignore everything else: names of people, school or class names, headings, unit titles, page numbers, instructions, dates, and any unrelated text.
            - "source" is in $src, "target" is in $tgt. If the columns appear swapped, still put each side into the right field.
            - Put further translations of the same entry into "alternatives" (not into "target").
            - Put short grammar hints (plural, irregular forms, gender) into "notes"; otherwise use "".
            - Dictionary forms: if an entry gives further forms after the headword (e.g. Latin "amicus, -i m.",
              "laudare, laudo, laudavi, laudatum", "magnus, -a, -um"), put only the headword into "source"/"target"
              and copy the remaining forms exactly as written into "notes" (e.g. "-i m.").
            - Keep accents and length marks exactly as written (e.g. Latin "ā", "ē").
            - Leave out phonetic transcriptions / pronunciation guides completely (e.g. "/dɒɡ/", "[ˈhaʊs]", IPA in
              slashes or brackets, or a pronunciation column). Never put them into "source", "target", "alternatives"
              or "notes".
            - Transcribe exactly what is written. NEVER add, complete or invent words that are not visibly on the page,
              even if a phrase looks incomplete (e.g. write "to experience", not "to experience something").
            - Keep the spelling as written, including spelling mistakes. Do not translate, correct or improve entries.
            - Spelling check: if a word in "source" or "target" is misspelled, put the correctly spelled entry into
              "sourceCorrection" / "targetCorrection" (same words, only the spelling fixed, e.g. "to experiance" ->
              "to experience"). Never add or change words there. If the spelling is correct, use "".
            - If a word is hard to read, give your best reading of the visible letters only.
            - Set "sourceLocale" and "targetLocale" to the detected BCP-47 language codes (e.g. "de", "en").
            - If there are no vocabulary pairs, return an empty "items" array.
            Answer with JSON only, no explanations, exactly in this shape:
            {"sourceLocale":"de","targetLocale":"en","items":[{"source":"...","target":"...","alternatives":[],"notes":"","sourceCorrection":"","targetCorrection":""}]}
        """.trimIndent()
    }

    fun imageInstruction() =
        "Extract the vocabulary pairs from this photo of a vocabulary list. Copy every entry exactly as written – add nothing."

    fun textInstruction() =
        "This is the text recognised on a photo of a vocabulary list, as JSON. Each line has its text and a bounding box " +
            "[left, top, right, bottom] in pixels. Use the positions to reconstruct the columns and rows, then extract the vocabulary pairs."

    /**
     * One message for a chat app (ChatGPT, Claude, …), pasted or shared by a parent. Same rules as the API prompt;
     * the answer must be JSON in a code block so the user can copy it in one go and [LlmJsonParser] can read it.
     */
    fun chatApp(input: ExtractionInput): String = if (input is ExtractionInput.Topic) {
        SuggestPrompts.chatApp(input.request)
    } else {
        buildString {
            append(system(input.sourceLocaleHint, input.targetLocaleHint))
            append("\n\n")
            when (input) {
                is ExtractionInput.Image -> append(imageInstruction()).append(" The photo is attached.")
                is ExtractionInput.Text -> append(textInstruction()).append("\n\n").append(input.ocrJson)
                is ExtractionInput.Topic -> Unit
            }
            append("\n\nReply with the JSON only, inside one ```json code block, so it can be copied in one go.")
        }
    }

    val schema: JsonObject = Json.parseToJsonElement(
        """
        {
          "type": "object",
          "properties": {
            "sourceLocale": {"type": "string"},
            "targetLocale": {"type": "string"},
            "items": {
              "type": "array",
              "items": {
                "type": "object",
                "properties": {
                  "source": {"type": "string"},
                  "target": {"type": "string"},
                  "alternatives": {"type": "array", "items": {"type": "string"}},
                  "notes": {"type": "string"},
                  "sourceCorrection": {"type": "string"},
                  "targetCorrection": {"type": "string"}
                },
                "required": ["source", "target", "alternatives", "notes", "sourceCorrection", "targetCorrection"],
                "additionalProperties": false
              }
            }
          },
          "required": ["sourceLocale", "targetLocale", "items"],
          "additionalProperties": false
        }
        """.trimIndent(),
    ).jsonObject
}
