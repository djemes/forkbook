package app.forkbook.ui.shopping

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.R
import app.forkbook.core.domain.shopping.Shopping
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingView
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** SHOP-1, SHOP-2: tick, add, select, and adding a recipe's lines. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ShoppingScreenTest {

    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val items = listOf(
        ShoppingItem("a", "4 onions", recipeId = "soup", recipeTitle = "Onion soup", position = 1),
        ShoppingItem("b", "Milk", position = 2),
    )

    private fun list(selection: Set<String> = emptySet()) = ShoppingUiState(loaded = true, groups = Shopping.groups(items), selection = selection)

    @Test fun aTapTicksTheWholeRowAndTheGroupsShowTheirRecipe() {
        val checked = mutableListOf<Pair<String, Boolean>>()
        compose.setContent { ForkbookTheme { ShoppingScreen(list(), ShoppingActions(onCheck = { id, on -> checked += id to on })) } }
        compose.onNodeWithText("Onion soup").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.shopping_your_items)).assertIsDisplayed()
        compose.onNodeWithText("Milk").performClick()
        assertThat(checked).containsExactly("b" to true)
    }

    /** 8.7: Clear all asks first, and Cancel leaves the list alone. */
    @Test fun clearAllAsksFirst() {
        var cleared = 0
        compose.setContent { ForkbookTheme { ShoppingScreen(list(), ShoppingActions(onClearAll = { cleared++ })) } }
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
        compose.setContent { ForkbookTheme { ShoppingScreen(list(), ShoppingActions(onAdd = { added += it })) } }
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_add_item)).performClick()
        compose.onNodeWithText(context.getString(R.string.shopping_save)).assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.shopping_item_label)).performTextInput("Bread")
        compose.onNodeWithText(context.getString(R.string.shopping_save)).performClick()
        assertThat(added).containsExactly("Bread")
    }

    @Test fun longPressSelects() {
        val selected = mutableListOf<String>()
        compose.setContent { ForkbookTheme { ShoppingScreen(list(), ShoppingActions(onToggleSelected = { selected += it })) } }
        compose.onNodeWithText("Milk").performTouchInput { longClick() }
        assertThat(selected).containsExactly("b")
    }

    @Test fun theSelectionBarEditsTheOneSelectedItem() {
        val edits = mutableListOf<Pair<String, String>>()
        compose.setContent { ForkbookTheme { ShoppingScreen(list(setOf("b")), ShoppingActions(onEdit = { id, text -> edits += id to text })) } }
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_edit_item)).performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("Oat milk")
        compose.onNodeWithText(context.getString(R.string.shopping_save)).performClick()
        assertThat(edits).containsExactly("b" to "Oat milk")
    }

    @Test fun theChipChangesHowTheListIsOrganized() {
        val views = mutableListOf<ShoppingView>()
        compose.setContent { ForkbookTheme { ShoppingScreen(list(), ShoppingActions(onView = { views += it })) } }
        compose.onNodeWithText(context.getString(R.string.shopping_view_recipe)).performClick()
        compose.onNodeWithText(context.getString(R.string.shopping_view_aisle)).performClick()
        assertThat(views).containsExactly(ShoppingView.BY_AISLE)
    }

    @Test fun byAisleShowsTheAislesAsHeadings() {
        val state = ShoppingUiState(loaded = true, groups = Shopping.groups(items, ShoppingView.BY_AISLE), view = ShoppingView.BY_AISLE)
        compose.setContent { ForkbookTheme { ShoppingScreen(state, ShoppingActions()) } }
        compose.onNodeWithText(context.getString(R.string.aisle_produce)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.aisle_dairy_eggs)).assertIsDisplayed()
    }

    @Test fun theSelectionMovesToAnAisle() {
        val moved = mutableListOf<Aisle>()
        compose.setContent { ForkbookTheme { ShoppingScreen(list(setOf("b")), ShoppingActions(onMoveSelected = { moved += it })) } }
        compose.onNodeWithContentDescription(context.getString(R.string.shopping_move)).performClick()
        compose.onNodeWithText(context.getString(R.string.aisle_drinks)).performScrollTo().performClick()
        assertThat(moved).containsExactly(Aisle.DRINKS)
    }

    @Test fun theSheetStartsWithoutWhatMostKitchensHave() {
        val recipe = Recipe(
            id = "soup",
            title = "Onion soup",
            ingredients = listOf(Ingredient("i1", "4 onions"), Ingredient("i2", "Salt, to taste", notCounted = true), Ingredient("i3", "1 l stock")),
        )
        var picked: Set<String>? = null
        compose.setContent { ForkbookTheme { AddToShoppingContent(recipe, 4.0, emptyMap()) { picked = it } } }
        val add = { n: Int -> context.resources.getQuantityString(R.plurals.shopping_add_count, n, n) }
        compose.onNodeWithText("1 l stock").performClick()
        compose.onNodeWithText(add(1)).performClick()
        assertThat(picked).containsExactly("i1")
    }
}
