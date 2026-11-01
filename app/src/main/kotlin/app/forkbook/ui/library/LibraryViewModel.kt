package app.forkbook.ui.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.Tag
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LibraryLayout { LIST, GRID }

data class LibraryUiState(
    val query: LibraryQuery = LibraryQuery(),
    val recipes: List<RecipeSummary> = emptyList(),
    val loaded: Boolean = false,
    val layout: LibraryLayout = LibraryLayout.LIST,
    val cuisines: List<String> = emptyList(),
    val tags: List<Tag> = emptyList(),
    /** A recipe just deleted, while its Undo is offered. */
    val pendingUndo: Recipe? = null,
    /** Entries in Imports: the header's chip shows while there are any. */
    val importCount: Int = 0,
) {
    val isNarrowed: Boolean get() = query.text.isNotBlank() || query.filters.activeCount > 0
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    library: LibraryRepository,
    private val recipes: RecipeRepository,
    imports: ImportRepository,
    private val intake: ImportIntake,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val query = MutableStateFlow(LibraryQuery())
    private val undo = MutableStateFlow<Recipe?>(null)
    private val layout = savedState.getStateFlow(KEY_LAYOUT, LibraryLayout.LIST)

    private val results = query.flatMapLatest { library.observeLibrary(it) }
    private val choices = combine(library.observeCuisines(), library.observeTags()) { cuisines, tags -> cuisines to tags }

    private val page = combine(query, results, choices, layout, undo) { q, list, (cuisines, tags), layout, undo ->
        LibraryUiState(q, list, loaded = true, layout = layout, cuisines = cuisines, tags = tags, pendingUndo = undo)
    }

    val state: StateFlow<LibraryUiState> = combine(page, imports.jobs) { state, jobs -> state.copy(importCount = jobs.size) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LibraryUiState())

    fun setText(text: String) = query.update { it.copy(text = text) }

    fun addImport(text: String) = viewModelScope.launch { intake.add(text) }

    fun setFilters(filters: LibraryFilters) = query.update { it.copy(filters = filters) }

    fun clearSearchAndFilters() = query.update { LibraryQuery(sort = it.sort) }

    fun setSort(sort: LibrarySort) = query.update { it.copy(sort = sort) }

    fun toggleLayout() {
        savedState[KEY_LAYOUT] = if (layout.value == LibraryLayout.LIST) LibraryLayout.GRID else LibraryLayout.LIST
    }

    /** Deletes now and offers Undo (LIB-2). A second delete ends the first one's Undo. */
    fun delete(id: String) = viewModelScope.launch {
        undo.value?.let { recipes.forget(it) }
        undo.value = recipes.delete(id)
    }

    fun undoDelete() = viewModelScope.launch {
        val snapshot = undo.value ?: return@launch
        undo.value = null
        recipes.restore(snapshot)
    }

    /** The Undo snackbar went away without Undo. */
    fun undoExpired() = viewModelScope.launch {
        val snapshot = undo.value ?: return@launch
        undo.value = null
        recipes.forget(snapshot)
    }

    private companion object {
        const val KEY_LAYOUT = "layout"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
