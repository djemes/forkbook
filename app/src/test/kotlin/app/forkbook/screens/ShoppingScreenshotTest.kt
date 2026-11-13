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
import app.forkbook.core.data.settings.PantrySettings
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MealTargetWords
import app.forkbook.core.model.PantryMode
import app.forkbook.core.model.ShoppingView
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.settings.MealTargetsScreen
import app.forkbook.ui.settings.PantryStaplesScreen
import app.forkbook.ui.shopping.AddToShoppingContent
import app.forkbook.ui.shopping.RowSheetContent
import app.forkbook.ui.shopping.ShoppingActions
import app.forkbook.ui.shopping.ShoppingSamples
import app.forkbook.ui.shopping.ShoppingScreen
import app.forkbook.ui.shopping.export.ShoppingExportSheetContent
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase 7.1 and 8.17: the shopping list, a row's recipes, adding a recipe to it, Export, Pantry staples and Meal targets. */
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

    /** The owner's case (Phase 8.17): five made-up recipes sharing garlic, lemons, olive oil, red onion and turmeric. */
    private val list = ShoppingSamples.state()

    @Test fun shoppingList() = capture("${name}_shopping") { ShoppingScreen(list, ShoppingActions()) }

    @Test fun shoppingAToZ() {
        if (!phone) return
        capture("${name}_shopping_a_to_z") { ShoppingScreen(ShoppingSamples.state(ShoppingView.A_TO_Z), ShoppingActions()) }
    }

    @Test fun shoppingSelecting() {
        if (!phone) return
        capture("${name}_shopping_selecting") { ShoppingScreen(ShoppingSamples.state(selection = setOf("garlic", "red onion")), ShoppingActions()) }
    }

    @Test fun shoppingLargeText() {
        if (!phone) return
        capture("${name}_shopping_font200", fontScale = 2f) { ShoppingScreen(list, ShoppingActions()) }
    }

    @Test fun shoppingRowSheet() = capture("${name}_shopping_row_sheet") {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { RowSheetContent(list.rows.first { it.name == "lemon" }) }
    }

    /** Phase 8.17, §8: ⋮ › Export…, PDF preselected, the cart left out. */
    @Test fun exportSheet() = capture("${name}_shopping_export") {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { ShoppingExportSheetContent(anyInCart = true, onExport = {}) }
    }

    @Test fun exportSheetLargeText() {
        if (!phone) return
        capture("${name}_shopping_export_font200", fontScale = 2f) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { ShoppingExportSheetContent(anyInCart = true, onExport = {}) }
        }
    }

    @Test fun pantryStaples() = capture("${name}_pantry_staples") { PantryStaplesScreen(PantrySettings(PantryMode.COLLAPSE), {}, {}) }

    @Test fun pantryStaplesLargeText() {
        if (!phone) return
        capture("${name}_pantry_staples_font200", fontScale = 2f) { PantryStaplesScreen(PantrySettings(PantryMode.COLLAPSE), {}, {}) }
    }

    private val curry = SampleRecipes.curry.let { recipe ->
        recipe.copy(
            ingredients = recipe.ingredients.map { if (it.id == "i7") it.copy(notCounted = true) else it } +
                Ingredient("i8", "Salt, to taste", groupLabel = "To serve", notCounted = true),
        )
    }

    @Composable
    private fun Sheet() = Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        AddToShoppingContent(curry, 6.0, curry.ingredients.associate { it.id to CookingLines.line(it, 1.5, UnitSystem.AS_WRITTEN) }, {})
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
