package app.forkbook.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.db.TasteSignalEntity
import app.forkbook.core.data.recipe.CookingRecord
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Rating
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.core.model.TasteSignalKind
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** Ratings (LIB-9) and a recipe's versions (LIB-17) in the database. */
@RunWith(AndroidJUnit4::class)
class RatingsAndVersionsTest {
    private val t = TestDb()
    private val repo = t.repository
    private val record = CookingRecord(t.db) { t.now }

    @After fun close() = t.close()

    private suspend fun add(id: String, parent: String? = null, origin: Origin = Origin.MANUAL) =
        repo.save(Recipe(id = id, title = "Recipe $id", origin = origin, parentRecipeId = parent, steps = listOf(Step("$id-s", "Cook."))))

    private suspend fun signals() = t.db.backupDao().tasteSignals()

    @Test fun aRatingIsNotAnEditAndAnOpenPageCantUndoIt() = runTest {
        val opened = add("a")
        t.now = 2_000
        record.setRating("a", Rating.LOVED)
        assertThat(repo.get("a")!!.rating).isEqualTo(Rating.LOVED)
        assertThat(repo.get("a")!!.updatedAt).isEqualTo(opened.updatedAt)
        // Saved from an editor opened before the rating.
        repo.save(opened.copy(title = "Edited"))
        assertThat(repo.get("a")!!.rating).isEqualTo(Rating.LOVED)
    }

    @Test fun oneSignalPerRatingHoweverOftenItChanges() = runTest {
        add("a")
        record.setRating("a", Rating.LOVED)
        t.now = 3_000
        record.setRating("a", Rating.NOT_AGAIN)
        assertThat(signals()).containsExactly(TasteSignalEntity("rated:a", "a", "Recipe a", TasteSignalKind.RATED, "NOT_AGAIN", null, 3_000))
        t.now = 4_000
        record.setRating("a", null)
        assertThat(signals().single().value).isNull()
        // The same again changes nothing, its time included.
        t.now = 5_000
        record.setRating("a", null)
        assertThat(signals().single().at).isEqualTo(4_000)
        record.setRating("gone", Rating.LOVED)
        assertThat(signals()).hasSize(1)
    }

    @Test fun eachCookingIsASignalThatOutlivesTheRecipe() = runTest {
        add("a")
        record.markCooked("a", null)
        t.now = 9_000
        record.markCooked("a", "Good")
        repo.delete("a")
        assertThat(signals().map { it.kind to it.at }).containsExactly(TasteSignalKind.COOKED to 1_000L, TasteSignalKind.COOKED to 9_000L)
        assertThat(signals().map { it.recipeTitle }.distinct()).containsExactly("Recipe a")
    }

    @Test fun theFilterTakesAnyOfTheRatingsPicked() = runTest {
        listOf("a", "b", "c", "d").forEach { add(it) }
        record.setRating("a", Rating.LOVED)
        record.setRating("b", Rating.LIKED)
        record.setRating("c", Rating.NOT_AGAIN)
        suspend fun shown(vararg ratings: Rating) = t.library.library(LibraryQuery(filters = LibraryFilters(ratings = ratings.toSet()))).map { it.id }
        assertThat(shown(Rating.LOVED, Rating.LIKED)).containsExactly("a", "b")
        assertThat(shown(Rating.NOT_AGAIN)).containsExactly("c")
        assertThat(shown()).hasSize(4)
        assertThat(LibraryFilters(ratings = setOf(Rating.LOVED, Rating.LIKED)).activeCount).isEqualTo(1)
    }

    @Test fun aCopyStartsUnrated() = runTest {
        add("a")
        record.setRating("a", Rating.LOVED)
        val copy = repo.duplicate("a") { "$it (copy)" }!!
        assertThat(repo.get(copy)!!.rating).isNull()
    }

    @Test fun versionsAreTheOriginalFirstThenItsOthers() = runTest {
        suspend fun versions(id: String) = repo.observeVersions(repo.get(id)!!).first().map { it.id }
        t.now = 3_000
        add("original")
        t.now = 1_000
        add("lighter", parent = "original", origin = Origin.AI_ADAPTED)
        t.now = 2_000
        add("copy", parent = "original")
        add("unrelated")
        assertThat(versions("original")).containsExactly("lighter", "copy").inOrder()
        assertThat(versions("lighter")).containsExactly("original", "copy").inOrder()
        assertThat(versions("unrelated")).isEmpty()
        // With the original gone, its versions still know each other.
        repo.delete("original")
        assertThat(versions("lighter")).containsExactly("copy")
    }
}
