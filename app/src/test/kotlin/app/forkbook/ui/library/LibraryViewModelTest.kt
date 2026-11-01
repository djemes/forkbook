package app.forkbook.ui.library

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.Recipe
import app.forkbook.testing.TestRepositories
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
    private lateinit var viewModel: LibraryViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
        recipes = TestRepositories(context, db).recipes
        val imports = ImportRepository(db, {}, { true }, CoverImageStore(context)) { 1_000L }
        viewModel = LibraryViewModel(LibraryRepository(db), recipes, imports, ImportIntake(db, {}, { true }) { 1_000L }, SavedStateHandle())
    }

    @After fun tearDown() {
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
            val deleted = awaitState { it.pendingUndo != null && it.recipes.isEmpty() }
            assertThat(deleted.pendingUndo?.title).isEqualTo("Apple pie")

            viewModel.undoDelete()
            awaitState { it.pendingUndo == null && it.recipes.map { r -> r.title } == listOf("Apple pie") }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun undoExpiringMakesTheDeleteFinal() = runTest {
        recipes.save(Recipe(id = "a", title = "Apple pie"))
        viewModel.state.test {
            awaitTitles("Apple pie")
            viewModel.delete("a")
            awaitState { it.pendingUndo != null }
            viewModel.undoExpired()
            while (awaitItem().pendingUndo != null) Unit
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(recipes.get("a")).isNull()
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
}
