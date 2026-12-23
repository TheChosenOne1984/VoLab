package de.volab.app.ui.importflow

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.volab.app.data.db.BatchEntity
import de.volab.app.data.db.LanguageEntity
import de.volab.app.data.repo.LibraryRepository
import de.volab.app.data.settings.AiKeyStore
import de.volab.app.data.settings.AiProfile
import de.volab.app.data.settings.SettingsRepository
import de.volab.app.domain.ai.AiBlockReason
import de.volab.app.domain.ai.AiImportMode
import de.volab.app.domain.ai.Extraction
import de.volab.app.domain.ai.ExtractionInput
import de.volab.app.domain.ai.ImportPolicy
import de.volab.app.domain.ai.LlmJsonParser
import de.volab.app.domain.ai.Prompts
import de.volab.app.domain.ai.SuggestFilter
import de.volab.app.domain.ai.SuggestRequest
import de.volab.app.domain.ai.SuggestRules
import de.volab.app.domain.ai.TopicPolicy
import de.volab.app.domain.ai.VocabExtractor
import de.volab.app.domain.csv.CsvCodec
import de.volab.app.domain.offline.ColumnMapping
import de.volab.app.domain.offline.OfflineExtractor
import de.volab.app.domain.offline.OfflineResult
import de.volab.app.ocr.TextScanner
import de.volab.app.privacy.Box
import de.volab.app.privacy.ImageTools
import de.volab.app.privacy.OcrJson
import de.volab.app.privacy.OcrLine
import de.volab.app.privacy.RedactionResult
import de.volab.app.privacy.Redactor
import de.volab.app.ui.common.messageRes
import de.volab.app.ui.common.technicalDetail
import de.volab.app.ui.nav.ImportRoute
import de.volab.app.ui.nav.ImportSource
import de.volab.app.ui.nav.NO_ID
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ImportStep {
    /** Waiting for the system picker (gallery / CSV) or showing the camera. */
    data object PickSource : ImportStep

    data object Camera : ImportStep

    data class Crop(val image: Bitmap) : ImportStep

    data object Redacting : ImportStep

    /** Offline recognition on the device (ML Kit text recognition and VoLab's own rules). */
    data object Analyzing : ImportStep

    /** Shows exactly what will be sent. [lines] with [excludedLines] apply to TEXT_ONLY. */
    data class Preview(
        val redaction: RedactionResult,
        val mode: AiImportMode,
        val extraBoxes: List<Box> = emptyList(),
        val excludedLines: Set<Int> = emptySet(),
    ) : ImportStep

    data object Sending : ImportStep

    /**
     * "Own AI app": a parent (PIN) hands the content to an AI chat app, then pastes the answer.
     * [errorRes] explains why a pasted answer could not be used.
     */
    data class Handoff(val isImage: Boolean, val unlocked: Boolean = false, val shared: Boolean = false, val errorRes: Int? = null) :
        ImportStep

    data class Failed(val messageRes: Int, val canRetry: Boolean, val detail: String? = null) : ImportStep

    /**
     * [tier] says how the words were found (null for CSV). [offline] keeps the analysed layout, so the user can
     * map the columns differently without scanning again.
     */
    data class Review(
        val rows: List<ReviewRow>,
        val swappedHint: Boolean = false,
        val fromCsv: Boolean = false,
        val tier: ImportTier? = null,
        val offline: OfflineResult? = null,
        val mapping: ColumnMapping? = null,
        /** AI suggestions dropped by the block list (a hint in the review). */
        val blocked: Int = 0,
    ) : ImportStep

    data class Saved(val count: Int) : ImportStep

    /** "KI-Vorschläge": choose grade, count and an optional topic word. [online]: chosen with online AI (suggestions need it). */
    data class SuggestForm(
        val grade: Int = SuggestRules.DEFAULT_GRADE,
        val count: Int = SuggestRules.DEFAULT_COUNT,
        val topic: String = "",
        val online: Boolean = true,
        val topicProblem: TopicPolicy.Problem? = null,
    ) : ImportStep
}

/** Which tier found the words (Addendum 01 §3), shown in the review. */
enum class ImportTier { OFFLINE, ONLINE, SUGGESTED }

@HiltViewModel
class ImportViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val library: LibraryRepository,
    private val settings: SettingsRepository,
    private val aiKeys: AiKeyStore,
    private val redactor: Redactor,
    private val extractor: VocabExtractor,
    private val scanner: TextScanner,
    private val offlineExtractor: OfflineExtractor,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<ImportRoute>()
    val source = ImportSource.valueOf(route.source)

    private val _step = MutableStateFlow<ImportStep>(
        when (source) {
            ImportSource.CAMERA -> ImportStep.Camera
            ImportSource.SUGGEST -> ImportStep.SuggestForm(online = route.online)
            else -> ImportStep.PickSource
        },
    )
    val step: StateFlow<ImportStep> = _step.asStateFlow()

    private val _batches = MutableStateFlow<List<BatchEntity>>(emptyList())
    val batches: StateFlow<List<BatchEntity>> = _batches.asStateFlow()

    /** Target batch id, or NO_ID for "new batch" with [newBatchName]. */
    val targetBatch = MutableStateFlow(route.batchId)
    val newBatchName = MutableStateFlow("")

    /** The active service is "own AI app": nothing is sent by VoLab, a parent hands over instead. */
    private val _viaApp = MutableStateFlow(false)
    val viaApp: StateFlow<Boolean> = _viaApp.asStateFlow()

    /** Instruction (and for photos the redacted JPEG) prepared for the AI app. */
    var handoffPrompt: String = ""
        private set
    var handoffImage: File? = null
        private set

    private var language: LanguageEntity? = null

    /** Blocked until the settings are read: nothing may be offered for sending before the checks ran. */
    private var mode: AiImportMode = AiImportMode.Blocked(AiBlockReason.LEARNER_OFF)
    private var lastInput: ExtractionInput? = null
    private var job: Job? = null

    init {
        viewModelScope.launch {
            language = library.getLanguage(route.languageId)
            val list = library.getBatches(route.languageId)
            _batches.value = list
            if (targetBatch.value == NO_ID) targetBatch.value = list.lastOrNull()?.id ?: NO_ID
            val lang = language ?: return@launch
            val learner = library.getLearner(lang.learnerId) ?: return@launch
            val s = settings.settings.first()
            _viaApp.value = s.aiProfile == AiProfile.APP
            mode = ImportPolicy.effective(learner.onlineImportAllowed, s.privacyMode, s.aiConsentGiven, aiKeys.ready())
        }
    }

    fun languagePair(): LanguageEntity? = language

    // --- Capture ---------------------------------------------------------------------------
    fun onImagePicked(uri: Uri?) {
        if (uri == null) return
        job = viewModelScope.launch {
            runCatching { ImageTools.load(context, uri) }
                .onSuccess { _step.value = ImportStep.Crop(it) }
                .onFailure {
                    if (it is CancellationException) throw it
                    _step.value = ImportStep.Failed(de.volab.app.R.string.import_error_image, canRetry = false)
                }
        }
    }

    fun onPhotoTaken(bitmap: Bitmap) {
        viewModelScope.launch {
            _step.value = ImportStep.Crop(withContext(Dispatchers.Default) { ImageTools.bound(bitmap, ImageTools.MAX_WORK_EDGE) })
        }
    }

    fun rotate() {
        val s = _step.value as? ImportStep.Crop ?: return
        viewModelScope.launch {
            val rotated = withContext(Dispatchers.Default) { ImageTools.rotate(s.image, 90) }
            if (_step.value === s) _step.value = ImportStep.Crop(rotated)
        }
    }

    // --- Crop + privacy pass ---------------------------------------------------------------
    fun onCropped(left: Int, top: Int, right: Int, bottom: Int) {
        val s = _step.value as? ImportStep.Crop ?: return
        // Online only if it is (still) allowed and set up; otherwise the photo is simply read on the device.
        if (!route.online || mode is AiImportMode.Blocked) {
            analyzeOffline(s.image, left, top, right, bottom)
            return
        }
        _step.value = ImportStep.Redacting
        job = viewModelScope.launch {
            runCatching {
                val cropped = withContext(Dispatchers.Default) { ImageTools.crop(s.image, left, top, right, bottom) }
                redactor.redact(cropped)
            }
                .onSuccess { _step.value = ImportStep.Preview(it, mode) }
                .onFailure {
                    if (it is CancellationException) throw it
                    _step.value = ImportStep.Failed(de.volab.app.R.string.import_error_redact, canRetry = false)
                }
        }
    }

    // --- Offline (Tier 1) ----------------------------------------------------------------------
    /** Nothing is sent: OCR, layout and language identification all run on the device. No redaction needed. */
    private fun analyzeOffline(image: Bitmap, left: Int, top: Int, right: Int, bottom: Int) {
        _step.value = ImportStep.Analyzing
        job = viewModelScope.launch {
            val lang = language
            val src = lang?.sourceLocale ?: "und"
            val tgt = lang?.targetLocale ?: "und"
            val tier1 = runCatching {
                val cropped = withContext(Dispatchers.Default) { ImageTools.crop(image, left, top, right, bottom) }
                offlineExtractor.extract(scanner.scan(cropped), src, tgt)
            }.getOrElse {
                if (it is CancellationException) throw it
                _step.value = ImportStep.Failed(de.volab.app.R.string.import_error_scan, canRetry = false)
                return@launch
            }
            when {
                tier1.candidates().isEmpty() ->
                    _step.value =
                        ImportStep.Failed(de.volab.app.R.string.import_offline_nothing, canRetry = false)
                else -> showOffline(tier1, tier1.mapping, ImportTier.OFFLINE)
            }
        }
    }

    private suspend fun showOffline(result: OfflineResult, mapping: ColumnMapping?, tier: ImportTier) {
        val rows = ReviewLogic.fromScored(result.candidates(mapping))
        val existing = library.getVocabForLanguage(route.languageId)
        _step.value = ImportStep.Review(ReviewLogic.markDuplicates(rows, existing), tier = tier, offline = result, mapping = mapping)
    }

    /** The user picked other columns as source/target in the review: rebuild the rows from the same scan. */
    fun remapColumns(mapping: ColumnMapping) {
        val r = _step.value as? ImportStep.Review ?: return
        val offline = r.offline ?: return
        // Always the rule-based reading: the mapping belongs to the Tier 1 columns.
        viewModelScope.launch { showOffline(offline, mapping, ImportTier.OFFLINE) }
    }

    fun addManualBox(box: Box) {
        val p = _step.value as? ImportStep.Preview ?: return
        _step.value = p.copy(extraBoxes = p.extraBoxes + box)
    }

    fun undoManualBox() {
        val p = _step.value as? ImportStep.Preview ?: return
        _step.value = p.copy(extraBoxes = p.extraBoxes.dropLast(1))
    }

    fun toggleLine(index: Int) {
        val p = _step.value as? ImportStep.Preview ?: return
        _step.value = p.copy(excludedLines = if (index in p.excludedLines) p.excludedLines - index else p.excludedLines + index)
    }

    /** Applies manual boxes to the image (or drops covered lines in text mode). */
    fun finalPreviewImage(p: ImportStep.Preview): Bitmap {
        if (p.extraBoxes.isEmpty()) return p.redaction.image
        val out = p.redaction.image.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = android.graphics.Canvas(out)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK }
        p.extraBoxes.forEach { canvas.drawRect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat(), paint) }
        return out
    }

    /** Boxes of recognised text lines that are not blacked out yet: tapping one in the editor blacks it out. */
    fun tappableLines(p: ImportStep.Preview): List<Box> =
        p.redaction.lines.map { it.box }.filter { line -> p.extraBoxes.none { overlaps(it, line) } }

    fun linesToSend(p: ImportStep.Preview): List<OcrLine> =
        p.redaction.lines.filterIndexed { i, line -> i !in p.excludedLines && p.extraBoxes.none { b -> overlaps(b, line.box) } }

    private fun overlaps(a: Box, b: Box) = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    // --- Send ------------------------------------------------------------------------------
    fun send() {
        val p = _step.value as? ImportStep.Preview ?: return
        if (p.mode is AiImportMode.Blocked) return
        val lang = language
        _step.value = ImportStep.Sending
        job = viewModelScope.launch {
            // JPEG encoding / JSON building are CPU work: off the main thread.
            val input = withContext(Dispatchers.Default) {
                when (p.mode) {
                    AiImportMode.Image -> {
                        val jpeg = ImageTools.toUploadJpeg(finalPreviewImage(p))
                        ExtractionInput.Image(jpeg, lang?.sourceLocale, lang?.targetLocale)
                    }
                    else -> {
                        val img = p.redaction.image
                        ExtractionInput.Text(OcrJson.build(img.width, img.height, linesToSend(p)), lang?.sourceLocale, lang?.targetLocale)
                    }
                }
            }
            if (_viaApp.value) {
                prepareHandoff(input)
            } else {
                lastInput = input
                runExtraction(input)
            }
        }
    }

    // --- Own AI app --------------------------------------------------------------------------
    private suspend fun prepareHandoff(input: ExtractionInput) {
        handoffPrompt = Prompts.chatApp(input)
        handoffImage = (input as? ExtractionInput.Image)?.let { withContext(Dispatchers.IO) { AiAppShare.writeImage(context, it.jpeg) } }
        // Leaving the app always needs the grown-up check (PIN, or a number check without PIN).
        _step.value = ImportStep.Handoff(isImage = input is ExtractionInput.Image)
    }

    /** The grown-up check for the hand-over was passed (AI apps have age limits; Families policy). */
    fun handoffUnlocked() {
        (_step.value as? ImportStep.Handoff)?.let { _step.value = it.copy(unlocked = true) }
    }

    /** The report e-mail for [keys] (AI suggestions only); those rows are taken out of the list. */
    suspend fun reportMail(keys: Set<Int>): SuggestReport.Mail? {
        val review = _step.value as? ImportStep.Review ?: return null
        val request = suggestRequest ?: return null
        val words = review.rows.filter { it.key in keys }.map { it.source to it.target }
        if (words.isEmpty()) return null
        val s = settings.settings.first()
        val ai = when {
            _viaApp.value -> context.getString(de.volab.app.R.string.report_mail_ai_app)
            else -> when (s.provider.service) {
                de.volab.app.data.settings.AiService.OPENROUTER -> "OpenRouter"
                de.volab.app.data.settings.AiService.EUROUTER -> "EUrouter"
                de.volab.app.data.settings.AiService.OTHER -> runCatching { java.net.URI(s.provider.baseUrl).host }.getOrNull().orEmpty()
            } + ", " + s.provider.model
        }
        updateRows { rows -> rows.map { if (it.key in keys) it.copy(include = false) else it } }
        return SuggestReport.mail(context, words, request, ai)
    }

    fun markShared() {
        (_step.value as? ImportStep.Handoff)?.let { _step.value = it.copy(shared = true, errorRes = null) }
    }

    /** Reads the answer pasted from the AI app and continues with the usual review. */
    fun submitAnswer(text: String) {
        val h = _step.value as? ImportStep.Handoff ?: return
        viewModelScope.launch {
            val extraction = withContext(Dispatchers.Default) { LlmJsonParser.parse(text) }
            when {
                extraction == null -> _step.value = h.copy(errorRes = de.volab.app.R.string.handoff_answer_unreadable)
                extraction.candidates.isEmpty() -> _step.value = h.copy(errorRes = de.volab.app.R.string.import_nothing_found)
                else -> showExtraction(extraction)
            }
        }
    }

    override fun onCleared() {
        AiAppShare.clear(context)
    }

    fun retry() {
        lastInput?.let(::runExtraction)
    }

    private fun runExtraction(input: ExtractionInput) {
        _step.value = ImportStep.Sending
        job = viewModelScope.launch {
            extractor.extract(input).fold(
                onSuccess = { extraction ->
                    if (extraction.candidates.isEmpty()) {
                        _step.value = ImportStep.Failed(de.volab.app.R.string.import_nothing_found, canRetry = false)
                    } else {
                        showExtraction(extraction)
                    }
                },
                onFailure = { _step.value = ImportStep.Failed(it.messageRes(), canRetry = true, detail = it.technicalDetail()) },
            )
            // The input (image bytes / text) is no longer needed after a successful call.
            if (_step.value is ImportStep.Review) lastInput = null
        }
    }

    // --- KI-Vorschläge --------------------------------------------------------------------
    /** Set while suggestions are shown: the review then marks them as AI suggestions and they are filtered. */
    private var suggestRequest: SuggestRequest? = null

    fun updateSuggestForm(grade: Int? = null, count: Int? = null, topic: String? = null) {
        val f = _step.value as? ImportStep.SuggestForm ?: return
        // Typing stops at the limit; the check itself runs again on "Vorschläge holen".
        val t = topic?.take(TopicPolicy.MAX_LENGTH + 1) ?: f.topic
        _step.value = f.copy(
            grade = grade?.coerceIn(SuggestRules.GRADES) ?: f.grade,
            count = count?.takeIf { it in SuggestRules.COUNTS } ?: f.count,
            topic = t,
            topicProblem = if (topic != null) TopicPolicy.check(t) else f.topicProblem,
        )
    }

    fun suggest() {
        val f = _step.value as? ImportStep.SuggestForm ?: return
        val problem = TopicPolicy.check(f.topic)
        if (problem != null) {
            _step.value = f.copy(topicProblem = problem)
            return
        }
        val lang = language ?: return
        val request = SuggestRequest(lang.sourceLocale, lang.targetLocale, f.grade, f.count, TopicPolicy.clean(f.topic))
        suggestRequest = request
        lastForm = f
        if (f.online) {
            // The same checks as for photos: learner switch, privacy mode, consent, configured service.
            if (mode is AiImportMode.Blocked) {
                _step.value = ImportStep.Failed(de.volab.app.R.string.suggest_unavailable, canRetry = false)
                return
            }
            val input = ExtractionInput.Topic(request)
            if (_viaApp.value) {
                viewModelScope.launch { prepareHandoff(input) }
            } else {
                lastInput = input
                runExtraction(input)
            }
            return
        }
        // Suggestions need the online AI (or an AI app); the AI built into devices is not used (ML Kit GenAI terms:
        // not for apps used by under-18s).
        _step.value = ImportStep.Failed(de.volab.app.R.string.suggest_unavailable, canRetry = false)
    }

    private var lastForm: ImportStep.SuggestForm? = null

    /** From a failed or empty suggestion back to the form, with the same choices. */
    fun backToSuggestForm() {
        _step.value = lastForm ?: ImportStep.SuggestForm(online = route.online)
    }

    // --- CSV -------------------------------------------------------------------------------
    fun onCsvPicked(uri: Uri?) {
        if (uri == null) return
        job = viewModelScope.launch {
            // At most MAX_CSV_BYTES: a word list is small, a wrongly picked huge file must not fill the memory (audit L8).
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { readAtMost(it, MAX_CSV_BYTES + 1) }
                }.getOrNull()
            }
            if (bytes != null && bytes.size > MAX_CSV_BYTES) {
                _step.value = ImportStep.Failed(de.volab.app.R.string.import_csv_too_big, canRetry = false)
                return@launch
            }
            val candidates = bytes?.let { withContext(Dispatchers.Default) { CsvCodec.csvToVocab(it.toString(Charsets.UTF_8)) } }.orEmpty()
            if (candidates.isEmpty()) {
                _step.value = ImportStep.Failed(de.volab.app.R.string.import_csv_empty, canRetry = false)
            } else {
                showReview(ReviewLogic.fromCandidates(candidates), swapped = false, fromCsv = true)
            }
        }
    }

    // --- Review ----------------------------------------------------------------------------
    private suspend fun showExtraction(raw: Extraction) {
        val request = suggestRequest
        val filtered = request?.let { SuggestFilter.apply(raw.candidates, it.count, it.sourceLocale, it.targetLocale) }
        val extraction = if (filtered == null) raw else raw.copy(candidates = filtered.kept)
        if (request != null && extraction.candidates.isEmpty()) {
            _step.value = ImportStep.Failed(de.volab.app.R.string.suggest_nothing, canRetry = false)
            return
        }
        val lang = language
        val swapped = lang != null &&
            ReviewLogic.looksSwapped(extraction.sourceLocale, extraction.targetLocale, lang.sourceLocale, lang.targetLocale)
        val tier = if (request != null) ImportTier.SUGGESTED else ImportTier.ONLINE
        if (request != null) {
            // Suggestions go into a new list named after the topic (can be changed in the review).
            targetBatch.value = NO_ID
            newBatchName.value =
                request.topic.replaceFirstChar { it.titlecase() }.ifEmpty { context.getString(de.volab.app.R.string.suggest_list_name) }
        }
        showReview(
            ReviewLogic.fromCandidates(extraction.candidates),
            swapped,
            fromCsv = false,
            tier = tier,
            blocked =
            filtered?.blocked ?: 0,
        )
    }

    private suspend fun showReview(rows: List<ReviewRow>, swapped: Boolean, fromCsv: Boolean, tier: ImportTier? = null, blocked: Int = 0) {
        val existing = library.getVocabForLanguage(route.languageId)
        _step.value = ImportStep.Review(ReviewLogic.markDuplicates(rows, existing), swapped, fromCsv, tier, blocked = blocked)
    }

    private fun updateRows(block: (List<ReviewRow>) -> List<ReviewRow>) {
        val r = _step.value as? ImportStep.Review ?: return
        _step.value = r.copy(rows = block(r.rows))
    }

    fun editRow(row: ReviewRow) = updateRows { rows -> rows.map { if (it.key == row.key) row else it } }

    /** Saves a row from the edit dialog; text changes can create or resolve duplicates. */
    fun saveRow(row: ReviewRow) {
        // Checked by the user: no longer "unsure".
        editRow(row.copy(lowConfidence = false))
        recheckDuplicates()
    }

    fun toggleInclude(key: Int) = updateRows { rows -> rows.map { if (it.key == key) it.copy(include = !it.include) else it } }

    fun applyAllFixes() {
        updateRows { rows -> rows.map { if (it.hasSpellingHint) it.applyFixes() else it } }
        recheckDuplicates()
    }

    fun deleteRow(key: Int) = updateRows { rows -> rows.filterNot { it.key == key } }

    fun mergeWithNext(key: Int) = updateRows { rows -> ReviewLogic.mergeWithNext(rows, rows.indexOfFirst { it.key == key }) }

    /** Swaps source and target in every row. Tier, scan and (swapped) column mapping stay, so the AI label stays too. */
    fun swapColumns() {
        val r = _step.value as? ImportStep.Review ?: return
        val swapped = r.copy(
            rows = ReviewLogic.swapAll(r.rows),
            swappedHint = false,
            mapping = r.mapping?.let { it.copy(source = it.target, target = it.source) },
        )
        viewModelScope.launch { remark(swapped) }
    }

    fun recheckDuplicates() {
        val r = _step.value as? ImportStep.Review ?: return
        viewModelScope.launch { remark(r) }
    }

    /** Marks duplicates again and keeps everything else of the review (tier, scan, mapping, CSV flag). */
    private suspend fun remark(r: ImportStep.Review) {
        val existing = library.getVocabForLanguage(route.languageId)
        val current = _step.value as? ImportStep.Review ?: return
        // Rows may have changed meanwhile (another edit): only replace if this is still the same review.
        if (current.tier != r.tier || current.offline !== r.offline) return
        _step.value = r.copy(rows = ReviewLogic.markDuplicates(r.rows, existing))
    }

    private var saveJob: Job? = null

    /** Once: a double tap must not create the list twice (audit M8). */
    fun save() {
        val r = _step.value as? ImportStep.Review ?: return
        if (saveJob?.isActive == true) return
        saveJob = viewModelScope.launch {
            val batchId = targetBatch.value.takeIf { it != NO_ID } ?: library.addBatch(
                route.languageId,
                newBatchName.value.ifBlank { context.getString(de.volab.app.R.string.import_default_batch) },
            )
            val entities = ReviewLogic.toEntities(r.rows, batchId)
            library.addVocabList(entities)
            _step.value = ImportStep.Saved(entities.size)
        }
    }

    fun cancelWork() {
        job?.cancel()
    }
}

/** Word lists are small; 5 MB is far more than any real one. */
internal const val MAX_CSV_BYTES = 5 * 1024 * 1024

/** Reads up to [limit] bytes (InputStream.readNBytes needs Android 13). */
internal fun readAtMost(input: java.io.InputStream, limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    while (out.size() < limit) {
        val n = input.read(buf, 0, minOf(buf.size, limit - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
