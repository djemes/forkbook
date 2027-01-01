package app.forkbook.core.domain

import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Rating
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecipeRulesTest {

    @Test fun totalIsPrepPlusCookUnlessSetByHand() {
        assertThat(RecipeRules.totalMinutes(10, 25, null, totalIsManual = false)).isEqualTo(35)
        assertThat(RecipeRules.totalMinutes(null, 25, 99, totalIsManual = false)).isEqualTo(25)
        assertThat(RecipeRules.totalMinutes(null, null, 99, totalIsManual = false)).isNull()
        assertThat(RecipeRules.totalMinutes(10, 25, 120, totalIsManual = true)).isEqualTo(120)
        assertThat(RecipeRules.totalMinutes(10, 25, null, totalIsManual = true)).isNull()
    }

    @Test fun saveTrimsTextDropsBlankLinesAndStampsTimes() {
        val recipe = Recipe(
            id = "r",
            title = "  Soup ",
            notes = "   ",
            prepMin = 5,
            cookMin = 20,
            ingredients = listOf(Ingredient("i1", " 1 onion "), Ingredient("i2", "  ")),
            steps = listOf(Step("s1", "Chop.", sectionLabel = " "), Step("s2", "")),
        )
        val saved = RecipeRules.normalizedForSave(recipe, now = 1_000)

        assertThat(saved.title).isEqualTo("Soup")
        assertThat(saved.notes).isNull()
        assertThat(saved.totalMin).isEqualTo(25)
        assertThat(saved.ingredients.map { it.originalText }).containsExactly("1 onion")
        assertThat(saved.steps.single().sectionLabel).isNull()
        assertThat(saved.createdAt).isEqualTo(1_000)
        assertThat(saved.updatedAt).isEqualTo(1_000)

        val edited = RecipeRules.normalizedForSave(saved, now = 2_000)
        assertThat(edited.createdAt).isEqualTo(1_000)
        assertThat(edited.updatedAt).isEqualTo(2_000)
    }

    @Test fun problemsBlockSaving() {
        assertThat(RecipeRules.problems(Recipe(id = "r", title = "Soup"))).isEmpty()
        assertThat(RecipeRules.problems(Recipe(id = "r", title = " ", servings = 0.0, prepMin = -1)))
            .containsExactly(SaveProblem.MISSING_TITLE, SaveProblem.INVALID_SERVINGS, SaveProblem.NEGATIVE_TIME)
        assertThat(RecipeRules.problems(Recipe(id = "r", title = "Soup", servings = Double.NaN)))
            .containsExactly(SaveProblem.INVALID_SERVINGS)
    }

    @Test fun duplicateGetsNewIdsAndLinksToTheOriginal() {
        var n = 0
        val original = Recipe(
            id = "orig",
            title = "Lasagna",
            origin = Origin.IMPORTED_WEB,
            isFavorite = true,
            timesCooked = 4,
            rating = Rating.LOVED,
            lastCookedAt = 50,
            createdAt = 10,
            ingredients = listOf(Ingredient("i1", "pasta")),
            steps = listOf(Step("s1", "Bake.")),
        )
        val copy = RecipeRules.duplicate(original, newId = { "id${n++}" }, copyTitle = { "$it (copy)" }, now = 99)

        assertThat(copy.id).isEqualTo("id0")
        assertThat(copy.title).isEqualTo("Lasagna (copy)")
        assertThat(copy.origin).isEqualTo(Origin.IMPORTED_WEB)
        assertThat(copy.parentRecipeId).isEqualTo("orig")
        assertThat(copy.isFavorite).isFalse()
        assertThat(copy.timesCooked).isEqualTo(0)
        assertThat(copy.rating).isNull()
        assertThat(copy.lastCookedAt).isNull()
        assertThat(copy.createdAt).isEqualTo(99)
        assertThat(copy.ingredients.single().id).isEqualTo("id1")
        assertThat(copy.steps.single().id).isEqualTo("id2")
    }

    @Test fun duplicateOfAnAdaptationKeepsWhatItWasAdaptedFrom() {
        val adapted = Recipe(id = "a", title = "Light lasagna", origin = Origin.AI_ADAPTED, parentRecipeId = "orig")
        val copy = RecipeRules.duplicate(adapted, newId = { "new" }, copyTitle = { it }, now = 1)
        assertThat(copy.parentRecipeId).isEqualTo("orig")
    }

    private val mine = Recipe(
        id = "r1",
        title = "Soup",
        notes = "Less salt next time",
        parentRecipeId = "r0",
        isFavorite = true,
        preferredServings = 2.0,
        lastCookedAt = 500,
        timesCooked = 3,
        rating = Rating.LOVED,
        createdAt = 100,
        updatedAt = 200,
        ingredients = listOf(Ingredient("i1", "1 onion")),
        steps = listOf(Step("s1", "Chop.")),
        tags = listOf(Tag("t1", "soups")),
    )

    @Test fun aSharedRecipeLeavesThisPhonesHistoryBehind() {
        val shared = RecipeRules.forSharing(mine, includeNotes = false)
        assertThat(shared.notes).isNull()
        assertThat(shared.isFavorite).isFalse()
        assertThat(shared.preferredServings).isNull()
        assertThat(shared.lastCookedAt).isNull()
        assertThat(shared.timesCooked).isEqualTo(0)
        assertThat(shared.rating).isNull()
        assertThat(shared.parentRecipeId).isNull()
        assertThat(shared.ingredients).isEqualTo(mine.ingredients)
        assertThat(RecipeRules.forSharing(mine, includeNotes = true).notes).isEqualTo("Less salt next time")
    }

    @Test fun aReceivedRecipeGetsNewIdsAndAFreshHistory() {
        var n = 0
        val got = RecipeRules.received(RecipeRules.forSharing(mine, includeNotes = true), { "n${++n}" }, now = 9_000)
        assertThat(got.id).isEqualTo("n1")
        assertThat(got.ingredients.map { it.id }).containsExactly("n2")
        assertThat(got.steps.map { it.id }).containsExactly("n3")
        assertThat(got.tags.map { it.id }).containsExactly("n4")
        assertThat(got.tags.single().name).isEqualTo("soups")
        assertThat(got.createdAt).isEqualTo(9_000)
        assertThat(got.updatedAt).isEqualTo(9_000)
        assertThat(got.notes).isEqualTo("Less salt next time")
        // Their own recipe is shared with you; one they imported keeps where it's from.
        assertThat(got.origin).isEqualTo(Origin.SHARED)
        assertThat(got.source.platform).isEqualTo(SourcePlatform.FILE)
        val book = mine.copy(origin = Origin.IMPORTED_COOKBOOK, personalOnly = true, source = RecipeSource(SourcePlatform.PDF, cookbookTitle = "Plenty"))
        val gotBook = RecipeRules.received(book, { "x" }, now = 1)
        assertThat(gotBook.origin).isEqualTo(Origin.IMPORTED_COOKBOOK)
        assertThat(gotBook.personalOnly).isTrue()
        assertThat(gotBook.source.cookbookTitle).isEqualTo("Plenty")
        assertThat(RecipeRules.received(mine.copy(origin = Origin.AI_GENERATED), { "x" }, now = 1).origin).isEqualTo(Origin.AI_GENERATED)
    }
}
