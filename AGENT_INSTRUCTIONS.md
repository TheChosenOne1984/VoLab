# Vocabulary Trainer – Instructions for the Coding Agent

## Goal
Native Android vocabulary trainer for children and teenagers (phones + tablets). Multiple learners per device, AI-assisted import of vocabulary from photos, TTS, speech-answer mode, several learning modes, full data export.

## Hard constraints (non-negotiable)
- **No ads, no analytics, no crash reporting, no tracking SDKs, no backend.** The developer collects no data at all.
- All data stays on the device. The only network traffic is the AI request to the provider the parent configured.
- Must comply with the Google Play Families Policy: no location permission, no device identifiers sent anywhere, no external links or purchases without the parent gate.
- Allowed permissions: `CAMERA`, `INTERNET`, `RECORD_AUDIO`. Nothing else without asking first.
- Prefer AndroidX, Jetpack, and Google ML Kit (on-device). Every additional third-party dependency needs a short justification in the PR or commit message.
- UI language: German by default, English as the second locale. All strings go in resources; no hardcoded strings.

## Stack
- Kotlin, Jetpack Compose, Material 3, adaptive layouts (`WindowSizeClass`, list-detail on tablets)
- Architecture: single-activity, MVVM, unidirectional data flow, Hilt for DI, Coroutines/Flow
- Persistence: Room (with schema export + migrations), DataStore for settings
- Secrets: API key and PIN hash encrypted with an Android Keystore-backed key (Tink or a Keystore AES-GCM wrapper). Do **not** use the deprecated `EncryptedSharedPreferences`.
- Networking: OkHttp + kotlinx.serialization (or Ktor client), OpenAI-compatible chat completions API
- Camera/image: CameraX + photo picker (`PickVisualMedia`, so no storage permission), in-app crop
- ML Kit on-device: Text Recognition v2 (Latin; add others as needed), Face Detection, Entity Extraction
- TTS: `android.speech.tts.TextToSpeech`. STT: `SpeechRecognizer`; prefer on-device recognition where available (API 31+/33+) and degrade gracefully
- minSdk 26, targetSdk = current. Gate features by API level.
- Backups: `allowBackup=false` and `dataExtractionRules` that exclude everything. User-facing backup is done only through the export feature.

## Data model (Room)
- `Learner(id, name, avatar, createdAt, importPermission: OFF | TEXT_ONLY | IMAGE)`
- `Language(id, learnerId, sourceLocale, targetLocale, displayName)`, e.g. de→en, de→fr
- `Batch(id, languageId, name, createdAt, sortIndex)`, e.g. "Unit 3", "Chapter 5"
- `Vocab(id, batchId, sourceText, targetText, altTargets: List<String>, notes, createdAt)`
- `ReviewState(vocabId, direction: SRC_TO_TGT | TGT_TO_SRC, ease, intervalDays, dueAt, reps, lapses, lastResult)`
- `Session(id, learnerId, mode, startedAt, endedAt, correct, wrong)`. Local only, used for progress display.
- Settings (DataStore): provider config, model, privacy mode, TTS speed, and so on.

## Parent area
- Protected by a PIN set on first launch. Store it with PBKDF2 or Argon2 plus salt; add a rate limit or backoff on failed attempts. Provide a reset option that wipes the API key (data loss is acceptable for the key only).
- Contains: learner management, per-learner import permission, AI provider settings (API key, base URL, model), privacy mode, export/import, and an "about/privacy" screen.
- Show a parent-facing consent screen before AI import is first enabled. It explains in plain German that images or text are sent to the configured AI provider.

## AI provider layer
- Interface `VocabExtractor { suspend fun extract(input: ExtractionInput): Result<List<VocabCandidate>> }`
- Default implementation: an OpenAI-compatible client with configurable `baseUrl`. The default base URL is OpenRouter; OpenAI, direct Anthropic-compatible proxies, and local endpoints (Ollama/LM Studio) also work through the same client.
- OpenRouter: send provider-routing preferences that exclude providers which store or train on data (data-collection deny / zero-data-retention). **Verify the current parameter names against the OpenRouter docs before implementing.** Make this the default and show it in settings.
- Use structured output (a JSON schema via `response_format`) where the model supports it. Otherwise use strict JSON prompting plus tolerant parsing. Schema: `[{source, target, alternatives[], notes}]` plus detected `sourceLocale`/`targetLocale`.
- The prompt must tell the model to extract only vocabulary pairs and ignore names, headers, and unrelated text.
- Timeouts, retry with backoff, clear error messages (invalid key, quota, no network, model doesn't support images).
- A "test connection" button in settings.
- Never log the API key or request payloads, not even in debug builds.

## Import pipeline
1. **Capture**: camera or photo picker.
2. **Crop (mandatory)**: the user selects the vocabulary region. Without cropping, the app cannot continue.
3. **On-device privacy pass**:
   - Face Detection → black out every face found.
   - Text Recognition → Entity Extraction (phone, email, address, IBAN, dates, etc.) → black out the matching bounding boxes.
   - Simple heuristics for labels such as "Name:", "Klasse:", "Schule:" → black out the value next to them.
4. **Preview**: show exactly what will be sent (the redacted image, or the text in text-only mode). The user confirms explicitly.
5. **Send**, according to the learner's `importPermission` and the global privacy mode:
   - `IMAGE`: send the redacted, downscaled JPEG (long edge ≤ ~1600 px, EXIF stripped).
   - `TEXT_ONLY`: send only the OCR text, with line/block bounding boxes as structured JSON so the model can reconstruct the columns. No image leaves the device.
6. **Review screen**: an editable table of candidates (swap columns, edit, delete, merge, choose target batch, mark duplicates against the existing inventory). Nothing is saved until the user confirms.
- Manual entry and CSV import are always available, even without AI.

## TTS
- Pick the locale per language; check `isLanguageAvailable`. If voice data is missing, show a hint with a deep link to the system TTS settings (behind the parent gate is not required for this).
- Speed setting, auto-play option in learning modes.

## Learning modes
- Scope: a single batch, a selection of several batches, or a whole language.
- Order: sequential, random, or **spaced repetition (default)**. Implement SM-2 first behind an interface so FSRS can be added later.
- Direction: source→target, target→source, mixed.
- Answer types:
  - Flashcard (reveal + self-grade)
  - Typed answer
  - Multiple choice (distractors from the same batch/language)
  - **Speech answer**: TTS reads the prompt, `SpeechRecognizer` captures the answer, then a tolerant match is applied: normalize case/punctuation/diacritics, optionally ignore articles, accept `altTargets`, Levenshtein threshold relative to word length, consider all N-best results. Always offer a "count as correct" override and a typed fallback.
- End-of-session summary; wrong answers can be repeated right away.
- Kid-friendly UI: large touch targets, minimal text, no time pressure by default, no streak or pressure mechanics, no notifications by default.

## Export / import
- Export everything or a single learner as a ZIP containing versioned `data.json` (`schemaVersion`) and a CSV per batch. Use the Storage Access Framework (`CreateDocument`), so no storage permission is needed.
- The API key is **never** exported.
- Import a backup with a preview and a choice between merge and replace. Validate the schema version and migrate.
- A "delete all data" option in the parent area.

## Quality
- Unit tests: SRS scheduler, answer matching, JSON parsing of LLM output (including broken or partial JSON), export/import round-trip, Room migrations.
- UI tests for the main flows: parent PIN, learner creation, import review, a learning session.
- Accessibility: content descriptions, scalable font sizes, sufficient contrast.
- Lint and detekt/ktlint clean. No network calls in tests (use a fake extractor).

## Working mode
Work **milestone by milestone**. After each milestone, stop and give a short summary: what was done, open questions, decisions you made, how to test it. Don't start the next milestone without confirmation.

1. **M1 – Skeleton**: project setup, architecture, Room model, learner/language/batch/vocab CRUD, manual entry, adaptive layout.
2. **M2 – Learning**: flashcard, typed, and multiple-choice modes; scopes; SM-2; session summary; TTS.
3. **M3 – Parent area**: PIN, per-learner permissions, encrypted key storage, provider settings with connection test.
4. **M4 – AI import**: capture → crop → privacy pass → preview → send (IMAGE / TEXT_ONLY) → review → save.
5. **M5 – Speech answer mode**: STT, tolerant matching, fallbacks.
6. **M6 – Export/import & polish**: ZIP export/import, delete-all, accessibility, privacy screen, release build (R8), Play Data Safety notes.

When requirements are unclear or conflict with the hard constraints, ask instead of guessing.
