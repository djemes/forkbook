package app.forkbook.ui.imports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.model.CookbookCandidate
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportStatus
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.settings.MAX_FORM_WIDTH
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A cookbook's checklist (IMP-8): what was found, which are ticked, and the cookbook's name. */
data class ChecklistState(
    val loaded: Boolean = false,
    /** The cookbook left Imports (discarded elsewhere, or all its recipes saved). */
    val gone: Boolean = false,
    val bookTitle: String = "",
    val candidates: List<CookbookCandidate> = emptyList(),
    val picked: Set<Int> = emptySet(),
    val importing: Boolean = false,
    /** Found in page photos: their numbers are the photos', not the book's pages. */
    val photos: Boolean = false,
) {
    /** Recipes not imported yet: the ones the ticks are about. */
    val open: List<Int> get() = candidates.indices.filter { candidates[it].childId == null }
}

@HiltViewModel(assistedFactory = CookbookChecklistViewModel.Factory::class)
class CookbookChecklistViewModel @AssistedInject constructor(
    @Assisted private val jobId: String,
    private val imports: ImportRepository,
) : ViewModel() {
    private val mutable = MutableStateFlow(ChecklistState())
    val state: StateFlow<ChecklistState> = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            val job = imports.job(jobId)?.takeIf { it.status == ImportStatus.CANDIDATES_READY }
            mutable.value = if (job == null) {
                ChecklistState(loaded = true, gone = true)
            } else {
                // Ticked by default, except what might not be a recipe.
                val picked = job.candidates.indices.filter { job.candidates[it].sure && job.candidates[it].childId == null }.toSet()
                ChecklistState(
                    loaded = true,
                    bookTitle = job.bookTitle.orEmpty(),
                    candidates = job.candidates,
                    picked = picked,
                    photos = job.kind == ImportKind.IMAGE,
                )
            }
        }
    }

    fun toggle(index: Int) = mutable.update { s -> s.copy(picked = if (index in s.picked) s.picked - index else s.picked + index) }

    fun selectAll() = mutable.update { it.copy(picked = it.open.toSet()) }

    fun selectNone() = mutable.update { it.copy(picked = emptySet()) }

    fun rename(title: String) = mutable.update { it.copy(bookTitle = title) }

    /** Makes the picked recipes imports of their own, then [onDone]. */
    fun import(onDone: () -> Unit) {
        val s = mutable.value
        if (s.importing || s.picked.isEmpty()) return
        mutable.value = s.copy(importing = true)
        viewModelScope.launch {
            imports.importRecipes(jobId, s.picked, s.bookTitle)
            onDone()
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(jobId: String): CookbookChecklistViewModel
    }
}

@Composable
fun CookbookChecklistRoute(jobId: String, onBack: () -> Unit) {
    val viewModel = hiltViewModel<CookbookChecklistViewModel, CookbookChecklistViewModel.Factory>(key = jobId) { it.create(jobId) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    CookbookChecklistScreen(
        state = state,
        onBack = onBack,
        actions = ChecklistActions(
            onToggle = viewModel::toggle,
            onSelectAll = viewModel::selectAll,
            onSelectNone = viewModel::selectNone,
            onRename = viewModel::rename,
            onImport = { viewModel.import(onBack) },
        ),
    )
}

data class ChecklistActions(
    val onToggle: (Int) -> Unit = {},
    val onSelectAll: () -> Unit = {},
    val onSelectNone: () -> Unit = {},
    val onRename: (String) -> Unit = {},
    val onImport: () -> Unit = {},
)

/**
 * The checklist, laid out like the recipe editor (Forkcast's form pages): back arrow, the list, and a full-width
 * Import button at the bottom with one line above it saying what's missing. Each row toggles as a whole, with its
 * checkbox, as Forkcast's agreement rows do. Rows already imported stay, marked, and can't be ticked again.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CookbookChecklistScreen(state: ChecklistState, onBack: () -> Unit, actions: ChecklistActions) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.book_choose_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = { if (state.loaded && !state.gone) ImportBar(state, actions.onImport) },
    ) { padding ->
        if (!state.loaded) return@Scaffold
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxSize(),
            ) {
                if (state.gone) {
                    item(key = "gone") { Text(stringResource(R.string.book_gone), style = MaterialTheme.typography.bodyLarge) }
                    return@LazyColumn
                }
                item(key = "intro") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        Text(stringResource(R.string.book_intro), style = MaterialTheme.typography.bodyLarge)
                        OutlinedTextField(
                            value = state.bookTitle,
                            onValueChange = actions.onRename,
                            label = { Text(stringResource(R.string.book_name_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.Center) {
                            TextButton(onClick = actions.onSelectAll, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.book_select_all)) }
                            TextButton(onClick = actions.onSelectNone, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.book_select_none)) }
                            HelpLink(HelpEntry.IMPORT_COOKBOOK)
                        }
                    }
                }
                itemsIndexed(state.candidates, key = { i, _ -> "c$i" }) { i, candidate ->
                    CandidateRow(candidate, state.photos, checked = i in state.picked || candidate.childId != null, onToggle = { actions.onToggle(i) })
                }
            }
        }
    }
}

@Composable
private fun CandidateRow(candidate: CookbookCandidate, photos: Boolean, checked: Boolean, onToggle: () -> Unit) {
    val imported = candidate.childId != null
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = !imported, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(vertical = 4.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = !imported, modifier = Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(candidate.title, style = MaterialTheme.typography.bodyLarge, color = if (imported) muted else MaterialTheme.colorScheme.onSurface)
            val lines = listOfNotNull(
                candidate.pages?.let { pages ->
                    val many = pages.contains('–')
                    stringResource(
                        when {
                            photos -> if (many) R.string.book_photos else R.string.book_photo
                            else -> if (many) R.string.book_pages else R.string.book_page
                        },
                        pages,
                    )
                },
                stringResource(R.string.book_imported).takeIf { imported },
                stringResource(R.string.book_unsure).takeIf { !candidate.sure && !imported },
            )
            if (lines.isNotEmpty()) Text(lines.joinToString(SEPARATOR), style = MaterialTheme.typography.bodyMedium, color = muted)
        }
    }
}

/** Above the keyboard, like the editor's Save. */
@Composable
private fun ImportBar(state: ChecklistState, onImport: () -> Unit) {
    val count = state.picked.size
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp),
    ) {
        if (count == 0) {
            Text(
                stringResource(R.string.book_import_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }
        Button(
            onClick = onImport,
            enabled = count > 0 && !state.importing,
            modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(pluralStringResource(R.plurals.book_import, count, count))
        }
    }
}

private const val SEPARATOR = " · "
