package app.forkbook.ui.shopping

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.R
import app.forkbook.core.data.settings.PantrySettings
import app.forkbook.core.domain.shopping.ShoppingRow
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.PantryMode
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.ShoppingView
import app.forkbook.ui.settings.PantryStaplesScreen
import app.forkbook.ui.shopping.export.ExportFormat
import app.forkbook.ui.shopping.export.ExportOptions
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** SHOP-1, SHOP-2, Phase 8.17: merged rows, tick, add, select, Merge and Split, recipe chips, the cart, staples. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ShoppingScreenTest {

    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun text(row: String) = compose.onNodeWithText(row, substring = true)

    /** Brings a row of the lazy list into view, composing it first. */
    private fun scrollTo(row: String, substring: Boolean = true) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(row, substring = substring))

    @Test fun oneRowPerThingToBuyAndATapTicksAllOfIt() {
        val checked = mutableListOf<Pair<ShoppingRow, Boolean>>()
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions(onCheck = { row, on -> checked += row to on })) } }
        text("Garlic · 15 cloves (about 2 heads)").assertIsDisplayed()
        scrollTo("Lemon · 3")
        text("for juice and zest").assertExists()
        scrollTo("Olive oil · ½ cup + 1 tbsp")
        scrollTo("Red onion · 2 (you need 1½)")
        scrollTo("Garlic · 15")
        text("Garlic · 15").performClick()
        assertThat(checked.single().first.items).hasSize(5)
        assertThat(checked.single().second).isTrue()
    }

    @Test fun aCardThatArrivesLaterComesIntoView() {
        var notice by mutableStateOf(false)
        compose.setContent {
            ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions(), notice = if (notice) ({ Text("Your plan changed") }) else null) }
        }
        text("Garlic · 15 cloves").assertIsDisplayed()
        notice = true
        text("Your plan changed").assertIsDisplayed()
    }

    @Test fun theInfoButtonShowsWhichRecipesItsFor() {
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions()) } }
        scrollTo("Red onion")
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_info, "red onion")).assertExists()
        // A row of one typed item has nothing more to show.
        scrollTo("Paper towel")
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_info, "paper towel")).assertDoesNotExist()
    }

    @Test fun theRowsSheetListsEachRecipesLine() {
        val row = ShoppingSamples.state().rows.first { it.name == "red onion" }
        compose.setContent { ForkbookTheme { RowSheetContent(row) } }
        compose.onNodeWithText("1 red onion, sliced").assertIsDisplayed()
        compose.onNodeWithText("½ red onion, diced").assertIsDisplayed()
        compose.onNodeWithText("Lentil soup").assertIsDisplayed()
        compose.onNodeWithText("Red onion · 2 (you need 1½)", substring = true).assertDoesNotExist()
        compose.onNodeWithText("2 (you need 1½)").assertIsDisplayed()
    }

    @Test fun aRecipeChipTakesOffOnlyItsItems() {
        val removed = mutableListOf<Pair<String, String>>()
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions(onRemoveRecipe = { key, title -> removed += key to title })) } }
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_remove_recipe, "Tzatziki")).performClick()
        assertThat(removed).containsExactly("r:tzatziki" to "Tzatziki")
    }

    @Test fun tickedRowsAreInTheCartWhichFolds() {
        val folded = mutableListOf<Boolean>()
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions(onCartCollapsed = { folded += it })) } }
        scrollTo("Baguette")
        compose.onNodeWithText(context.getString(R.string.shopping_in_cart, 2)).performClick()
        assertThat(folded).containsExactly(true)
    }

    @Test fun aFoldedCartHidesItsRows() {
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(cartCollapsed = true), ShoppingActions()) } }
        scrollTo(context.getString(R.string.shopping_in_cart, 2), substring = false)
        text("Baguette").assertDoesNotExist()
    }

    @Test fun staplesSetToCollapseWaitInProbablyHave() {
        var pantry = 0
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(collapsed = listOf("salt")), ShoppingActions(onPantry = { pantry++ })) } }
        text("Salt · 1 tsp").assertDoesNotExist()
        scrollTo(context.getString(R.string.shopping_probably_have, 1), substring = false)
        compose.onNodeWithText(context.getString(R.string.shopping_probably_have, 1)).performClick()
        scrollTo("Salt · 1 tsp")
        compose.onNodeWithText(context.getString(R.string.settings_pantry)).performClick()
        assertThat(pantry).isEqualTo(1)
    }

    /** 8.7: Clear all asks first, and Cancel leaves the list alone. */
    @Test fun clearAllAsksFirst() {
        var cleared = 0
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions(onClearAll = { cleared++ })) } }
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Clear all…").performClick()
        compose.onNodeWithText("Clear the shopping list?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertThat(cleared).isEqualTo(0)
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Clear all…").performClick()
        compose.onNodeWithText("Clear all").performClick()
        assertThat(cleared).isEqualTo(1)
    }

    @Test fun addItemTakesOneLine() {
        val added = mutableListOf<String>()
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions(onAdd = { added += it })) } }
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_add_item)).performClick()
        compose.onNodeWithText(context.getString(R.string.shopping_save)).assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.shopping_item_label)).performTextInput("Bread")
        compose.onNodeWithText(context.getString(R.string.shopping_save)).performClick()
        assertThat(added).containsExactly("Bread")
    }

    @Test fun longPressSelectsARow() {
        val selected = mutableListOf<String>()
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions(onToggleSelected = { selected += it })) } }
        text("Garlic · 15").performTouchInput { longClick() }
        assertThat(selected).containsExactly("garlic")
    }

    @Test fun twoSelectedRowsMergeAndAMergedRowSplits() {
        var merged = 0
        var split = 0
        val actions = ShoppingActions(onMergeSelected = { merged++ }, onSplitSelected = { split++ })
        var state by mutableStateOf(ShoppingSamples.state(selection = setOf("garlic", "red onion")))
        compose.setContent { ForkbookTheme { ShoppingScreen(state, actions) } }
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_split)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_merge)).performClick()
        assertThat(merged).isEqualTo(1)
        state = ShoppingSamples.state(selection = setOf("garlic"))
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_merge)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_edit_item)).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_split)).performClick()
        assertThat(split).isEqualTo(1)
    }

    @Test fun theSelectionBarEditsARowOfOneItem() {
        val edits = mutableListOf<Pair<String, String>>()
        compose.setContent {
            ForkbookTheme { ShoppingScreen(ShoppingSamples.state(selection = setOf("paper towel")), ShoppingActions(onEdit = { id, text -> edits += id to text })) }
        }
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_edit_item)).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Kitchen roll")
        compose.onNodeWithText(context.getString(R.string.shopping_save)).performClick()
        assertThat(edits.single().second).isEqualTo("Kitchen roll")
    }

    @Test fun theChipOffersByAisleAndAToZ() {
        val views = mutableListOf<ShoppingView>()
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions(onView = { views += it })) } }
        compose.onNodeWithText(context.getString(R.string.shopping_view_aisle)).performClick()
        compose.onNodeWithText(context.getString(R.string.shopping_view_a_to_z)).performClick()
        assertThat(views).containsExactly(ShoppingView.A_TO_Z)
    }

    @Test fun byAisleShowsTheAislesAsHeadings() {
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions()) } }
        compose.onNodeWithText(context.getString(R.string.aisle_produce)).assertIsDisplayed()
        scrollTo(context.getString(R.string.aisle_household), substring = false)
    }

    @Test fun theSelectionMovesToAnAisle() {
        val moved = mutableListOf<Aisle>()
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(selection = setOf("garlic")), ShoppingActions(onMoveSelected = { moved += it })) } }
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_move)).performClick()
        compose.onNodeWithText(context.getString(R.string.aisle_drinks)).performScrollTo().performClick()
        assertThat(moved).containsExactly(Aisle.DRINKS)
    }

    @Test fun theSheetStartsWithoutWhatMostKitchensHaveOrHiddenStaples() {
        val recipe = Recipe(
            id = "soup",
            title = "Onion soup",
            ingredients = listOf(
                Ingredient("i1", "4 onions"),
                Ingredient("i2", "Salt, to taste", notCounted = true),
                Ingredient("i3", "1 l stock"),
                Ingredient("i4", "2 tbsp vegetable oil"),
            ),
        )
        var picked: Set<String>? = null
        compose.setContent { ForkbookTheme { AddToShoppingContent(recipe, 4.0, emptyMap(), { picked = it }, hidden = listOf("oil")) } }
        val add = { n: Int -> context.resources.getQuantityString(R.plurals.shopping_add_count, n, n) }
        compose.onNodeWithText("1 l stock").performClick()
        compose.onNodeWithText(add(1)).performClick()
        assertThat(picked).containsExactly("i1")
    }

    @Test fun aRecipeAlreadyOnTheListAsksFirst() {
        val answers = mutableListOf<String>()
        compose.setContent {
            ForkbookTheme {
                AlreadyOnListDialog(
                    context.getString(R.string.shopping_already_title, "Shawarma"),
                    context.getString(R.string.shopping_already_body),
                    onAddAgain = { answers += "again" },
                    onSkip = { answers += "skip" },
                )
            }
        }
        compose.onNodeWithText("Shawarma is already on your shopping list").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.shopping_add_again)).performClick()
        compose.onNodeWithText(context.getString(R.string.shopping_skip)).performClick()
        assertThat(answers).containsExactly("again", "skip").inOrder()
    }

    @Test fun pantryStaplesStartFromTheSuggestionsAndSaveWhatsShown() {
        val changes = mutableListOf<PantrySettings>()
        compose.setContent { ForkbookTheme { PantryStaplesScreen(PantrySettings(), { changes += it }, {}) } }
        compose.onNodeWithText("salt").assertExists()
        compose.onNodeWithText(context.getString(R.string.pantry_mode_hide)).performClick()
        assertThat(changes.single()).isEqualTo(PantrySettings(PantryMode.HIDE, listOf("salt", "pepper", "water", "oil", "sugar", "flour")))
        compose.onNodeWithText(context.getString(R.string.pantry_add_label)).performScrollTo().performTextInput("olive oil")
        compose.onNodeWithText(context.getString(R.string.pantry_add)).performClick()
        assertThat(changes.last().names).contains("olive oil")
        compose.onNodeWithContentDescription(context.getString(R.string.pantry_remove, "water")).performScrollTo().performClick()
        assertThat(changes.last().names).doesNotContain("water")
    }

    /** Phase 8.17, §8: ⋮ › Export… offers PDF (preselected) and Text, and leaves the cart out unless that's turned off. */
    @Test fun exportOffersPdfAndTextWithTheCartLeftOut() {
        val asked = mutableListOf<ExportOptions>()
        compose.setContent { ForkbookTheme { ShoppingScreen(ShoppingSamples.state(), ShoppingActions(onExport = { asked += it })) } }
        compose.onNodeWithContentDescription(context.getString(R.string.action_more)).performClick()
        compose.onNodeWithText("Export…").performClick()
        compose.onNodeWithText("Export the shopping list").assertIsDisplayed()
        compose.onNodeWithText("PDF").assertIsSelected()
        compose.onNodeWithText("Export").performClick()
        assertThat(asked.single()).isEqualTo(ExportOptions(ExportFormat.PDF, leaveOutCart = true))

        compose.onNodeWithContentDescription(context.getString(R.string.action_more)).performClick()
        compose.onNodeWithText("Export…").performClick()
        compose.onNodeWithText("Text").performClick()
        compose.onNodeWithText("Leave out items in the cart").performClick()
        compose.onNodeWithText("Export").performClick()
        assertThat(asked.last()).isEqualTo(ExportOptions(ExportFormat.TEXT, leaveOutCart = false))
    }
}
