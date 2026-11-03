package app.forkbook.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TypeGroup
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class RecipeRepositoryTest {
    private val t = TestDb()
    private val repo = t.repository

    @After fun close() = t.close()

    private fun recipe(
        id: String,
        title: String,
        ingredients: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        origin: Origin = Origin.MANUAL,
    ) = Recipe(
        id = id,
        title = title,
        origin = origin,
        ingredients = ingredients.mapIndexed { i, text -> Ingredient("$id-i$i", text) },
        steps = listOf(Step("$id-s0", "Cook.")),
        tags = tags.map { Tag("tag-$it-$id", it) },
    )

    private suspend fun titles(query: LibraryQuery) = t.library.library(query).map { it.title }

    @Test fun savedRecipeReadsBackWithItsRowsInOrder() = runTest {
        val saved = repo.save(
            recipe("r1", "Pizza", listOf("500 g flour", "350 ml water", "salt")).copy(
                prepMin = 20,
                cookMin = 10,
                ingredients = listOf(Ingredient("a", "500 g flour", groupLabel = "Dough"), Ingredient("b", "tomato", groupLabel = "Sauce")),
                steps = listOf(Step("s1", "Knead.", "Dough"), Step("s2", "Bake.")),
            ),
        )
        val read = repo.get("r1")!!

        assertThat(read).isEqualTo(saved)
        assertThat(read.totalMin).isEqualTo(30)
        assertThat(read.ingredients.map { it.groupLabel }).containsExactly("Dough", "Sauce").inOrder()
        assertThat(read.steps.map { it.text }).containsExactly("Knead.", "Bake.").inOrder()
        assertThat(read.createdAt).isEqualTo(1_000)
    }

    @Test fun editingReplacesRowsAndKeepsCreationTime() = runTest {
        repo.save(recipe("r1", "Soup", listOf("onion", "carrot")))
        t.now = 2_000
        repo.save(repo.get("r1")!!.copy(title = "Better soup", ingredients = listOf(Ingredient("new", "leek"))))

        val read = repo.get("r1")!!
        assertThat(read.title).isEqualTo("Better soup")
        assertThat(read.ingredients.map { it.originalText }).containsExactly("leek")
        assertThat(read.createdAt).isEqualTo(1_000)
        assertThat(read.updatedAt).isEqualTo(2_000)
        assertThat(titles(LibraryQuery("carrot"))).isEmpty()
        assertThat(titles(LibraryQuery("leek"))).containsExactly("Better soup")
    }

    @Test fun tagsAreSharedByNameAndRemovedWhenUnused() = runTest {
        repo.save(recipe("r1", "A", tags = listOf("Weeknight")))
        repo.save(recipe("r2", "B", tags = listOf("weeknight", "Spicy")))

        t.library.observeTags().test {
            assertThat(awaitItem().map { it.name }).containsExactly("Spicy", "Weeknight").inOrder()
            cancelAndIgnoreRemainingEvents()
        }
        val weeknight = repo.get("r1")!!.tags.single()
        assertThat(repo.get("r2")!!.tags.map { it.id }).contains(weeknight.id)

        repo.delete("r2")
        assertThat(t.library.observeTagsOnce().map { it.name }).containsExactly("Weeknight")
    }

    @Test fun searchFindsByTitleIngredientTagCuisineAndNotes() = runTest {
        repo.save(recipe("r1", "Weeknight curry", listOf("2 chicken thighs", "1 tbsp garam masala")))
        repo.save(recipe("r2", "Pancakes", listOf("flour", "milk"), tags = listOf("Breakfast")).copy(cuisine = "American", notes = "Kids love these"))

        assertThat(titles(LibraryQuery("chick"))).containsExactly("Weeknight curry")
        assertThat(titles(LibraryQuery("CURRY masala"))).containsExactly("Weeknight curry")
        assertThat(titles(LibraryQuery("breakfast"))).containsExactly("Pancakes")
        assertThat(titles(LibraryQuery("american"))).containsExactly("Pancakes")
        assertThat(titles(LibraryQuery("kids"))).containsExactly("Pancakes")
        assertThat(titles(LibraryQuery("chicken milk"))).isEmpty()
        assertThat(titles(LibraryQuery("\"*OR"))).isEmpty()
        assertThat(titles(LibraryQuery("  "))).hasSize(2)
    }

    @Test fun searchIgnoresAccentsAndCase() = runTest {
        repo.save(recipe("r1", "Crème brûlée", listOf("cream")))
        assertThat(titles(LibraryQuery("creme brulee"))).containsExactly("Crème brûlée")
        assertThat(titles(LibraryQuery("CRÈME"))).containsExactly("Crème brûlée")
    }

    @Test fun filtersNarrowTheList() = runTest {
        repo.save(recipe("quick", "Quick salad", tags = listOf("Summer")).copy(prepMin = 10, cuisine = "greek"))
        repo.save(recipe("slow", "Slow stew", origin = Origin.IMPORTED_WEB).copy(cookMin = 180, cuisine = "Irish"))
        repo.save(recipe("fav", "Favorite toast").copy(prepMin = 5, isFavorite = true, timesCooked = 3, lastCookedAt = 5))
        val summerId = repo.get("quick")!!.tags.single().id

        assertThat(titles(LibraryQuery(filters = LibraryFilters(maxTotalMin = 15)))).containsExactly("Favorite toast", "Quick salad")
        assertThat(titles(LibraryQuery(filters = LibraryFilters(favoritesOnly = true)))).containsExactly("Favorite toast")
        assertThat(titles(LibraryQuery(filters = LibraryFilters(cuisine = CuisineGroup.MEDITERRANEAN)))).containsExactly("Quick salad")
        assertThat(titles(LibraryQuery(filters = LibraryFilters(type = TypeGroup.SALADS)))).containsExactly("Quick salad")
        assertThat(titles(LibraryQuery(filters = LibraryFilters(cuisine = CuisineGroup.MEDITERRANEAN, type = TypeGroup.SOUPS)))).isEmpty()
        assertThat(titles(LibraryQuery(filters = LibraryFilters(tagIds = setOf(summerId))))).containsExactly("Quick salad")
        assertThat(titles(LibraryQuery(filters = LibraryFilters(origins = setOf(Origin.IMPORTED_WEB))))).containsExactly("Slow stew")
        assertThat(titles(LibraryQuery(filters = LibraryFilters(neverCooked = true)))).containsExactly("Quick salad", "Slow stew")
        assertThat(titles(LibraryQuery("stew", LibraryFilters(maxTotalMin = 60)))).isEmpty()
    }

    @Test fun sortsByAddedCookedAndTitle() = runTest {
        repo.save(recipe("b", "banana bread"))
        t.now = 2_000
        repo.save(recipe("a", "Apple pie").copy(lastCookedAt = 10, timesCooked = 1))
        t.now = 3_000
        repo.save(recipe("c", "Carrot cake").copy(lastCookedAt = 20, timesCooked = 1))

        assertThat(titles(LibraryQuery(sort = LibrarySort.RECENTLY_ADDED))).containsExactly("Carrot cake", "Apple pie", "banana bread").inOrder()
        assertThat(titles(LibraryQuery(sort = LibrarySort.RECENTLY_COOKED))).containsExactly("Carrot cake", "Apple pie", "banana bread").inOrder()
        t.library.observeLibrary(LibraryQuery(sort = LibrarySort.TITLE)).test {
            assertThat(awaitItem().map { it.title }).containsExactly("Apple pie", "banana bread", "Carrot cake").inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun draftsStayOutOfTheLibrary() = runTest {
        repo.save(recipe("d", "Draft").copy(isDraft = true))
        assertThat(titles(LibraryQuery())).isEmpty()
    }

    @Test fun duplicateIsAnIndependentCopy() = runTest {
        repo.save(recipe("r1", "Lasagna", listOf("pasta"), tags = listOf("Italian"), origin = Origin.IMPORTED_COOKBOOK).copy(personalOnly = true, isFavorite = true))
        t.now = 5_000
        val copyId = repo.duplicate("r1") { "$it (copy)" }!!

        val copy = repo.get(copyId)!!
        assertThat(copy.title).isEqualTo("Lasagna (copy)")
        assertThat(copy.origin).isEqualTo(Origin.IMPORTED_COOKBOOK)
        assertThat(copy.personalOnly).isTrue()
        assertThat(copy.parentRecipeId).isEqualTo("r1")
        assertThat(copy.isFavorite).isFalse()
        assertThat(copy.tags.map { it.name }).containsExactly("Italian")
        assertThat(copy.ingredients.single().id).isNotEqualTo("r1-i0")

        repo.save(copy.copy(ingredients = listOf(Ingredient("x", "more pasta"))))
        assertThat(repo.get("r1")!!.ingredients.single().originalText).isEqualTo("pasta")
        assertThat(titles(LibraryQuery("lasagna"))).hasSize(2)
    }

    @Test fun deleteThenRestoreBringsBackEverything() = runTest {
        val saved = repo.save(recipe("r1", "Tacos", listOf("tortillas"), tags = listOf("Mexican")))
        val snapshot = repo.delete("r1")!!

        assertThat(repo.get("r1")).isNull()
        assertThat(titles(LibraryQuery("tortillas"))).isEmpty()

        repo.restore(snapshot)
        assertThat(repo.get("r1")).isEqualTo(saved)
        assertThat(titles(LibraryQuery("tortillas"))).containsExactly("Tacos")
    }

    @Test fun coverFileOutlivesTheUndoWindowOnlyWhenRestored() = runTest {
        val path = "covers/test.jpg"
        val file = File(t.context.filesDir, path).apply { parentFile!!.mkdirs(); writeText("jpeg") }
        repo.save(recipe("r1", "With photo").copy(coverImagePath = path))

        val snapshot = repo.delete("r1")!!
        assertThat(file.exists()).isTrue()
        repo.restore(snapshot)
        repo.forget(snapshot)
        assertThat(file.exists()).isTrue()

        repo.forget(repo.delete("r1")!!)
        assertThat(file.exists()).isFalse()
    }

    @Test fun replacingACoverDeletesTheOldFile() = runTest {
        val old = File(t.context.filesDir, "covers/old.jpg").apply { parentFile!!.mkdirs(); writeText("jpeg") }
        repo.save(recipe("r1", "Photo").copy(coverImagePath = "covers/old.jpg"))
        repo.save(repo.get("r1")!!.copy(coverImagePath = null))
        assertThat(old.exists()).isFalse()
    }

    @Test fun observedRecipeFollowsFavoriteChanges() = runTest {
        repo.save(recipe("r1", "Toast"))
        repo.observeRecipe("r1").test {
            assertThat(awaitItem()!!.isFavorite).isFalse()
            repo.setFavorite("r1", true)
            assertThat(awaitItem()!!.isFavorite).isTrue()
            repo.delete("r1")
            assertThat(awaitItem()).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun filtersOfferTheGroupsInUse() = runTest {
        repo.save(recipe("a", "Pad thai"))
        repo.save(recipe("b", "B").copy(cuisine = "thai"))
        repo.save(recipe("c", "Greek salad"))
        t.library.observeGroupChoices().test {
            val choices = awaitItem()
            assertThat(choices.cuisines).containsExactly(CuisineGroup.ASIAN, CuisineGroup.MEDITERRANEAN)
            assertThat(choices.types).containsExactly(TypeGroup.MAINS, TypeGroup.SALADS, TypeGroup.OTHER)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun aCorrectionMovesARecipeAndBumpsItsEditTime() = runTest {
        repo.save(recipe("l", "Lasagna"))
        val before = repo.get("l")!!.updatedAt
        t.now = 5_000
        repo.setGroupCorrection("l", GroupCorrection(cuisine = CuisineGroup.BRAZILIAN))
        val saved = repo.get("l")!!
        assertThat(saved.groupCorrection).isEqualTo(GroupCorrection(cuisine = CuisineGroup.BRAZILIAN))
        assertThat(saved.updatedAt).isGreaterThan(before)
        assertThat(t.library.results(LibraryQuery(grouping = LibraryGrouping.CUISINE)).groups.getValue("l")).isEqualTo(RecipeGroups(CuisineGroup.BRAZILIAN, TypeGroup.MAINS))
        // A duplicate keeps the correction; Automatic clears it.
        val copy = repo.duplicate("l") { "$it (copy)" }!!
        assertThat(repo.get(copy)!!.groupCorrection.cuisine).isEqualTo(CuisineGroup.BRAZILIAN)
        repo.setGroupCorrection("l", GroupCorrection())
        assertThat(repo.get("l")!!.groupCorrection.isAutomatic).isTrue()
        assertThat(t.library.results(LibraryQuery(filters = LibraryFilters(cuisine = CuisineGroup.ITALIAN))).recipes.map { it.id }).containsExactly("l")
    }

    @Test fun anEditedRecipeIsPlacedAgain() = runTest {
        repo.save(recipe("x", "Weeknight dinner"))
        assertThat(t.library.results(LibraryQuery(grouping = LibraryGrouping.TYPE)).groups.getValue("x").type).isEqualTo(TypeGroup.MAINS)
        t.now = 3_000
        repo.save(repo.get("x")!!.copy(title = "Chocolate cake"))
        assertThat(t.library.results(LibraryQuery(grouping = LibraryGrouping.TYPE)).groups.getValue("x").type).isEqualTo(TypeGroup.DESSERTS)
    }

    private suspend fun LibraryRepository.observeTagsOnce(): List<Tag> {
        var result: List<Tag> = emptyList()
        observeTags().test {
            result = awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
        return result
    }
}
