package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.domain.cooking.CookingLines
import app.forkbook.core.domain.ingredient.IngredientSplitter
import app.forkbook.core.domain.ingredient.PastedIngredients
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.detail.DetailActions
import app.forkbook.ui.detail.DetailUiState
import app.forkbook.ui.detail.Ingredients
import app.forkbook.ui.editor.EditorActions
import app.forkbook.ui.editor.EditorForm
import app.forkbook.ui.editor.EditorUiState
import app.forkbook.ui.editor.PartsActions
import app.forkbook.ui.editor.PartsContent
import app.forkbook.ui.editor.PasteContent
import app.forkbook.ui.editor.PasteRow
import app.forkbook.ui.editor.PasteState
import app.forkbook.ui.editor.RecipeEditorScreen
import app.forkbook.ui.editor.partsOf
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** Phase 8.17b: a recipe's lines in their parts on the page, an ingredient's Details, and Paste ingredients. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class IngredientPartsScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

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

    /** Made up, with a line for each part: a range, a note, another choice, juice, to taste, optional. Saved, so split. */
    private val bowls = Recipe(
        id = "bowls",
        title = "Lemony chicken rice bowls",
        servings = 4.0,
        ingredients = listOf(
            "Chicken" to "600 g chicken thighs, cut in strips",
            "Chicken" to "3–4 cloves garlic, smashed then peeled",
            "Chicken" to "1 tsp ground turmeric",
            "Chicken" to "3 tbsp extra virgin olive oil, divided",
            "Chicken" to "Salt, to taste",
            "Sauce" to "1 cup plain yogurt (or Greek yogurt)",
            "Sauce" to "2 tbsp lemon juice",
            "To serve" to "1 cup jasmine rice (I like it rinsed twice)",
            "To serve" to "2 tbsp chopped parsley (optional)",
        ).mapIndexed { i, (group, text) -> Ingredient("b$i", text, groupLabel = group).withParts(IngredientSplitter.split(text).toParts()) },
    )

    @Composable
    private fun Page(servings: Double) {
        val factor = servings / bowls.servings
        val state = DetailUiState(
            loaded = true,
            recipe = bowls,
            chosenServings = servings,
            lines = bowls.ingredients.associate { it.id to CookingLines.line(it, factor, UnitSystem.AS_WRITTEN, withParts = true) },
        )
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).widthIn(max = 560.dp)) {
                Ingredients(state, DetailActions())
            }
        }
    }

    @Test fun page() = capture("${name}_detail_parts") { Page(4.0) }

    /** At 6 servings: both ends of the range scale, "to taste" doesn't, and each changed line keeps its words under it. */
    @Test fun pageScaled() = capture("${name}_detail_parts_scaled") { Page(6.0) }

    @Test fun pageLargeText() {
        if (!phone) return
        capture("${name}_detail_parts_font200", fontScale = 2f) { Page(4.0) }
    }

    /** The editor's rows with their Details button: on a tablet, the ingredients are in view. */
    @Test fun editor() {
        if (size == ScreensScreenshotTest.ScreenSize.PHONE || size == ScreensScreenshotTest.ScreenSize.NARROW_PHONE) return
        editorRows()
    }

    private fun editorRows() = capture("${name}_editor_parts_rows") {
        var n = 0
        val form = EditorForm.from(bowls.copy(title = "Lemony chicken rice bowls"), Locale.US) { "h${n++}" }
        RecipeEditorScreen(EditorUiState(loaded = true, isNew = false, form = form), EditorActions(), remember { SnackbarHostState() })
    }

    private val garlic = bowls.ingredients[1]

    @Composable
    private fun Details() = Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
        val form = EditorForm.from(bowls, Locale.US) { "h" }
        val key = form.ingredients.first { it.key.endsWith(garlic.id) }.key
        PartsContent(garlic.originalText, form.partsOf(key, Locale.US)!!, byHand = false, PartsActions(), Modifier.verticalScroll(rememberScrollState()))
    }

    @Test fun details() = capture("${name}_editor_parts") { Details() }

    @Test fun detailsLargeText() {
        if (!phone) return
        capture("${name}_editor_parts_font200", fontScale = 2f) { Details() }
    }

    private val pasted = PastedIngredients.read(
        "Ingredients\n• 2 cups all-purpose flour\n• 1 tsp baking soda\nFor the glaze:\n1 cup powdered sugar, sifted\n1 knob of butter, softened\n1 pinch of salt",
    ).map { PasteRow(it.text, it.heading, it.ambiguous) }

    @Composable
    private fun Paste() = Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
        val rows = pasted.mapIndexed { i, row -> if (i == pasted.lastIndex) row.copy(ticked = false) else row }
        PasteContent(PasteState("", rows), {}, {}, Modifier.verticalScroll(rememberScrollState()))
    }

    @Test fun paste() = capture("${name}_editor_paste") { Paste() }

    @Test fun pasteLargeText() {
        if (!phone) return
        capture("${name}_editor_paste_font200", fontScale = 2f) { Paste() }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
