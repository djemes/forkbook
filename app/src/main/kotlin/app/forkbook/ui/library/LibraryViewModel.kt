package app.forkbook.ui.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.recipe.GroupChoices
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.settings.LibraryView
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.shopping.ShoppingRepository
import app.forkbook.core.domain.Pins
import app.forkbook.core.domain.ask.AskResults
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryLayout
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.Tag
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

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
    /** Recipes just unpinned from the selection bar, while their Undo is offered (LIB-13). */
    val pendingUnpin: List<RecipeSummary> = emptyList(),
    /** Reorder on the Pinned heading is open (LIB-13). */
    val reordering: Boolean = false,
    /** While reordering: the pinned recipes' ids in the order being dragged, ahead of the database. */
    val pinDraft: List<String>? = null,
) {
    /** Pinned first, then the rest; nothing pinned while the Ask bar holds something (LIB-13). */
    val split: Pins.Split = Pins.split(recipes, searching = ask != null).let { s ->
        val draft = pinDraft ?: return@let s
        s.copy(pinned = s.pinned.sortedBy { r -> draft.indexOf(r.id).takeIf { it >= 0 } ?: Int.MAX_VALUE })
    }

    val isNarrowed: Boolean get() = query.text.isNotBlank() || query.filters.activeCount > 0
    val isSelecting: Boolean get() = selection.isNotEmpty()

    /** ★ in the selection bar takes them out when every one is already a favorite. */
    val allSelectedFavorites: Boolean get() = isSelecting && recipes.filter { it.id in selection }.all { it.isFavorite }

    /** The pin in the selection bar unpins when every one is already pinned. */
    val allSelectedPinned: Boolean get() = isSelecting && recipes.filter { it.id in selection }.all { it.isPinned }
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
    private val settings: SettingsRepository,
    private val shopping: ShoppingRepository,
) : ViewModel() {

    private val query = MutableStateFlow(LibraryQuery())
    val undo = LibraryUndo(recipes, viewModelScope)
    private val selected = savedState.getStateFlow(KEY_SELECTION, ArrayList<String>())
    /** Layout, sort and Group by are kept in settings (8.14): they survive a restart and travel in backups. Filters don't. */
    private val view = settings.settings.map { it.library }.distinctUntilChanged()
    private val reordering = savedState.getStateFlow(KEY_REORDERING, false)
    private val pinDraft = MutableStateFlow<List<String>?>(null)
    private var pinSave: Job? = null

    private val words = settings.settings.map { it.mealTargets }.distinctUntilChanged()
    private val asked = combine(query, words, view) { q, w, v -> q.copy(words = w, sort = v.sort, grouping = v.grouping) }
    private val results = asked.flatMapLatest { library.observeResults(it) }
    private val choices = combine(library.observeGroupChoices(), library.observeTags()) { groups, tags -> groups to tags }

    private val page = combine(asked, results, choices, view, undo.deleted) { q, found, (groups, tags), v, undo ->
        LibraryUiState(
            q,
            found.recipes,
            loaded = true,
            layout = v.layout,
            groupChoices = groups,
            tags = tags,
            groups = found.groups,
            pendingUndo = undo,
            ask = found.ask,
        )
    }

    private val pins = combine(undo.unpinned, reordering, pinDraft) { off, on, draft -> Triple(off, on, draft) }

    val state: StateFlow<LibraryUiState> = combine(page, imports.jobs, selected, undo.unfavorited, pins) { state, jobs, picked, off, (unpinned, on, draft) ->
        val shown = state.recipes.mapTo(HashSet()) { it.id }
        state.copy(
            importCount = jobs.size,
            selection = picked.filterTo(LinkedHashSet()) { it in shown },
            pendingUnfavorite = off,
            pendingUnpin = unpinned.recipes,
            reordering = on && state.ask == null,
            pinDraft = draft.takeIf { on },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LibraryUiState())

    fun setText(text: String) {
        query.update { it.copy(text = text) }
        // A search shows best matches, not the pinned order: Reorder closes.
        if (text.isNotBlank() && reordering.value) toggleReorder()
    }

    /** A picked PDF, copied into app storage before the picker's permission ends (IMP-8). */
    fun addPdf(name: String?, open: () -> java.io.InputStream?) = viewModelScope.launch { intake.addPdf(name, open) }

    fun setFilters(filters: LibraryFilters) = query.update { it.copy(filters = filters) }

    fun clearSearchAndFilters() = query.update { LibraryQuery() }

    fun setSort(sort: LibrarySort) = updateView { it.copy(sort = sort) }

    /** "Group by" (LIB-12). */
    fun setGrouping(value: LibraryGrouping) = updateView { it.copy(grouping = value) }

    fun toggleLayout() = updateView { it.copy(layout = if (it.layout == LibraryLayout.LIST) LibraryLayout.GRID else LibraryLayout.LIST) }

    private fun updateView(change: (LibraryView) -> LibraryView) = viewModelScope.launch {
        settings.update { it.copy(library = change(it.library)) }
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

    /** The pin in the selection bar (LIB-13): pins them all above the pinned ones, or unpins with Undo when they all were. */
    fun pinSelected() = viewModelScope.launch {
        val current = state.value
        val picked = current.recipes.filter { it.id in current.selection }
        clearSelection()
        if (current.allSelectedPinned) undo.unpin(picked) else recipes.pin(picked.filterNot { it.isPinned }.map { it.id })
    }

    /** Reorder on the Pinned heading, and Done (LIB-13). The order is saved as it changes, so leaving loses nothing. */
    fun toggleReorder() {
        if (reordering.value) {
            savedState[KEY_REORDERING] = false
            pinDraft.value = null
        } else {
            clearSelection()
            pinDraft.value = state.value.split.pinned.map { it.id }
            savedState[KEY_REORDERING] = true
        }
    }

    /** A drag over another pinned recipe. Anything else isn't a place a pinned recipe can go. */
    fun movePin(from: String, to: String) {
        val ids = pinDraft.value ?: state.value.split.pinned.map { it.id }
        val a = ids.indexOf(from)
        val b = ids.indexOf(to)
        if (a < 0 || b < 0) return
        savePins(Pins.moved(ids, a, b))
    }

    /** TalkBack's Move up and Move down. */
    fun movePinBy(id: String, delta: Int) {
        val ids = pinDraft.value ?: state.value.split.pinned.map { it.id }
        val a = ids.indexOf(id)
        if (a < 0) return
        savePins(Pins.moved(ids, a, a + delta))
    }

    /** One save after another, never cancelled halfway through its transaction; the last one holds the final order. */
    private fun savePins(ids: List<String>) {
        pinDraft.value = ids
        val before = pinSave
        pinSave = viewModelScope.launch {
            before?.join()
            recipes.reorderPins(ids)
        }
    }

    /** Which of [ids] already have items on the shopping list: adding them again asks first (Phase 8.17). */
    suspend fun onShoppingList(ids: List<String>): List<String> = ids.filter { shopping.isOnList(it) }

    /**
     * "Add to shopping list" in the selection bar (SHOP-1): each recipe at its saved servings, without the pantry
     * staples set to Hide, then [onDone] with how many had lines.
     */
    fun addToShopping(ids: List<String>, onDone: (Int) -> Unit) {
        viewModelScope.launch { onDone(shopping.addRecipes(ids, settings.settings.first().pantry.hidden)) }
    }

    private companion object {
        const val KEY_SELECTION = "selection"
        const val KEY_REORDERING = "reorderingPins"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
