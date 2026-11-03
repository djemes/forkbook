package app.forkbook.ui.library

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.CrashReports
import app.forkbook.R
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The Library's crash card, Forkcast's (Phase 8): the report from the last time the app closed on an error. */
@HiltViewModel
class CrashReportViewModel @Inject constructor(@ApplicationContext private val app: Context) : ViewModel() {
    private val _pending = MutableStateFlow(false)
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    init {
        viewModelScope.launch { _pending.value = withContext(Dispatchers.IO) { CrashReports.pending(app) != null } }
    }

    /** Copies the report to the file the user picked, then forgets it. */
    fun save(uri: Uri) = viewModelScope.launch {
        val saved = withContext(Dispatchers.IO) {
            runCatching {
                val report = CrashReports.pending(app) ?: return@runCatching
                app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(report.readBytes()) } ?: error("no stream")
                CrashReports.discard(app)
            }.isSuccess
        }
        // A failed save keeps the report and the card, so it can be tried again.
        if (saved) _pending.value = false
    }

    fun discard() = viewModelScope.launch {
        withContext(Dispatchers.IO) { CrashReports.discard(app) }
        _pending.value = false
    }
}

/** "Not now" deletes the report; "Save report…" opens Android's file picker. Forkcast's colors, words and buttons. */
@Composable
internal fun CrashReportCard(onSave: (Uri) -> Unit, onDiscard: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> uri?.let(onSave) }
    val fileName = stringResource(R.string.crash_file_name)
    NoticeCard(
        title = stringResource(R.string.crash_card_title),
        body = stringResource(R.string.crash_card_body),
        container = MaterialTheme.colorScheme.secondaryContainer,
        content = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        HelpLink(HelpEntry.PRIVACY_CRASH)
        TextButton(onClick = onDiscard) { Text(stringResource(R.string.crash_discard)) }
        TextButton(onClick = { picker.launch(fileName) }) { Text(stringResource(R.string.crash_save)) }
    }
}
