package de.volab.app.ui.parent

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import de.volab.app.R
import de.volab.app.data.db.LearnerEntity
import de.volab.app.data.db.SyncAccountEntity
import de.volab.app.data.db.SyncHintEntity
import de.volab.app.data.db.VoLabDatabase
import de.volab.app.domain.ai.BaseUrlPolicy
import de.volab.app.domain.sync.RecoveryCode
import de.volab.app.domain.sync.SyncEngine
import de.volab.app.domain.sync.SyncError
import de.volab.app.domain.sync.SyncInvite
import de.volab.app.domain.sync.SyncTarget
import de.volab.app.share.QrScanner
import de.volab.app.ui.common.AppLanguage
import de.volab.app.ui.common.ConfirmDialog
import de.volab.app.ui.common.NoticeCard
import de.volab.app.ui.common.NoticeKind
import de.volab.app.ui.common.VoTopBar
import de.volab.app.ui.nav.NO_ID
import de.volab.app.ui.nav.ParentSyncRoute
import de.volab.app.ui.share.QrCodeImage
import de.volab.app.ui.share.qrBitmap
import java.net.URI
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SyncStep {
    data object Main : SyncStep

    /** Address, user, password; with [withCode] also the recovery code. */
    data class Form(val withCode: Boolean) : SyncStep

    data class Scan(val notACode: Boolean = false) : SyncStep

    /** A pairing code was scanned: shows where it leads (never the password). */
    data class Confirm(val host: String, val user: String) : SyncStep

    /** The recovery code, right after setting up or when asked for. */
    data class Code(val code: String) : SyncStep

    /** Pairing QR code for another device. */
    data class Qr(val text: String) : SyncStep

    /** A learner was brought to this device. */
    data class Joined(val name: String) : SyncStep
}

/**
 * Sync of one learner ([ParentSyncRoute.learnerId]), or bringing a learner from another device ([NO_ID]).
 * Password, key and scanned codes are kept in memory only while needed (never in saved state).
 */
@HiltViewModel
class SyncViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    val scanner: QrScanner,
    private val engine: SyncEngine,
    private val db: VoLabDatabase,
) : ViewModel() {
    val learnerId: Long? = savedStateHandle.toRoute<ParentSyncRoute>().learnerId.takeIf { it != NO_ID }

    val learner: StateFlow<LearnerEntity?> = (learnerId?.let { db.learnerDao().observe(it) } ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val account: StateFlow<SyncAccountEntity?> = (learnerId?.let { db.syncDao().observeAccount(it) } ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Address and user from a restored backup, to pre-fill "restore sync". */
    val hint: StateFlow<SyncHintEntity?> = (learnerId?.let { db.syncDao().observeHint(it) } ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val running: StateFlow<Boolean> = engine.running.map { learnerId != null && learnerId in it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _step = MutableStateFlow<SyncStep>(SyncStep.Main)
    val step: StateFlow<SyncStep> = _step

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    /** Error code of the last action on this screen (see [SyncError]). */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    /** Addresses to offer when the folder could not be made or found at the entered one (see [SyncError.ChooseFolder]). */
    private val _folders = MutableStateFlow<List<String>>(emptyList())
    val folders: StateFlow<List<String>> = _folders

    private var pending: SyncTarget? = null

    fun go(step: SyncStep) {
        _error.value = null
        _folders.value = emptyList()
        if (step !is SyncStep.Confirm) pending = null
        _step.value = step
    }

    fun create(url: String, user: String, password: String) = run {
        val id = learnerId ?: return@run Result.failure(SyncError.NotFound())
        engine.createNew(id, url, user, password).map { SyncStep.Code(it) }
    }

    fun connectWithCode(url: String, user: String, password: String, code: String) = run {
        val parts = RecoveryCode.parse(code) ?: return@run Result.failure(SyncError.WrongKey())
        connect(SyncTarget(url.trim(), user.trim(), password, parts.folder, parts.key))
    }

    fun onScanned(text: String) {
        if (_step.value !is SyncStep.Scan) return
        val invite = SyncInvite.parse(text)
        if (invite == null) {
            _step.value = SyncStep.Scan(notACode = true)
            return
        }
        pending = SyncTarget.of(invite)
        _step.value = SyncStep.Confirm(hostOf(invite.u), invite.n)
    }

    fun connectScanned() = run {
        val target = pending ?: return@run Result.success(SyncStep.Main)
        connect(target)
    }

    fun syncNow() = viewModelScope.launch { learnerId?.let { engine.sync(it) } }

    fun showQr() = viewModelScope.launch {
        val id = learnerId ?: return@launch
        engine.target(id)?.let { _step.value = SyncStep.Qr(SyncInvite.encode(it.invite())) }
    }

    fun showCode() = viewModelScope.launch {
        val id = learnerId ?: return@launch
        engine.recoveryCode(id)?.let { _step.value = SyncStep.Code(it) }
    }

    /** Result of the last "stop sync" that needs a word to the parents (see [SyncEngine.StopResult]). */
    private val _stopResult = MutableStateFlow<SyncEngine.StopResult?>(null)
    val stopResult: StateFlow<SyncEngine.StopResult?> = _stopResult

    fun dismissStopResult() {
        _stopResult.value = null
    }

    fun stop(force: Boolean = false) = viewModelScope.launch {
        _busy.value = true
        val result = learnerId?.let { engine.stop(it, force) }
        _busy.value = false
        _stopResult.value = result?.takeIf { it != SyncEngine.StopResult.STOPPED }
        _step.value = SyncStep.Main
    }

    private suspend fun connect(target: SyncTarget): Result<SyncStep> {
        val id = learnerId
        return if (id != null) {
            engine.joinExisting(id, target).map { SyncStep.Main }
        } else {
            engine.joinNew(target).map { newId -> SyncStep.Joined(db.learnerDao().get(newId)?.name.orEmpty()) }
        }
    }

    private fun run(block: suspend () -> Result<SyncStep>) = viewModelScope.launch {
        if (_busy.value) return@launch
        _busy.value = true
        _error.value = null
        _folders.value = emptyList()
        block()
            .onSuccess {
                pending = null
                _step.value = it
            }
            .onFailure {
                _error.value = (it as? SyncError)?.code ?: SyncError.Network().code
                _folders.value = (it as? SyncError.ChooseFolder)?.urls.orEmpty()
            }
        _busy.value = false
    }

    override fun onCleared() {
        pending = null
    }

    companion object {
        fun hostOf(url: String) = runCatching { URI(url.trim()).host }.getOrNull() ?: url
    }
}

@Composable
fun syncErrorText(code: String): String = when {
    code.startsWith("server_") -> stringResource(R.string.sync_err_server, code.removePrefix("server_").toIntOrNull() ?: 0)
    else -> stringResource(
        when (code) {
            "auth" -> R.string.sync_err_auth
            "not_found" -> R.string.sync_err_not_found
            "wrong_key" -> R.string.sync_err_wrong_key
            "format" -> R.string.sync_err_format
            "address" -> R.string.sync_err_address
            "empty" -> R.string.sync_err_empty
            "already_here" -> R.string.sync_err_already_here
            "setup" -> R.string.sync_err_setup
            "busy" -> R.string.sync_err_busy
            "not_webdav" -> R.string.sync_err_not_webdav
            "choose_folder" -> R.string.sync_err_choose_folder
            "found_webdav" -> R.string.sync_err_found_webdav
            else -> R.string.sync_err_network
        },
    )
}

@Composable
fun SyncScreen(onBack: () -> Unit, vm: SyncViewModel = hiltViewModel()) {
    val step by vm.step.collectAsStateWithLifecycle()
    val learner by vm.learner.collectAsStateWithLifecycle()
    val account by vm.account.collectAsStateWithLifecycle()
    val title = learner?.let { stringResource(R.string.sync_title_for, it.name) } ?: stringResource(R.string.sync_title)
    val back = { if (step == SyncStep.Main || step is SyncStep.Joined) onBack() else vm.go(SyncStep.Main) }
    Scaffold(topBar = { VoTopBar(title, onBack = back) }) { padding ->
        when (val s = step) {
            is SyncStep.Scan -> Box(Modifier.fillMaxSize().padding(padding)) {
                vm.scanner.Scanner(onCode = vm::onScanned, modifier = Modifier.fillMaxSize())
                Card(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.sync_scan_point))
                        if (s.notACode) Text(stringResource(R.string.sync_scan_not_code), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            else -> Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (s) {
                    SyncStep.Main -> if (account != null) SyncOn(vm, account!!) else SyncOff(vm, learner)
                    is SyncStep.Form -> SyncForm(vm, s.withCode, learner, vm.hint.collectAsStateWithLifecycle().value)
                    is SyncStep.Confirm -> SyncConfirm(vm, s, learner)
                    is SyncStep.Code -> SyncCode(s.code, onDone = { vm.go(SyncStep.Main) })
                    is SyncStep.Qr -> SyncQr(s.text, onDone = { vm.go(SyncStep.Main) })
                    is SyncStep.Joined -> SyncJoined(s.name, onBack)
                    is SyncStep.Scan -> Unit
                }
            }
        }
    }
}

@Composable
private fun ErrorLine(vm: SyncViewModel) {
    val error by vm.error.collectAsStateWithLifecycle()
    error?.let { Text(syncErrorText(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("sync_error")) }
}

@Composable
private fun SyncNotice() {
    NoticeCard(
        title = stringResource(R.string.sync_notice_title),
        short = stringResource(R.string.sync_notice_short),
        details = stringResource(R.string.sync_notice_more),
        kind = NoticeKind.CLOUD,
    )
}

@Composable
private fun SyncOff(vm: SyncViewModel, learner: LearnerEntity?) {
    if (learner != null) {
        Text(stringResource(R.string.sync_intro, learner.name), style = MaterialTheme.typography.bodyLarge)
    } else {
        Text(stringResource(R.string.sync_intro_join), style = MaterialTheme.typography.bodyLarge)
    }
    val hint by vm.hint.collectAsStateWithLifecycle()
    hint?.let { h ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.sync_restore_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.sync_restore_text, SyncViewModel.hostOf(h.url), h.user),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = { vm.go(SyncStep.Form(withCode = true)) }, modifier = Modifier.fillMaxWidth().testTag("sync_restore")) {
                    Text(stringResource(R.string.sync_restore_button))
                }
            }
        }
    }
    SyncNotice()
    if (learner != null) {
        Choice(stringResource(R.string.sync_new), stringResource(R.string.sync_new_desc), "sync_new") {
            vm.go(SyncStep.Form(withCode = false))
        }
    }
    Choice(stringResource(R.string.sync_scan), stringResource(R.string.sync_scan_desc), "sync_scan") { vm.go(SyncStep.Scan()) }
    Choice(stringResource(R.string.sync_with_code), stringResource(R.string.sync_with_code_desc), "sync_with_code") {
        vm.go(SyncStep.Form(withCode = true))
    }
}

@Composable
private fun Choice(title: String, desc: String, tag: String, onClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag(tag)) { Text(title) }
        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SyncForm(vm: SyncViewModel, withCode: Boolean, learner: LearnerEntity?, hint: SyncHintEntity?) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var url by rememberSaveable(hint) { mutableStateOf(hint?.url ?: "https://") }
    var user by rememberSaveable(hint) { mutableStateOf(hint?.user.orEmpty()) }
    // The recovery code is the key to all synced data: no screenshots while it is typed in (audit L6).
    if (withCode) SecureScreen()
    // Password and code only in memory, not in the saved state.
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    if (withCode &&
        learner != null
    ) {
        Text(stringResource(R.string.sync_merge_hint, learner.name), style = MaterialTheme.typography.bodyMedium)
    }
    OutlinedTextField(
        value = url,
        onValueChange = { url = it.trim() },
        label = { Text(stringResource(R.string.sync_url)) },
        supportingText = {
            Column {
                Text(
                    if (url.length > 8 &&
                        !BaseUrlPolicy.isAllowed(url)
                    ) {
                        syncErrorText("address")
                    } else {
                        stringResource(R.string.sync_url_hint)
                    },
                )
                if (BaseUrlPolicy.check(url) == BaseUrlPolicy.Verdict.OK_LOCAL_HTTP) {
                    Text(
                        stringResource(R.string.sync_url_local_http),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("sync_url_http_warning"),
                    )
                }
            }
        },
        isError = url.length > 8 && !BaseUrlPolicy.isAllowed(url),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().testTag("sync_url"),
    )
    OutlinedTextField(
        value = user,
        onValueChange = { user = it },
        label = { Text(stringResource(R.string.sync_user)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().testTag("sync_user"),
    )
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text(stringResource(R.string.sync_password)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().testTag("sync_password"),
    )
    val codeOk = RecoveryCode.parse(code) != null
    if (withCode) {
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.uppercase() },
            label = { Text(stringResource(R.string.sync_code)) },
            isError = code.length >= 20 && !codeOk,
            supportingText = { if (code.length >= 20 && !codeOk) Text(stringResource(R.string.sync_code_invalid)) },
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.fillMaxWidth().testTag("sync_code"),
        )
    }
    ErrorLine(vm)
    val folders by vm.folders.collectAsStateWithLifecycle()
    if (folders.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val found = vm.error.collectAsStateWithLifecycle().value == "found_webdav"
            folders.forEachIndexed { i, address ->
                val name = address.trimEnd('/').substringAfterLast('/')
                OutlinedButton(
                    onClick = { url = address },
                    modifier = Modifier.fillMaxWidth().testTag(if (found) "sync_found_$i" else "sync_folder_$name"),
                ) {
                    Text(
                        if (found) {
                            stringResource(R.string.sync_use_address, address.substringAfter("://").trimEnd('/'))
                        } else {
                            stringResource(R.string.sync_use_folder, name)
                        },
                    )
                }
            }
        }
    }
    if (busy) Working()
    Button(
        onClick = { if (withCode) vm.connectWithCode(url, user, password, code) else vm.create(url, user, password) },
        enabled = !busy && BaseUrlPolicy.isAllowed(url) && user.isNotBlank() && password.isNotEmpty() && (!withCode || codeOk),
        modifier = Modifier.fillMaxWidth().testTag("sync_connect"),
    ) { Text(stringResource(R.string.sync_connect)) }
}

@Composable
private fun Working() {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator()
        Text(stringResource(R.string.sync_working), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SyncConfirm(vm: SyncViewModel, s: SyncStep.Confirm, learner: LearnerEntity?) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    Text(stringResource(R.string.sync_found_title), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.sync_found_text, s.host, s.user), style = MaterialTheme.typography.bodyLarge)
    if (learner != null) Text(stringResource(R.string.sync_merge_hint, learner.name), style = MaterialTheme.typography.bodyMedium)
    SyncNotice()
    ErrorLine(vm)
    if (busy) Working()
    Button(onClick = vm::connectScanned, enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("sync_connect")) {
        Text(stringResource(R.string.sync_connect))
    }
    OutlinedButton(onClick = { vm.go(SyncStep.Scan()) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.share_scan_again))
    }
}

@Composable
private fun SyncCode(code: String, onDone: () -> Unit) {
    SecureScreen()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onDone() }
    Text(stringResource(R.string.sync_code_title), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.sync_code_text), style = MaterialTheme.typography.bodyLarge)
    Card(Modifier.fillMaxWidth()) {
        Text(
            code,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.padding(16.dp).testTag("sync_code_text"),
        )
    }
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    val label = stringResource(R.string.sync_code_title)
    OutlinedButton(
        onClick = {
            copySecret(context, label, code)
            copied = true
        },
        modifier = Modifier.fillMaxWidth().testTag("sync_code_copy"),
    ) { Text(stringResource(R.string.sync_code_copy)) }
    if (copied) Text(stringResource(R.string.sync_code_copied), style = MaterialTheme.typography.bodyMedium)
    Button(onClick = onDone, modifier = Modifier.fillMaxWidth().testTag("sync_code_done")) { Text(stringResource(R.string.sync_code_done)) }
}

/** Copies the recovery code, marked as sensitive so Android hides it in the clipboard preview and keyboard suggestions. */
private fun copySecret(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(
        ClipData.newPlainText(label, text).apply {
            description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        },
    )
}

@Composable
private fun SyncQr(text: String, onDone: () -> Unit) {
    SecureScreen()
    var left by remember { mutableIntStateOf(SHOW_SECONDS) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onDone() }
    LaunchedEffect(text) {
        for (s in SHOW_SECONDS downTo 1) {
            left = s
            delay(1_000)
        }
        onDone()
    }
    Text(stringResource(R.string.sync_qr_title), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.sync_qr_text), style = MaterialTheme.typography.bodyLarge)
    NoticeCard(
        title = stringResource(R.string.sync_qr_notice_title),
        short = stringResource(R.string.sync_qr_notice_short),
        kind = NoticeKind.WARNING,
    )
    val bitmap = remember(text) { qrBitmap(text) }
    QrCodeImage(bitmap, stringResource(R.string.sync_qr_desc), Modifier.testTag("sync_qr"))
    LinearProgressIndicator(progress = { left / SHOW_SECONDS.toFloat() }, modifier = Modifier.fillMaxWidth())
    Text(stringResource(R.string.key_give_seconds, left), style = MaterialTheme.typography.bodySmall)
    Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.key_give_done)) }
}

private const val SHOW_SECONDS = 60

@Composable
private fun SyncOn(vm: SyncViewModel, account: SyncAccountEntity) {
    val running by vm.running.collectAsStateWithLifecycle()
    var stopping by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.sync_card_on), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.sync_status_server, SyncViewModel.hostOf(account.url)),
                style = MaterialTheme.typography.bodyMedium,
            )
            val last = account.lastSyncAt
            Text(
                if (last == null) {
                    stringResource(R.string.sync_status_never)
                } else {
                    stringResource(
                        R.string.sync_status_last,
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, AppLanguage.uiLocale).format(Date(last)),
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("sync_last"),
            )
            account.lastError?.let {
                Text(syncErrorText(it), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("sync_error"))
            }
        }
    }
    Text(stringResource(R.string.sync_status_auto), style = MaterialTheme.typography.bodyMedium)
    Button(onClick = { vm.syncNow() }, enabled = !running, modifier = Modifier.fillMaxWidth().testTag("sync_now")) {
        if (running) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("  " + stringResource(R.string.sync_running))
        } else {
            Text(stringResource(R.string.sync_now))
        }
    }
    val secrets = de.volab.app.ui.common.rememberParentHurdle(
        R.string.hurdle_pin_text_secret,
        always = true,
        numberTextRes = R.string.hurdle_number_text_secret,
    )
    OutlinedButton(onClick = { secrets.guard { vm.showQr() } }, modifier = Modifier.fillMaxWidth().testTag("sync_show_qr")) {
        Text(stringResource(R.string.sync_show_qr))
    }
    OutlinedButton(onClick = { secrets.guard { vm.showCode() } }, modifier = Modifier.fillMaxWidth().testTag("sync_show_code")) {
        Text(stringResource(R.string.sync_show_code))
    }
    SyncNotice()
    TextButton(onClick = { stopping = true }, modifier = Modifier.testTag("sync_stop")) {
        Text(stringResource(R.string.sync_stop), color = MaterialTheme.colorScheme.error)
    }
    val stopResult by vm.stopResult.collectAsStateWithLifecycle()
    if (stopResult == SyncEngine.StopResult.NOT_SYNCED) {
        ConfirmDialog(
            title = stringResource(R.string.sync_stop_not_synced_title),
            text = stringResource(R.string.sync_stop_not_synced_text),
            confirmLabel = stringResource(R.string.sync_stop_anyway),
            destructive = true,
            onConfirm = {
                vm.dismissStopResult()
                vm.stop(force = true)
            },
            onDismiss = vm::dismissStopResult,
        )
    }
    if (stopping) {
        ConfirmDialog(
            title = stringResource(R.string.sync_stop_title),
            text = stringResource(R.string.sync_stop_text),
            confirmLabel = stringResource(R.string.sync_stop),
            destructive = true,
            onConfirm = {
                vm.stop()
                stopping = false
            },
            onDismiss = { stopping = false },
        )
    }
}

@Composable
private fun SyncJoined(name: String, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
        Text(stringResource(R.string.sync_joined, name), style = MaterialTheme.typography.titleLarge)
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.key_give_done)) }
    }
}
