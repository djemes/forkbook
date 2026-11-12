package app.forkbook.ui.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.EditorRow
import app.forkbook.core.domain.ingredient.PastedIngredients
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.BuyItem
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.IngredientParts
import app.forkbook.core.model.MeasureUnit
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

    // ---- Details and Paste ingredients (Phase 8.17b)

    private fun keyOf(form: EditorForm, id: String) = form.ingredients.filterIsInstance<EditorRow.Item<IngredientDraft>>().first { it.value.id == id }.key

    private val garlic = Ingredient("g", "3–4 cloves garlic, smashed then peeled").withParts(
        IngredientParts(3.0, 4.0, MeasureUnit.CLOVE, "garlic", preparation = "smashed then peeled", aisle = Aisle.PRODUCE),
    )

    @Test fun `details show the line's own parts, and follow its text until the user changes them`() {
        val form = EditorForm.from(recipe.copy(ingredients = listOf(garlic)), en, newId)
        val key = keyOf(form, "g")
        val shown = form.partsOf(key, en)!!
        assertThat(shown.amount).isEqualTo("3")
        assertThat(shown.amountMax).isEqualTo("4")
        assertThat(shown.unit).isEqualTo(MeasureUnit.CLOVE)
        assertThat(shown.preparation).isEqualTo("smashed then peeled")

        // A new text, no Details touched: the rules read the new words.
        val retyped = form.setRowText(key, "2 lemons, juiced")
        assertThat(retyped.partsOf(key, en)!!.name).isEqualTo("lemon")
        assertThat(retyped.partsOf(key, en)!!.preparation).isEqualTo("juiced")
    }

    @Test fun `parts set by hand are saved with the line, and its food stays when the words don't change`() {
        val matched = garlic.copy(foodId = "f1")
        val form = EditorForm.from(recipe.copy(ingredients = listOf(matched)), en, newId)
        val key = keyOf(form, "g")
        val edited = form.setParts(key, form.partsOf(key, en)!!.copy(amount = "6", amountMax = "", note = "I like it strong", alternatives = "garlic paste, shallot"))
        val line = edited.toRecipe(recipe, en, newId).ingredients.single()
        assertThat(line.originalText).isEqualTo(garlic.originalText)
        assertThat(line.foodId).isEqualTo("f1")
        assertThat(line.quantity).isEqualTo(6.0)
        assertThat(line.quantityMax).isNull()
        assertThat(line.note).isEqualTo("I like it strong")
        assertThat(line.alternatives).containsExactly("garlic paste", "shallot").inOrder()
        assertThat(line.aisle).isEqualTo(Aisle.PRODUCE)

        // Typed parts stand when the words change afterwards; Undo puts the line's own back.
        val retyped = edited.setRowText(key, "6 cloves garlic")
        assertThat(retyped.partsOf(key, en)!!.note).isEqualTo("I like it strong")
        assertThat(retyped.setParts(key, null).partsOf(key, en)!!.note).isEmpty()
    }

    @Test fun `untouched numbers keep every decimal, and typed ones read kitchen amounts`() {
        val third = Ingredient("t", "1/3 cup sugar").withParts(IngredientParts(1.0 / 3, unit = MeasureUnit.CUP, name = "sugar"))
        val form = EditorForm.from(recipe.copy(ingredients = listOf(third)), en, newId)
        val key = keyOf(form, "t")
        val parts = form.partsOf(key, en)!!
        assertThat(parts.copy(name = "brown sugar").toParts("1/3 cup sugar").quantity).isEqualTo(1.0 / 3)
        assertThat(parts.copy(amount = "1 1/2").toParts("x").quantity).isEqualTo(1.5)
        assertThat(parts.copy(amount = "½").toParts("x").quantity).isEqualTo(0.5)
        assertThat(PartsForm(amount = "1,5", locale = ptBr).toParts("x").quantity).isEqualTo(1.5)
    }

    @Test fun `a number that isn't one blocks Save and marks its row`() {
        val form = EditorForm.from(recipe.copy(ingredients = listOf(garlic)), en, newId)
        val key = keyOf(form, "g")
        val bad = form.setParts(key, form.partsOf(key, en)!!.copy(amount = "lots"))
        assertThat(bad.errors(en)).contains(FormError.PARTS_INVALID)
        assertThat(bad.partsErrors()).containsExactly(key)
        assertThat(PartsForm(amount = "4", amountMax = "3").errors()).containsExactly(PartsError.AMOUNT_MAX)
        assertThat(PartsForm(buyName = "lemon", buyAmount = "two").errors()).containsExactly(PartsError.BUY_AMOUNT)
    }

    @Test fun `what to buy is the user's once its amount is typed`() {
        val juice = Ingredient("j", "3 tbsp lemon juice").withParts(
            IngredientParts(3.0, unit = MeasureUnit.TABLESPOON, name = "lemon juice", buy = BuyItem("lemon", 1.5, estimate = true)),
        )
        val form = EditorForm.from(recipe.copy(ingredients = listOf(juice)), en, newId)
        val key = keyOf(form, "j")
        val parts = form.partsOf(key, en)!!
        assertThat(parts.buyEstimate).isTrue()
        assertThat(parts.copy(buyName = "Lemons").toParts("x").buy).isEqualTo(BuyItem("lemon", 1.5, estimate = true))
        assertThat(parts.copy(buyName = "").toParts("x").buy).isNull()
    }

    @Test fun `a blank food name is the rules' reading of the line`() {
        assertThat(PartsForm().toParts("2 Roma Tomatoes, diced").name).isEqualTo("roma tomato")
    }

    @Test fun `pasted lines go after the list, headings as groups, and the blank first line goes`() {
        val pasted = PastedIngredients.read("Ingredients\n• 2 cups flour\nFor the sauce:\n1 can tomatoes\n\n2. Salt, to taste")
        val form = EditorForm.blank(newId).copy(title = "T").addPasted(pasted, newId)
        val back = form.toRecipe(Recipe(id = "r", title = ""), en, newId)
        assertThat(back.ingredients.map { it.originalText to it.groupLabel })
            .containsExactly("2 cups flour" to null, "1 can tomatoes" to "For the sauce", "Salt, to taste" to "For the sauce").inOrder()
    }
}
