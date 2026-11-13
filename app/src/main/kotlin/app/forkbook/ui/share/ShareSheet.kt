package app.forkbook.ui.share

import android.content.ClipData
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.ui.common.ToggleRow
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

/** The Share sheet (IMP-14, IMP-15): which recipes, which format, and whether the notes go. */
data class ShareState(
    val ids: List<String> = emptyList(),
    val titles: List<String> = emptyList(),
    /** PDF first and preselected (owner, 8.14): anyone can open it. Each sheet starts here again. */
    val format: ShareFormat = ShareFormat.PDF,
    val includeNotes: Boolean = false,
    /** Only then is "Include my notes" offered. */
    val anyNotes: Boolean = false,
    /** A cookbook's recipe is among them (LIB-7): one line asks to share it for personal use only. */
    val anyPersonal: Boolean = false,
    val busy: Boolean = false,
    val failed: Boolean = false,
    /** Written: the sheet hands it to Android's share sheet. */
    val ready: Uri? = null,
)

@HiltViewModel
class ShareViewModel @Inject constructor(
    private val recipes: RecipeRepository,
    private val shares: RecipeShares,
) : ViewModel() {
    private val mutable = MutableStateFlow(ShareState())
    val state: StateFlow<ShareState> = mutable.asStateFlow()

    fun open(ids: List<String>) {
        if (ids == mutable.value.ids) return
        mutable.value = ShareState(ids = ids)
        viewModelScope.launch {
            val found = ids.mapNotNull { recipes.get(it) }
            mutable.update {
                it.copy(
                    ids = found.map { r -> r.id },
                    titles = found.map { r -> r.title },
                    anyNotes = found.any { r -> !r.notes.isNullOrBlank() },
                    anyPersonal = found.any { r -> r.personalOnly },
                )
            }
        }
    }

    fun setFormat(format: ShareFormat) = mutable.update { it.copy(format = format, failed = false) }

    fun setIncludeNotes(on: Boolean) = mutable.update { it.copy(includeNotes = on) }

    /** Writes the file in the screen's language ([res]) for the share sheet. */
    fun share(res: Resources) {
        val s = mutable.value
        if (s.busy || s.ids.isEmpty()) return
        mutable.value = s.copy(busy = true, failed = false)
        val label = s.titles.singleOrNull() ?: res.getQuantityString(R.plurals.share_file_label, s.ids.size, s.ids.size)
        viewModelScope.launch {
            val uri = try {
                shares.write(s.ids, s.format, s.includeNotes && s.anyNotes, label, res)
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) { // FileProvider couldn't map the file.
                null
            }
            mutable.update { it.copy(busy = false, failed = uri == null, ready = uri) }
        }
    }

    fun handedOver() = mutable.update { it.copy(ready = null) }

    /** The sheet closed: the next one starts fresh. */
    fun reset() {
        mutable.value = ShareState()
    }
}

/** Share for [ids]: the sheet, then Android's share sheet with the file. [onShared] once handed over; [onDismiss] if closed. */
@Composable
fun ShareRecipesSheet(ids: List<String>, onDismiss: () -> Unit, onShared: () -> Unit = onDismiss, viewModel: ShareViewModel = hiltViewModel()) {
    LaunchedEffect(ids) { viewModel.open(ids) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val chooserTitle = stringResource(R.string.share_chooser_title)
    LaunchedEffect(state.ready) {
        val uri = state.ready ?: return@LaunchedEffect
        viewModel.handedOver()
        val send = Intent(Intent.ACTION_SEND).apply {
            type = state.format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, chooserTitle))
        viewModel.reset()
        onShared()
    }
    val res = LocalResources.current
    val close = {
        viewModel.reset()
        onDismiss()
    }
    ShareSheet(
        state,
        ShareActions(onFormat = viewModel::setFormat, onNotes = viewModel::setIncludeNotes, onShare = { viewModel.share(res) }),
        onDismiss = close,
    )
}

data class ShareActions(
    val onFormat: (ShareFormat) -> Unit = {},
    val onNotes: (Boolean) -> Unit = {},
    val onShare: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(state: ShareState, actions: ShareActions, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ShareSheetContent(state, actions)
    }
}

/** Laid out like the Add sheet: the title, two large choices, then a switch and the button. */
@Composable
fun ShareSheetContent(state: ShareState, actions: ShareActions) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Text(
            state.titles.singleOrNull()?.let { stringResource(R.string.share_title_one, it) }
                ?: pluralStringResource(R.plurals.share_title_many, state.ids.size, state.ids.size),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup().padding(top = 8.dp)) {
            FormatCard(ShareFormat.PDF, R.drawable.ic_picture_as_pdf, R.string.share_format_pdf, R.string.share_format_pdf_detail, state.format, actions.onFormat)
            FormatCard(ShareFormat.FILE, R.drawable.ic_recipe, R.string.share_format_file, R.string.share_format_file_detail, state.format, actions.onFormat)
        }
        if (state.anyNotes) {
            ToggleRow(
                label = stringResource(R.string.share_notes),
                detail = stringResource(R.string.share_notes_detail).takeUnless { state.includeNotes },
                checked = state.includeNotes,
                onChange = actions.onNotes,
            )
        }
        if (state.anyPersonal) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Icon(
                    painterResource(R.drawable.ic_lock),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp).padding(top = 2.dp),
                )
                Text(stringResource(R.string.share_personal), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (state.failed) {
            Text(stringResource(R.string.share_failed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            HelpLink(HelpEntry.RECIPE_SHARE)
        }
        Button(
            onClick = actions.onShare,
            enabled = !state.busy && state.ids.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp),
        ) { Text(stringResource(R.string.share_button)) }
    }
}

/** One large choice of format, for this sheet and the shopping list's Export. */
@Composable
internal fun <T> FormatCard(
    format: T,
    @DrawableRes icon: Int,
    title: Int,
    detail: Int,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val chosen = format == selected
    OutlinedCard(
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth().selectable(selected = chosen, role = Role.RadioButton, onClick = { onSelect(format) }),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected = chosen, onClick = null)
        }
    }
}
