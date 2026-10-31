package app.forkbook.core.domain

import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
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
}
