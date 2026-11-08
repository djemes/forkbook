package app.forkbook.ui.library

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import app.forkbook.NoAi
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.imports.CookbookFiles
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.recipe.RecipeGroupsRepository
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.settings.LibraryView
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryLayout
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.TypeGroup
import app.forkbook.testing.TestRepositories
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class LibraryViewModelTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var recipes: RecipeRepository
    private lateinit var repos: TestRepositories
    private lateinit var viewModel: LibraryViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
        repos = TestRepositories(context, db)
        recipes = repos.recipes
        viewModel = newViewModel()
    }

    /** A Library as the app makes it when it starts: a new ViewModel over the same database and settings. */
    private fun newViewModel(): LibraryViewModel {
        val notifications = ImportNotifications(context, Notifier(context), repos.settings)
        val imports = ImportRepository(db, {}, { true }, notifications, NoAi, CookbookFiles(context)) { 1_000L }
        val intake = ImportIntake(db, {}, { true }, NoAi, CookbookFiles(context)) { 1_000L }
        return LibraryViewModel(LibraryRepository(db, RecipeGroupsRepository(db)), recipes, imports, intake, SavedStateHandle(), repos.settings, repos.shopping)
    }

    @After fun tearDown() {
        // Work the ViewModel started (a save of the pinned order, an Undo) may still be finishing on Room's thread and
        // would then touch Dispatchers.Main while the next test sets it ("used concurrently with setting it", once on CI).
        runBlocking { viewModel.viewModelScope.coroutineContext.job.cancelAndJoin() }
        db.close()
        Dispatchers.resetMain()
    }

    /** States arrive as the database and the ViewModel each update, in either order: wait for the one wanted. */
    private suspend fun ReceiveTurbine<LibraryUiState>.awaitState(predicate: (LibraryUiState) -> Boolean): LibraryUiState {
        while (true) {
            val state = awaitItem()
            if (state.loaded && predicate(state)) return state
        }
    }

    private suspend fun ReceiveTurbine<LibraryUiState>.awaitTitles(vararg titles: String) =
        awaitState { state -> state.recipes.map { it.title } == titles.toList() }

    @Test fun deleteOffersUndoAndUndoBringsTheRecipeBack() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie"))
        viewModel.state.test {
            awaitTitles("Apple pie")

            viewModel.delete("a")
            val deleted = awaitState { it.pendingUndo.isNotEmpty() && it.recipes.isEmpty() }
            assertThat(deleted.pendingUndo.single().title).isEqualTo("Apple pie")

            viewModel.undo.undoDelete()
            awaitState { it.pendingUndo.isEmpty() && it.recipes.map { r -> r.title } == listOf("Apple pie") }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun undoExpiringMakesTheDeleteFinal() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie"))
        viewModel.state.test {
            awaitTitles("Apple pie")
            viewModel.delete("a")
            awaitState { it.pendingUndo.isNotEmpty() }
            viewModel.undo.undoExpired()
            while (awaitItem().pendingUndo.isNotEmpty()) Unit
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(recipes.get("a")).isNull()
    }

    @Test fun aSelectionGrowsShrinksAndClears() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie"))
        recipes.save(Recipe(id = "b", title = "Banana bread"))
        viewModel.state.test {
            awaitTitles("Apple pie", "Banana bread")
            viewModel.toggleSelected("a")
            viewModel.toggleSelected("b")
            awaitState { it.selection == setOf("a", "b") }
            viewModel.toggleSelected("a")
            awaitState { it.selection == setOf("b") }
            viewModel.clearSelection()
            awaitState { !it.isSelecting }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun aSelectedRecipeTheSearchHidesLeavesTheSelection() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie"))
        recipes.save(Recipe(id = "b", title = "Banana bread"))
        viewModel.state.test {
            awaitTitles("Apple pie", "Banana bread")
            viewModel.toggleSelected("a")
            viewModel.toggleSelected("b")
            viewModel.setText("banana")
            awaitState { it.selection == setOf("b") }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun deletingTheSelectionOffersOneUndoForAllOfIt() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie"))
        recipes.save(Recipe(id = "b", title = "Banana bread"))
        recipes.save(Recipe(id = "c", title = "Carrot cake"))
        viewModel.state.test {
            awaitTitles("Apple pie", "Banana bread", "Carrot cake")
            viewModel.toggleSelected("a")
            viewModel.toggleSelected("c")
            awaitState { it.selection.size == 2 }
            viewModel.deleteSelected()
            val deleted = awaitState { it.pendingUndo.size == 2 && it.recipes.size == 1 }
            assertThat(deleted.isSelecting).isFalse()
            viewModel.undo.undoDelete()
            awaitTitles("Apple pie", "Banana bread", "Carrot cake")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun theStarFavoritesTheSelectionWhenAnyIsntOne() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie", isFavorite = true))
        recipes.save(Recipe(id = "b", title = "Banana bread"))
        viewModel.state.test {
            awaitTitles("Apple pie", "Banana bread")
            viewModel.toggleSelected("a")
            viewModel.toggleSelected("b")
            val selected = awaitState { it.selection.size == 2 }
            assertThat(selected.allSelectedFavorites).isFalse()
            viewModel.favoriteSelected()
            val done = awaitState { it.recipes.all { r -> r.isFavorite } && !it.isSelecting }
            assertThat(done.pendingUnfavorite).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun theStarTakesThemOutWhenAllAreFavoritesWithUndo() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie", isFavorite = true))
        recipes.save(Recipe(id = "b", title = "Banana bread", isFavorite = true))
        viewModel.state.test {
            awaitTitles("Apple pie", "Banana bread")
            viewModel.toggleSelected("a")
            viewModel.toggleSelected("b")
            assertThat(awaitState { it.selection.size == 2 }.allSelectedFavorites).isTrue()
            viewModel.favoriteSelected()
            awaitState { it.recipes.none { r -> r.isFavorite } && it.pendingUnfavorite.size == 2 }
            viewModel.undo.undoUnfavorite()
            awaitState { it.recipes.all { r -> r.isFavorite } && it.pendingUnfavorite.isEmpty() }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun thePinPinsTheSelectionOnTopAndUnpinsWithUndo() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie"))
        recipes.save(Recipe(id = "b", title = "Banana bread"))
        recipes.save(Recipe(id = "c", title = "Carrot cake"))
        viewModel.state.test {
            awaitState { it.recipes.size == 3 }
            viewModel.toggleSelected("b")
            assertThat(awaitState { it.selection.size == 1 }.allSelectedPinned).isFalse()
            viewModel.pinSelected()
            assertThat(awaitState { it.split.pinned.isNotEmpty() && !it.isSelecting }.split.pinned.map { it.id }).containsExactly("b")

            // Search ignores pins: best match only.
            viewModel.setText("bread")
            assertThat(awaitState { it.ask != null }.split.pinned).isEmpty()
            viewModel.setText("")

            viewModel.toggleSelected("b")
            assertThat(awaitState { it.selection.size == 1 && it.ask == null }.allSelectedPinned).isTrue()
            viewModel.pinSelected()
            awaitState { it.split.pinned.isEmpty() && it.pendingUnpin.size == 1 }
            viewModel.undo.undoUnpin()
            awaitState { it.split.pinned.size == 1 && it.pendingUnpin.isEmpty() }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun reorderSavesTheOrderAsItChanges() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie"))
        recipes.save(Recipe(id = "b", title = "Banana bread"))
        recipes.save(Recipe(id = "c", title = "Carrot cake"))
        recipes.pin(listOf("a", "b", "c"))
        viewModel.state.test {
            awaitState { it.split.pinned.size == 3 }
            viewModel.toggleReorder()
            awaitState { it.reordering }
            viewModel.movePin("c", "a")
            viewModel.movePinBy("b", 1)
            assertThat(awaitState { it.split.pinned.map { r -> r.id } == listOf("c", "a", "b") }.reordering).isTrue()
            viewModel.toggleReorder()
            awaitState { !it.reordering && it.split.pinned.map { r -> r.id } == listOf("c", "a", "b") }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(recipes.unpin(listOf("a", "b", "c")).entries.sortedBy { it.value }.map { it.key }).containsExactly("c", "a", "b").inOrder()
    }

    @Test fun searchAndFiltersNarrowAndClearBringsEverythingBack() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie", isFavorite = true))
        recipes.save(Recipe(id = "b", title = "Banana bread"))
        viewModel.state.test {
            // Same creation time from the fixed clock, so the order falls back to the ID.
            awaitTitles("Apple pie", "Banana bread")

            viewModel.setText("banana")
            assertThat(awaitTitles("Banana bread").isNarrowed).isTrue()

            viewModel.setText("")
            viewModel.setFilters(LibraryFilters(favoritesOnly = true))
            awaitTitles("Apple pie")

            viewModel.clearSearchAndFilters()
            assertThat(awaitTitles("Apple pie", "Banana bread").isNarrowed).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun layoutToggles() = runTest {
        viewModel.state.test {
            assertThat(awaitItem().layout).isEqualTo(LibraryLayout.LIST)
            viewModel.toggleLayout()
            while (awaitItem().layout != LibraryLayout.GRID) Unit
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** 8.14: list or grid, sort and Group by come back after a restart; filters and the Ask bar start empty. */
    @Test fun viewOptionsStickAcrossARestartAndFiltersDont() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie", isFavorite = true))
        recipes.save(Recipe(id = "b", title = "Banana bread"))
        viewModel.state.test {
            awaitState { it.recipes.size == 2 }
            viewModel.toggleLayout()
            viewModel.setSort(LibrarySort.TITLE)
            viewModel.setGrouping(LibraryGrouping.TYPE)
            viewModel.setFilters(LibraryFilters(favoritesOnly = true))
            awaitState { it.layout == LibraryLayout.GRID && it.query.sort == LibrarySort.TITLE && it.query.grouping == LibraryGrouping.TYPE && it.recipes.size == 1 }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(repos.settings.settings.first().library).isEqualTo(LibraryView(LibraryLayout.GRID, LibrarySort.TITLE, LibraryGrouping.TYPE))

        val restarted = newViewModel()
        restarted.state.test {
            val state = awaitState { it.recipes.size == 2 }
            assertThat(state.layout).isEqualTo(LibraryLayout.GRID)
            assertThat(state.query.sort).isEqualTo(LibrarySort.TITLE)
            assertThat(state.query.grouping).isEqualTo(LibraryGrouping.TYPE)
            assertThat(state.query.filters).isEqualTo(LibraryFilters())
            assertThat(state.query.text).isEmpty()
            // Clear takes off filters and the search, never the view.
            restarted.setFilters(LibraryFilters(favoritesOnly = true))
            awaitState { it.recipes.size == 1 }
            restarted.clearSearchAndFilters()
            assertThat(awaitState { it.recipes.size == 2 }.query.sort).isEqualTo(LibrarySort.TITLE)
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** Group by (LIB-12): each recipe's groups arrive with the list, and a group filter narrows it. */
    @Test fun groupByAndGroupFilters() = runTest {
        recipes.save(Recipe(id = "l", title = "Lasagna"))
        recipes.save(Recipe(id = "t", title = "Tiramisu"))
        recipes.save(Recipe(id = "s", title = "Miso soup"))
        viewModel.state.test {
            awaitState { it.recipes.size == 3 }
            viewModel.setGrouping(LibraryGrouping.TYPE)
            val grouped = awaitState { it.query.grouping == LibraryGrouping.TYPE && it.groups.size == 3 }
            assertThat(grouped.groups.getValue("t").type).isEqualTo(TypeGroup.DESSERTS)
            assertThat(grouped.groupChoices.cuisines).containsExactly(CuisineGroup.ITALIAN, CuisineGroup.ASIAN)

            viewModel.setFilters(LibraryFilters(cuisine = CuisineGroup.ITALIAN))
            awaitState { state -> state.recipes.map { it.id }.toSet() == setOf("l", "t") }
            viewModel.setFilters(LibraryFilters(cuisine = CuisineGroup.ITALIAN, type = TypeGroup.DESSERTS))
            awaitState { state -> state.recipes.map { it.id } == listOf("t") }
            cancelAndIgnoreRemainingEvents()
        }
    }
}
