package app.forkbook.ui.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.recipe.GroupChoices
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.shopping.ShoppingRepository
import app.forkbook.core.domain.ask.AskResults
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.Tag
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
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
    /** The groups the Library's recipes are in, for Filters (LIB-12). */
    val groupChoices: GroupChoices = GroupChoices(),
    val tags: List<Tag> = emptyList(),
    /** Each shown recipe's groups, when Group by or a group filter needs them. */
    val groups: Map<String, RecipeGroups> = emptyMap(),
    /** Recipes just deleted, while their Undo is offered. */
    val pendingUndo: List<Recipe> = emptyList(),
    /** Recipes just taken out of the favorites, while their Undo is offered. */
    val pendingUnfavorite: List<RecipeSummary> = emptyList(),
    /** Entries in Imports: the header's chip shows while there are any. */
    val importCount: Int = 0,
    /** Long-pressed recipes (LIB-10), only those the search still shows. */
    val selection: Set<String> = emptySet(),
    /** How the recipes answer what the Ask bar holds (DSC-2); null while it's empty. */
    val ask: AskResults? = null,
) {
    val isNarrowed: Boolean get() = query.text.isNotBlank() || query.filters.activeCount > 0
    val isSelecting: Boolean get() = selection.isNotEmpty()

    /** ★ in the selection bar takes them out when every one is already a favorite. */
    val allSelectedFavorites: Boolean get() = isSelecting && recipes.filter { it.id in selection }.all { it.isFavorite }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
@Suppress("TooManyFunctions") // One function per thing the Library can do: search, filter, select, add, delete, undo.
class LibraryViewModel @Inject constructor(
    library: LibraryRepository,
    private val recipes: RecipeRepository,
    imports: ImportRepository,
    private val intake: ImportIntake,
    private val savedState: SavedStateHandle,
    settings: SettingsRepository,
    private val shopping: ShoppingRepository,
) : ViewModel() {

    private val query = MutableStateFlow(LibraryQuery())
    val undo = LibraryUndo(recipes, viewModelScope)
    private val selected = savedState.getStateFlow(KEY_SELECTION, ArrayList<String>())
    private val layout = savedState.getStateFlow(KEY_LAYOUT, LibraryLayout.LIST)
    private val grouping = savedState.getStateFlow(KEY_GROUPING, LibraryGrouping.NONE)

    private val words = settings.settings.map { it.mealTargets }.distinctUntilChanged()
    private val asked = combine(query, words, grouping) { q, w, g -> q.copy(words = w, grouping = g) }
    private val results = asked.flatMapLatest { library.observeResults(it) }
    private val choices = combine(library.observeGroupChoices(), library.observeTags()) { groups, tags -> groups to tags }

    private val page = combine(asked, results, choices, layout, undo.deleted) { q, found, (groups, tags), layout, undo ->
        LibraryUiState(
            q,
            found.recipes,
            loaded = true,
            layout = layout,
            groupChoices = groups,
            tags = tags,
            groups = found.groups,
            pendingUndo = undo,
            ask = found.ask,
        )
    }

    val state: StateFlow<LibraryUiState> = combine(page, imports.jobs, selected, undo.unfavorited) { state, jobs, picked, off ->
        val shown = state.recipes.mapTo(HashSet()) { it.id }
        state.copy(importCount = jobs.size, selection = picked.filterTo(LinkedHashSet()) { it in shown }, pendingUnfavorite = off)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LibraryUiState())

    fun setText(text: String) = query.update { it.copy(text = text) }

    fun addImport(text: String) = viewModelScope.launch { intake.add(text) }

    /** A picked PDF, copied into app storage before the picker's permission ends (IMP-8). */
    fun addPdf(name: String?, open: () -> java.io.InputStream?) = viewModelScope.launch { intake.addPdf(name, open) }

    fun setFilters(filters: LibraryFilters) = query.update { it.copy(filters = filters) }

    fun clearSearchAndFilters() = query.update { LibraryQuery(sort = it.sort) }

    fun setSort(sort: LibrarySort) = query.update { it.copy(sort = sort) }

    /** "Group by" (LIB-12): kept while the app is open, like the sort and the layout. */
    fun setGrouping(value: LibraryGrouping) {
        savedState[KEY_GROUPING] = value
    }

    fun toggleLayout() {
        savedState[KEY_LAYOUT] = if (layout.value == LibraryLayout.LIST) LibraryLayout.GRID else LibraryLayout.LIST
    }

    fun toggleSelected(id: String) {
        val now = selected.value
        savedState[KEY_SELECTION] = ArrayList(if (id in now) now - id else now + id)
    }

    fun clearSelection() {
        savedState[KEY_SELECTION] = ArrayList<String>()
    }

    fun delete(id: String) = undo.delete(listOf(id))

    /** One Undo brings all of them back. */
    fun deleteSelected() {
        val ids = state.value.selection.toList()
        clearSelection()
        undo.delete(ids)
    }

    /** ★ in the selection bar: all favorites, or out of the favorites with Undo when they all were (planning/DESIGN.md §1). */
    fun favoriteSelected() = viewModelScope.launch {
        val current = state.value
        val picked = current.recipes.filter { it.id in current.selection }
        clearSelection()
        if (current.allSelectedFavorites) {
            undo.unfavorite(picked)
        } else {
            picked.filterNot { it.isFavorite }.forEach { recipes.setFavorite(it.id, true) }
        }
    }

    /** "Add to shopping list" in the selection bar (SHOP-1): each recipe at its saved servings, then [onDone] with how many had lines. */
    fun addSelectedToShopping(onDone: (Int) -> Unit) {
        val ids = state.value.selection.toList()
        clearSelection()
        viewModelScope.launch { onDone(shopping.addRecipes(ids)) }
    }

    private companion object {
        const val KEY_LAYOUT = "layout"
        const val KEY_GROUPING = "grouping"
        const val KEY_SELECTION = "selection"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
