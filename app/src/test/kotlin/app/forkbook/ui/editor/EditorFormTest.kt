package app.forkbook.ui.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.EditorRow
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TagKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class EditorFormTest {
    private var n = 0
    private val newId = { "new${n++}" }
    private val en = Locale.US
    private val ptBr = Locale.forLanguageTag("pt-BR")

    private val recipe = Recipe(
        id = "r",
        title = "Pizza",
        servings = 2.5,
        prepMin = 20,
        cookMin = 10,
        totalMin = 30,
        origin = Origin.IMPORTED_WEB,
        source = RecipeSource(SourcePlatform.WEB, url = "https://example.com/pizza"),
        timesCooked = 3,
        ingredients = listOf(
            Ingredient("i1", "500 g flour", groupLabel = "Dough", quantity = 500.0, unit = "G"),
            Ingredient("i2", "1 can tomatoes", groupLabel = "Sauce"),
        ),
        steps = listOf(Step("s1", "Knead.", "Dough"), Step("s2", "Bake.")),
        tags = listOf(Tag("t1", "Italian"), Tag("c1", "Dinner", TagKind.CATEGORY)),
    )

    @Test fun roundTripKeepsEverythingTheEditorDoesntShow() {
        val form = EditorForm.from(recipe, en, newId)
        val back = form.toRecipe(recipe, en, newId)

        // Tag order carries no meaning: the repository sorts tags by name.
        assertThat(back.copy(tags = emptyList())).isEqualTo(recipe.copy(totalMin = null, tags = emptyList()))
        assertThat(back.tags).containsExactlyElementsIn(recipe.tags)
        assertThat(form.servings).isEqualTo("2.5")
        assertThat(form.total).isEmpty()
        assertThat(form.computedTotal()).isEqualTo(30)
        assertThat(form.tags).isEqualTo("Italian")
    }

    @Test fun editedLineLosesItsParsedFieldsButUnchangedLinesKeepThem() {
        val form = EditorForm.from(recipe, en, newId)
        val tomatoKey = form.ingredients.filterIsInstance<EditorRow.Item<IngredientDraft>>().first { it.value.id == "i2" }.key
        val back = form.setRowText(tomatoKey, "2 cans tomatoes").toRecipe(recipe, en, newId)

        assertThat(back.ingredients[0].quantity).isEqualTo(500.0)
        assertThat(back.ingredients[1]).isEqualTo(Ingredient("i2", "2 cans tomatoes", groupLabel = "Sauce"))
    }

    @Test fun numbersReadInTheUsersLocale() {
        val form = EditorForm.from(recipe, ptBr, newId)
        assertThat(form.servings).isEqualTo("2,5")
        assertThat(form.copy(servings = "1,5").toRecipe(recipe, ptBr, newId).servings).isEqualTo(1.5)
        assertThat(form.copy(servings = "1.5").toRecipe(recipe, ptBr, newId).servings).isEqualTo(1.5)
    }

    @Test fun blankServingsAreFourAsAnEstimateUntilTyped() {
        val blank = EditorForm(title = "Soup", servings = "").toRecipe(recipe, en, newId)
        assertThat(blank.servings).isEqualTo(Recipe.ESTIMATED_SERVINGS)
        assertThat(blank.servingsEstimated).isTrue()
        // An estimated recipe opens with the field empty, so saving again keeps the mark.
        assertThat(EditorForm.from(blank, en, newId).servings).isEmpty()
        val typed = EditorForm.from(blank, en, newId).copy(servings = "4").toRecipe(blank, en, newId)
        assertThat(typed.servingsEstimated).isFalse()
        // The saved default is a preference, not the recipe: the editor keeps it.
        assertThat(EditorForm.from(recipe.copy(preferredServings = 2.0), en, newId).toRecipe(recipe.copy(preferredServings = 2.0), en, newId).preferredServings).isEqualTo(2.0)
    }

    @Test fun errorsNameEachBadField() {
        val bad = EditorForm(title = " ", servings = "0", prep = "ten", cook = "-5", total = "1.5")
        assertThat(bad.errors(en)).containsExactly(
            FormError.TITLE_MISSING,
            FormError.SERVINGS_INVALID,
            FormError.PREP_INVALID,
            FormError.COOK_INVALID,
            FormError.TOTAL_INVALID,
        )
        assertThat(EditorForm(title = "Soup").errors(en)).isEmpty()
    }

    @Test fun typedTotalIsSetByHand() {
        val back = EditorForm.from(recipe, en, newId).copy(total = "45").toRecipe(recipe, en, newId)
        assertThat(back.totalMin).isEqualTo(45)
        assertThat(back.totalMinIsManual).isTrue()
    }

    @Test fun tagsReuseExistingOnesAndKeepOtherKinds() {
        val back = EditorForm.from(recipe, en, newId).copy(tags = "italian, Quick, quick, ").toRecipe(recipe, en, newId)
        assertThat(back.tags.map { it.name }).containsExactly("Dinner", "Italian", "Quick").inOrder()
        assertThat(back.tags.take(2).map { it.id }).containsExactly("c1", "t1").inOrder()
        assertThat(back.tags.last().id).startsWith("new")
    }

    @Test fun rowsMoveWithinTheirOwnListOnly() {
        val form = EditorForm.blank(newId).addIngredient("b").addStep("x")
        val ingredientKeys = form.ingredients.map { it.key }
        val stepKey = form.steps.last().key

        assertThat(form.move(ingredientKeys[1], ingredientKeys[0]).ingredients.map { it.key }).isEqualTo(ingredientKeys.reversed())
        assertThat(form.move(ingredientKeys[0], stepKey)).isEqualTo(form)
        assertThat(form.moveBy(ingredientKeys[0], 1).ingredients.map { it.key }).isEqualTo(ingredientKeys.reversed())
        assertThat(form.moveBy(ingredientKeys[0], -1)).isEqualTo(form)
    }

    @Test fun groupsAndSectionsComeFromHeaderRows() {
        val form = EditorForm.blank(newId)
            .addIngredientGroup("g")
            .addIngredient("salt")
        val groupKey = form.ingredients.first { it is EditorRow.Header }.key
        val back = form.setRowText(groupKey, "Topping")
            .setRowText(form.ingredients.last().key, "Salt")
            .copy(title = "T")
            .toRecipe(Recipe(id = "n", title = ""), en, newId)

        assertThat(back.ingredients.map { it.originalText to it.groupLabel }).containsExactly("" to null, "Salt" to "Topping").inOrder()
    }

    @Test fun `a cooked weight round-trips and must be above zero`() {
        val form = EditorForm(title = "T", cookedWeight = "1,5")
        assertThat(form.toRecipe(Recipe(id = "r", title = ""), Locale.forLanguageTag("pt-BR")) { "id" }.cookedWeightG).isEqualTo(1.5)
        assertThat(EditorForm.from(Recipe(id = "r", title = "T", cookedWeightG = 850.0), Locale.US) { "id" }.cookedWeight).isEqualTo("850")
        assertThat(form.copy(cookedWeight = "0").errors(Locale.US)).containsExactly(FormError.COOKED_WEIGHT_INVALID)
        assertThat(form.copy(cookedWeight = "lots").errors(Locale.US)).containsExactly(FormError.COOKED_WEIGHT_INVALID)
        assertThat(form.copy(cookedWeight = "").errors(Locale.US)).isEmpty()
    }
}
