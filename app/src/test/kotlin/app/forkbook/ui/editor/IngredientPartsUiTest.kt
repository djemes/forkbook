package app.forkbook.ui.editor

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.ingredient.PastedIngredients
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.IngredientParts
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.Recipe
import app.forkbook.ui.detail.DetailActions
import app.forkbook.ui.detail.DetailUiState
import app.forkbook.ui.detail.RecipeDetailScreen
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

/** Phase 8.17b: Paste ingredients, an ingredient's Details, and the recipe page's lines in their parts. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class IngredientPartsUiTest {

    @get:Rule val compose = createComposeRule()

    @Test fun pasteFillsRowsToCheckBeforeAdding() {
        var added: List<PastedIngredients.Line>? = null
        compose.setContent {
            ForkbookTheme {
                var state by remember { mutableStateOf(PasteState()) }
                PasteContent(state, onChange = { state = it }, onAdd = { added = state.toAdd.map(PasteRow::toLine) }, Modifier.verticalScroll(rememberScrollState()))
            }
        }
        compose.onNodeWithText("Read the lines").assertIsNotEnabled()
        compose.onNodeWithText("Ingredients, one per line").performTextInput(
            "Ingredients\n• 3 cloves garlic, minced\nFor the sauce:\n2 x 3 cups of flour and sugar and butter and milk and eggs mixed\n1 cup plain yogurt (or Greek yogurt)",
        )
        compose.onNodeWithText("Read the lines").performClick()

        // Each line as the rules read it; the unclear one says so in words.
        compose.onNodeWithText("3 cloves · garlic · minced").assertIsDisplayed()
        compose.onNodeWithText("Check this line", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Group heading").assertIsDisplayed()
        compose.onNodeWithText("Add 3 ingredients").assertIsEnabled()

        // Fixing the unclear line reads it again; unticking leaves it out.
        compose.onNodeWithText("2 x 3 cups of flour and sugar and butter and milk and eggs mixed").performTextReplacement("3 cups flour")
        compose.onAllNodesWithText("Check this line", substring = true).fetchSemanticsNodes().let { assertThat(it).isEmpty() }
        compose.onNodeWithText("Add 3 ingredients").performScrollTo().performClick()

        assertThat(added!!.map { it.text to it.heading }).containsExactly(
            "3 cloves garlic, minced" to false,
            "For the sauce" to true,
            "3 cups flour" to false,
            "1 cup plain yogurt (or Greek yogurt)" to false,
        ).inOrder()
    }

    @Test fun detailsChangeTheFormAndSayWhatsWrong() {
        var form by mutableStateOf(PartsForm.of(IngredientParts(3.0, 4.0, MeasureUnit.CLOVE, "garlic"), Locale.US))
        compose.setContent {
            ForkbookTheme { PartsContent("3–4 cloves garlic", form, byHand = false, PartsActions(onChange = { form = it }), Modifier.verticalScroll(rememberScrollState())) }
        }
        compose.onNodeWithText("cloves").assertIsDisplayed()
        compose.onNodeWithText("3").performTextReplacement("5")
        assertThat(form.amount).isEqualTo("5")
        compose.onNodeWithText("Enter a number above the amount.").assertIsDisplayed()
        compose.onNodeWithText("Optional").performScrollTo().performClick()
        assertThat(form.optional).isTrue()
    }

    @Test fun thePageShowsAPartsLineAndTheCartIsInTheHeading() {
        var cart = false
        val recipe = Recipe(
            id = "r",
            title = "Raita",
            servings = 4.0,
            ingredients = listOf(
                Ingredient("y", "1 cup plain yogurt (or Greek yogurt)"),
                Ingredient("r", "1 cup jasmine rice (I like Lundberg White Jasmine Rice)"),
            ),
        )
        compose.setContent { ForkbookTheme { RecipeDetailScreen(DetailUiState(loaded = true, recipe = recipe), DetailActions(onBack = {}, onAddToShopping = { cart = true })) } }
        compose.onNodeWithText("1 cup plain yogurt or Greek yogurt").assertExists()
        compose.onNodeWithText("I like Lundberg White Jasmine Rice").assertExists()
        compose.onNodeWithContentDescription("Add to shopping list").performScrollTo().performClick()
        assertThat(cart).isTrue()
    }
}
