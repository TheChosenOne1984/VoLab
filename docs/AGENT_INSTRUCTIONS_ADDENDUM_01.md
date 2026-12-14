# Addendum 01 – Offline-first, no mandatory parent area

This addendum **amends** `AGENT_INSTRUCTIONS.md`. Where the two conflict, this addendum wins. Everything not mentioned here stays as specified.

## Rationale
The app must also be usable by children and teenagers **without** parental support. The app cannot detect a user's age reliably: Play Age Signals only returns data when parents opt in via Family Link, and self-declaration is trivial to bypass. So the app must be safe for everyone by default instead of gating features by age.

## 1. Offline by default
- Out of the box, **no data leaves the device**. No network request may happen unless the user explicitly enables online AI (see §4).
- All core features work fully offline: learning, TTS, speech answers (on-device recognizer where available), photo import (§3), export/import.
- Do **not** implement any age detection, age screen, or Play Age Signals integration.

## 2. Parent area → "Settings" with optional PIN
- Rename the parent area to **Settings** (`Einstellungen`). It is accessible without a PIN by default.
- Settings offers an **optional PIN lock**. When it is set, the PIN protects: Settings, learner management, online AI configuration, export/import, and delete-all. PIN storage and backoff stay as specified in the main instructions.
- First-run flow: no PIN prompt. Show a short, skippable hint that a PIN can be set in Settings.
- Learners can be created by anyone while no PIN is set.
- Replace `Learner.importPermission: OFF | TEXT_ONLY | IMAGE` with:
  - `Learner.importEnabled: Boolean` (default `true`)
  - `Learner.onlineImportAllowed: Boolean` (default `false`; only has an effect when online AI is configured, see §4)

## 3. Photo import – tiered extraction
Introduce a `VocabExtractor` chain with three tiers. The import pipeline (capture → **crop** → extract → **review** → save) stays the same for all tiers. The review screen is mandatory for every tier.

### Tier 1 – Offline OCR + heuristics (default, always available)
- **ML Kit Text Recognition v2** (bundled models, not the Play-services-downloaded variant, so it works offline from first launch). Use the Latin model by default; add Chinese, Japanese, Korean, and Devanagari only if the language set requires them, and keep APK size in mind.
- **Layout analysis** from line/element bounding boxes:
  - Cluster text blocks into columns by x-position (gap-based clustering, robust to slight skew; deskew using line angles first).
  - Group into rows by y-overlap.
  - Support list formats with separators (`–`, `-`, `=`, `:`, `;`, tab-like gaps).
  - Merge multi-line entries: a continuation line with no left-column counterpart, or one starting lowercase, joins the previous entry.
- **Column classification**:
  - Run **ML Kit Language Identification** (on-device) per column to map columns to source and target languages. Fall back to the learner's language pair.
  - Detect and drop **phonetic transcription** columns: IPA characters, or content wrapped in `[ ]` or `/ /`.
  - Detect and drop **example-sentence** columns: long text, sentence punctuation, low row alignment.
  - Strip page numbers, headers, and unit titles. Use simple rules and keep them configurable in code.
- Output `VocabCandidate`s with a per-row **confidence score** (OCR confidence × layout certainty). The review screen highlights low-confidence rows.
- The user can override the detected column mapping in the review screen: choose which column is the source and which the target, swap them, or ignore a column.
- **Write unit tests** with a fixture set of real-world-like layouts: two-column table, three-column table with IPA, list with separators, multi-line entries, skewed photo. Build the fixtures from synthetic OCR results (JSON), so tests don't need images.
- Cyrillic and Greek are not supported by ML Kit. Leave a clean extension point for a later Tesseract-based recognizer, but **don't implement it now**.

### Tier 2 – On-device LLM (automatic when available)
- Use the **ML Kit GenAI Prompt API (Gemini Nano via AICore)** when the device supports it. Check feature availability at runtime and handle the model-download state.
- Input: the Tier 1 OCR result (text plus bounding-box JSON), optionally plus the cropped image if multimodal input is supported. Output: the same JSON schema as the online tier.
- Use Tier 2 to refine or replace the Tier 1 heuristics. If it fails, or its output is invalid, fall back to the Tier 1 result silently.
- Show the tier that was used in the review screen ("Offline", "Offline (KI auf dem Gerät)").
- It's an alpha/beta API: isolate it behind the interface, feature-flag it, and make sure the app builds and runs on devices without AICore.

### Tier 3 – Online AI (optional, opt-in)
- This is the existing OpenRouter / OpenAI-compatible implementation from the main instructions, including the privacy pass (face and entity redaction), the preview of exactly what will be sent, IMAGE vs TEXT_ONLY mode, and provider routing that excludes providers which retain data.
- Disabled by default. Enabling it requires: entering an API key in Settings, plus a one-time consent screen explaining the data flow. The consent screen is written for both adults and teens, in plain German.
- Use it per import only if `learner.onlineImportAllowed` is `true`. Otherwise Tier 1/2 is used without asking.
- In the import UI, the user chooses per import: "Offline" (default) or "Online-KI (genauer)". Remember the last choice per learner.

## 4. Network & build flavors
- Add two product flavors:
  - `full`: as specified, includes the `INTERNET` permission and Tier 3.
  - `offline`: **no `INTERNET` permission at all**; the Tier 3 code is excluded from the build (separate source set or DI module). Suitable for F-Droid and for users who want a verifiable no-network build.
- Both flavors share all other code. CI builds both.
- In `full`, when no API key is configured, assert that zero network calls happen. Add an OkHttp interceptor in debug builds that fails loudly on any request while online AI is disabled.

## 5. Revised milestones
Replace milestones M3–M4 from the main instructions with:

- **M3 – Settings & optional PIN**: Settings screen, optional PIN lock, learner flags (`importEnabled`, `onlineImportAllowed`), build flavors.
- **M4a – Offline import (Tier 1)**: capture → crop → ML Kit OCR → layout heuristics → language ID → review → save. Includes the fixture-based tests.
- **M4b – On-device LLM (Tier 2)**: Gemini Nano integration with availability checks and fallback.
- **M4c – Online AI (Tier 3)**: provider layer, consent, privacy pass, preview, `full` flavor only.

M1, M2, M5, and M6 stay unchanged. Stop for review after each milestone, as before.

## 6. Play Store / policy notes
- Keep targeting children under the Families policy. The offline-by-default design keeps the Data Safety declaration at "no data collected".
- Data Safety for `full` discloses the optional, user-initiated transfer to the user-configured AI provider.
- Privacy policy and in-app "about/privacy" text: describe the three tiers and state that Tier 1 and 2 never transmit data.
