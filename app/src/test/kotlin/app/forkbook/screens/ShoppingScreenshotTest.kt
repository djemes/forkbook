package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.domain.cooking.CookingLines
import app.forkbook.core.domain.shopping.Aisles
import app.forkbook.core.domain.shopping.Shopping
import app.forkbook.core.model.Aisle
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MealTargetWords
import app.forkbook.core.model.ShoppingItem
import app.forkbook.core.model.ShoppingView
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.settings.MealTargetsScreen
import app.forkbook.ui.shopping.AddToShoppingContent
import app.forkbook.ui.shopping.ShoppingActions
import app.forkbook.ui.shopping.ShoppingScreen
import app.forkbook.ui.shopping.ShoppingUiState
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase 7.1: the shopping list, adding a recipe to it, and Settings › Meal targets. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ShoppingScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"
    private val phone get() = size == ScreensScreenshotTest.ScreenSize.PHONE

    private fun capture(file: String, fontScale: Float = 1f, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("${size.window}-${if (night) "night" else "notnight"}-${size.density}")
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(fontScale)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { ForkbookTheme(darkTheme = night) { content() } } }
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("src/test/screenshots/screens/${file}.png")
        }
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(1f)
    }

    /** The curry at 6 servings (it's written for 4), two things typed by hand, and some already in the basket. */
    private val items = listOf(
        ShoppingItem("a", "600 g chicken thighs, in chunks", scale = 1.5, recipeId = "curry", recipeTitle = "Weeknight chicken curry", position = 1),
        ShoppingItem("b", "1 onion, finely chopped", scale = 1.5, recipeId = "curry", recipeTitle = "Weeknight chicken curry", checked = true, position = 2),
        ShoppingItem("c", "400 ml coconut milk", scale = 1.5, recipeId = "curry", recipeTitle = "Weeknight chicken curry", position = 3),
        ShoppingItem("d", "Milk", position = 4),
        ShoppingItem("e", "Coffee beans", checked = true, position = 5),
        ShoppingItem("f", "2 cucumbers", recipeId = "salad", recipeTitle = "Greek salad", position = 6),
        ShoppingItem("g", "200 g feta", recipeId = "salad", recipeTitle = "Greek salad", position = 7),
    )

    private val list = ShoppingUiState(loaded = true, groups = Shopping.groups(items))

    @Test fun shoppingList() = capture("${name}_shopping") { ShoppingScreen(list, ShoppingActions()) }

    private val remembered = mapOf(Aisles.key("coffee beans") to Aisle.PANTRY)

    @Test fun shoppingByAisle() = capture("${name}_shopping_by_aisle") {
        ShoppingScreen(ShoppingUiState(loaded = true, groups = Shopping.groups(items, ShoppingView.BY_AISLE, remembered), view = ShoppingView.BY_AISLE), ShoppingActions())
    }

    @Test fun shoppingAToZ() {
        if (!phone) return
        capture("${name}_shopping_a_to_z") {
            ShoppingScreen(ShoppingUiState(loaded = true, groups = Shopping.groups(items, ShoppingView.A_TO_Z), view = ShoppingView.A_TO_Z), ShoppingActions())
        }
    }

    @Test fun shoppingSelecting() {
        if (!phone) return
        capture("${name}_shopping_selecting") { ShoppingScreen(list.copy(selection = setOf("d")), ShoppingActions()) }
    }

    @Test fun shoppingLargeText() {
        if (!phone) return
        capture("${name}_shopping_font200", fontScale = 2f) { ShoppingScreen(list, ShoppingActions()) }
    }

    private val curry = SampleRecipes.curry.let { recipe ->
        recipe.copy(
            ingredients = recipe.ingredients.map { if (it.id == "i7") it.copy(notCounted = true) else it } +
                Ingredient("i8", "Salt, to taste", groupLabel = "To serve", notCounted = true),
        )
    }

    @Composable
    private fun Sheet() = Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        AddToShoppingContent(curry, 6.0, curry.ingredients.associate { it.id to CookingLines.line(it, 1.5, UnitSystem.AS_WRITTEN) }) {}
    }

    @Test fun addToShopping() = capture("${name}_shopping_add") { Sheet() }

    @Test fun addToShoppingLargeText() {
        if (!phone) return
        capture("${name}_shopping_add_font200", fontScale = 2f) { Sheet() }
    }

    private val customTargets = MealTargetWords(lightKcal = 450.0, quickMinutes = 20)

    @Test fun mealTargets() = capture("${name}_meal_targets") { MealTargetsScreen(customTargets, { _, _ -> }, {}) }

    @Test fun mealTargetsLargeText() {
        if (!phone) return
        capture("${name}_meal_targets_font200", fontScale = 2f) { MealTargetsScreen(customTargets, { _, _ -> }, {}) }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
