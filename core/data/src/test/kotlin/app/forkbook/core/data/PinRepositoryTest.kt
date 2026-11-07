package app.forkbook.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.Pins
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** "Pin to top" (LIB-13) in the database: order, Undo, filters, edits, copies. */
@RunWith(AndroidJUnit4::class)
class PinRepositoryTest {
    private val t = TestDb()
    private val repo = t.repository

    @After fun close() = t.close()

    private suspend fun add(id: String, title: String, favorite: Boolean = false) =
        repo.save(Recipe(id = id, title = title, isFavorite = favorite, steps = listOf(Step("$id-s", "Cook."))))

    /** The Library as it shows with nothing in the Ask bar: Pinned, then the rest. */
    private suspend fun shown(query: LibraryQuery = LibraryQuery()): Pair<List<String>, List<String>> {
        val split = Pins.split(t.library.results(query).recipes, searching = query.text.isNotBlank())
        return split.pinned.map { it.title } to split.others.map { it.title }
    }

    private suspend fun seed() {
        t.now = 1_000
        add("a", "Apple pie")
        t.now = 2_000
        add("b", "Bean chili", favorite = true)
        t.now = 3_000
        add("c", "Carrot soup")
        t.now = 4_000
        add("d", "Dal")
    }

    @Test fun newPinsGoOnTopAndTheRestKeepTheSort() = runTest {
        seed()
        repo.pin(listOf("a"))
        repo.pin(listOf("c"))
        assertThat(shown()).isEqualTo(listOf("Carrot soup", "Apple pie") to listOf("Dal", "Bean chili"))
    }

    @Test fun reorderIsSavedAndFiltersHideAPinnedRecipeLikeAnyOther() = runTest {
        seed()
        repo.pin(listOf("a", "b", "c"))
        repo.reorderPins(listOf("c", "a", "b"))
        assertThat(shown().first).containsExactly("Carrot soup", "Apple pie", "Bean chili").inOrder()

        // Favorites shows only the bean chili, still under Pinned; the other pins are hidden.
        val favorites = LibraryQuery(filters = LibraryFilters(favoritesOnly = true))
        assertThat(shown(favorites)).isEqualTo(listOf("Bean chili") to emptyList<String>())

        // Dal goes on top. Reordering only what a filter shows (Apple pie above Dal) leaves the hidden pins in place.
        repo.pin(listOf("d"))
        assertThat(shown().first).containsExactly("Dal", "Carrot soup", "Apple pie", "Bean chili").inOrder()
        repo.reorderPins(listOf("a", "d"))
        assertThat(shown().first).containsExactly("Apple pie", "Carrot soup", "Dal", "Bean chili").inOrder()
    }

    @Test fun searchIgnoresPins() = runTest {
        seed()
        repo.pin(listOf("d"))
        val (pinned, others) = shown(LibraryQuery(text = "soup"))
        assertThat(pinned).isEmpty()
        assertThat(others).containsExactly("Carrot soup")
    }

    @Test fun groupingKeepsPinnedOutOfTheGroups() = runTest {
        seed()
        repo.pin(listOf("c"))
        val results = t.library.results(LibraryQuery(grouping = LibraryGrouping.TYPE))
        val split = Pins.split(results.recipes, searching = false)
        assertThat(split.pinned.map { it.id }).containsExactly("c")
        assertThat(split.others.map { it.id }).containsExactly("a", "b", "d")
        assertThat(results.groups.keys).containsAtLeast("a", "b", "c", "d")
    }

    @Test fun unpinGivesBackWhereEachWasForUndo() = runTest {
        seed()
        repo.pin(listOf("a", "b", "c"))
        val was = repo.unpin(listOf("b", "d"))
        assertThat(was.keys).containsExactly("b")
        assertThat(shown().first).containsExactly("Apple pie", "Carrot soup").inOrder()
        repo.restorePins(was)
        assertThat(shown().first).containsExactly("Apple pie", "Bean chili", "Carrot soup").inOrder()
    }

    @Test fun editingKeepsThePinAndACopyStartsUnpinned() = runTest {
        seed()
        val before = repo.get("a")!!
        repo.pin(listOf("a"))
        // A page opened before the pin saves its edit: the pin stays.
        repo.save(before.copy(title = "Apple tart"))
        assertThat(repo.get("a")!!.pinOrder).isNotNull()
        assertThat(repo.get("a")!!.updatedAt).isEqualTo(t.now)

        val copy = repo.duplicate("a") { "$it (copy)" }!!
        assertThat(repo.get(copy)!!.pinOrder).isNull()
    }

    @Test fun deleteThenUndoKeepsThePin() = runTest {
        seed()
        repo.pin(listOf("b"))
        val snapshot = repo.delete("b")!!
        repo.restore(snapshot)
        assertThat(shown().first).containsExactly("Bean chili")
    }

    @Test fun pinningIsNotAnEdit() = runTest {
        seed()
        t.now = 9_000
        repo.pin(listOf("a"))
        assertThat(repo.get("a")!!.updatedAt).isEqualTo(1_000)
    }
}
