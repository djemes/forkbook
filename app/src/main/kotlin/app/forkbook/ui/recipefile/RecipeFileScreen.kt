package app.forkbook.ui.recipefile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.backup.FileRecipe
import app.forkbook.core.data.backup.OpenedRecipeFile
import app.forkbook.core.data.backup.RecipeFileProblem
import app.forkbook.core.data.backup.RecipeFiles
import app.forkbook.core.data.imports.AddedRecipes
import app.forkbook.core.data.imports.RecipeBundles
import app.forkbook.core.model.ReviewNeed
import app.forkbook.ui.help.HelpEntry
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.recipe.CoverImage
import app.forkbook.ui.settings.MAX_FORM_WIDTH
import coil3.compose.AsyncImage
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * A recipe file's checklist (IMP-14): every recipe it holds, ticked unless it's already here. [json]: recipe JSON or a
 * zip of it (Phase 8.8), whose rows say what needs a look.
 */
data class RecipeFileState(
    val loaded: Boolean = false,
    val problem: RecipeFileProblem? = null,
    val recipes: List<FileRecipe> = emptyList(),
    val picked: Set<String> = emptySet(),
    val adding: Boolean = false,
    val json: Boolean = false,
)

@HiltViewModel(assistedFactory = RecipeFileViewModel.Factory::class)
class RecipeFileViewModel @AssistedInject constructor(
    @Assisted private val name: String,
    private val intake: RecipeFileIntake,
    private val files: RecipeFiles,
    private val bundles: RecipeBundles,
) : ViewModel() {
    private val mutable = MutableStateFlow(RecipeFileState())
    val state: StateFlow<RecipeFileState> = mutable.asStateFlow()
    private var opened: OpenedRecipeFile? = null

    init {
        viewModelScope.launch {
            val file = intake.file(name)
            val result = try {
                file?.let { bundles.open(it) ?: it.inputStream().use { input -> files.open(input) } } ?: OpenedRecipeFile.Rejected(RecipeFileProblem.UNREADABLE)
            } catch (_: IOException) {
                OpenedRecipeFile.Rejected(RecipeFileProblem.UNREADABLE)
            }
            mutable.value = when (result) {
                is OpenedRecipeFile.Rejected -> RecipeFileState(loaded = true, problem = result.problem)
                else -> {
                    opened = result
                    // Every recipe, so it's clear what comes in; one already here starts unticked (owner, 2026-11-03).
                    RecipeFileState(
                        loaded = true,
                        recipes = result.recipes,
                        picked = result.recipes.filter { it.duplicateOf == null }.map { it.id }.toSet(),
                        json = result is OpenedRecipeFile.Drafts,
                    )
                }
            }
        }
    }

    fun toggle(id: String) = mutable.update { s -> s.copy(picked = if (id in s.picked) s.picked - id else s.picked + id) }

    fun selectAll() = mutable.update { s -> s.copy(picked = s.recipes.map { it.id }.toSet()) }

    fun selectNone() = mutable.update { it.copy(picked = emptySet()) }

    /** Adds the ticked recipes, then [onDone] with what went to the Library and what waits in Imports for review. */
    fun add(onDone: (AddedRecipes) -> Unit) {
        val s = mutable.value
        val file = opened ?: return
        if (s.adding || s.picked.isEmpty()) return
        mutable.value = s.copy(adding = true)
        viewModelScope.launch {
            // Once started it finishes, even if the page is left mid-way.
            val added = withContext(NonCancellable) {
                when (file) {
                    is OpenedRecipeFile.Ok -> AddedRecipes(files.add(file, s.picked), emptyList())
                    is OpenedRecipeFile.Drafts -> bundles.add(file, s.picked)
                    is OpenedRecipeFile.Rejected -> AddedRecipes(emptyList(), emptyList())
                }
            }
            onDone(added)
        }
    }

    override fun onCleared() {
        // The checklist is gone: so are its copy of the file and its pictures. A few small files, so at once.
        files.closeNow()
        intake.deleteNow(name)
    }

    @AssistedFactory
    interface Factory {
        fun create(name: String): RecipeFileViewModel
    }
}

/** Where the checklist goes when it's done. */
data class RecipeFileNav(
    val onBack: () -> Unit = {},
    /** Added: the new recipes, and the imports left for review. */
    val onAdded: (AddedRecipes) -> Unit = {},
    /** A backup was opened: Settings › Backup & data, where it's restored. */
    val onBackup: () -> Unit = {},
)

@Composable
fun RecipeFileRoute(name: String, nav: RecipeFileNav) {
    val viewModel = hiltViewModel<RecipeFileViewModel, RecipeFileViewModel.Factory>(key = name) { it.create(name) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    RecipeFileScreen(
        state,
        RecipeFileActions(
            onBack = nav.onBack,
            onToggle = viewModel::toggle,
            onSelectAll = viewModel::selectAll,
            onSelectNone = viewModel::selectNone,
            onAdd = { viewModel.add(nav.onAdded) },
            onBackup = nav.onBackup,
        ),
    )
}

data class RecipeFileActions(
    val onBack: () -> Unit = {},
    val onToggle: (String) -> Unit = {},
    val onSelectAll: () -> Unit = {},
    val onSelectNone: () -> Unit = {},
    val onAdd: () -> Unit = {},
    val onBackup: () -> Unit = {},
)

/**
 * Laid out like a cookbook's checklist (and Forkcast's form pages): back arrow, the list, and a full-width Add button
 * at the bottom with one line above it saying what's missing. Each row toggles as a whole.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeFileScreen(state: RecipeFileState, actions: RecipeFileActions) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recipe_file_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.action_back)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = { if (state.loaded && state.problem == null) AddBar(state, actions.onAdd) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            when {
                !state.loaded -> CircularProgressIndicator(Modifier.padding(32.dp))
                state.problem != null -> Problem(state.problem, actions.onBackup)
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxSize(),
                ) {
                    item(key = "intro") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                            val intro = if (state.json) R.plurals.bulk_intro else R.plurals.recipe_file_intro
                            Text(pluralStringResource(intro, state.recipes.size, state.recipes.size), style = MaterialTheme.typography.bodyLarge)
                            if (state.recipes.any { it.needs.any { need -> need != ReviewNeed.DUPLICATE } }) {
                                Text(stringResource(R.string.bulk_review_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.Center) {
                                if (state.recipes.size > 1) {
                                    TextButton(onClick = actions.onSelectAll, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.recipe_file_select_all)) }
                                    TextButton(onClick = actions.onSelectNone, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.recipe_file_select_none)) }
                                }
                                HelpLink(if (state.json) HelpEntry.IMPORT_BULK else HelpEntry.RECIPE_FILE)
                            }
                        }
                    }
                    items(state.recipes, key = { it.id }) { recipe ->
                        RecipeRow(recipe, checked = recipe.id in state.picked, onToggle = { actions.onToggle(recipe.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeRow(recipe: FileRecipe, checked: Boolean, onToggle: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(vertical = 6.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        val cover = recipe.cover
        if (cover != null) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
            )
        } else {
            CoverImage(null, Modifier.size(56.dp), corner = 8.dp, iconSize = 24.dp)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(recipe.title, style = MaterialTheme.typography.bodyLarge)
            if (recipe.duplicateOf != null) {
                Text(stringResource(R.string.recipe_file_already), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            needsLine(recipe)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** "Needs a look: no servings · 3 lines with no amount", or null when it goes straight in. A duplicate says so on its own line. */
@Composable
private fun needsLine(recipe: FileRecipe): String? {
    val reasons = recipe.needs.sorted().mapNotNull { need ->
        when (need) {
            ReviewNeed.INCOMPLETE -> stringResource(R.string.bulk_need_incomplete)
            ReviewNeed.NO_AMOUNT -> pluralStringResource(R.plurals.bulk_need_no_amount, recipe.noAmount, recipe.noAmount)
            ReviewNeed.NO_SERVINGS -> stringResource(R.string.bulk_need_no_servings)
            ReviewNeed.PICTURE -> stringResource(R.string.bulk_need_picture)
            ReviewNeed.DUPLICATE -> null
        }
    }
    if (reasons.isEmpty()) return null
    return stringResource(R.string.bulk_needs, reasons.joinToString(stringResource(R.string.list_separator)))
}

@Composable
private fun Problem(problem: RecipeFileProblem, onBackup: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxWidth().padding(16.dp),
    ) {
        Text(
            stringResource(
                when (problem) {
                    RecipeFileProblem.UNREADABLE -> R.string.recipe_file_unreadable
                    RecipeFileProblem.IS_BACKUP -> R.string.recipe_file_is_backup
                    RecipeFileProblem.NEWER_VERSION -> R.string.recipe_file_newer
                    RecipeFileProblem.EMPTY -> R.string.recipe_file_empty
                },
            ),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (problem == RecipeFileProblem.IS_BACKUP) {
            OutlinedButton(onClick = onBackup, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.recipe_file_open_backup)) }
        }
        HelpLink(if (problem == RecipeFileProblem.IS_BACKUP) HelpEntry.BACKUP_RESTORE_FAILED else HelpEntry.RECIPE_FILE)
    }
}

@Composable
private fun AddBar(state: RecipeFileState, onAdd: () -> Unit) {
    val count = state.picked.size
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
    ) {
        if (count == 0) {
            Text(
                stringResource(R.string.recipe_file_add_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }
        Button(
            onClick = onAdd,
            enabled = count > 0 && !state.adding,
            modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Text(pluralStringResource(R.plurals.recipe_file_add, count, count))
        }
    }
}
