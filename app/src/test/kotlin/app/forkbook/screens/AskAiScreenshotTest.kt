package app.forkbook.screens

import app.forkbook.core.data.recipe.DraftRecipes
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.domain.ask.AimCheck
import app.forkbook.core.domain.ask.AimMiss
import app.forkbook.core.domain.ask.AskParser
import app.forkbook.core.domain.ask.AskRanking
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeAim
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.RecipeIdea
import app.forkbook.ui.ask.IdeasActions
import app.forkbook.ui.ask.IdeasContent
import app.forkbook.ui.ask.IdeasPhase
import app.forkbook.ui.ask.IdeasUiState
import app.forkbook.ui.ask.WriteActions
import app.forkbook.ui.ask.WriteRecipeScreen
import app.forkbook.ui.ask.WriteUiState
import app.forkbook.ui.editor.EditorActions
import app.forkbook.ui.editor.EditorForm
import app.forkbook.ui.editor.EditorUiState
import app.forkbook.ui.editor.RecipeEditorScreen
import app.forkbook.ui.editor.ReviewState
import app.forkbook.ui.library.LibraryActions
import app.forkbook.ui.library.LibraryScreen
import app.forkbook.ui.library.LibraryUiState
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

/** Ideas and Write from the Ask bar (Phase 6.2): the offer, the Ideas sheet's states, the Write page and the written review. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class AskAiScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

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

    /** Few matches for the request: the offer comes first, as Forkcast's "Describe it to AI". */
    @Test fun libraryAskOffer() = capture("${name}_library_ask_offer") {
        val text = "650 kcal chicken thai"
        val ranked = AskRanking.rank(AskParser.parse(text), SampleRecipes.library, emptyList())
        LibraryScreen(
            LibraryUiState(query = LibraryQuery(text), recipes = ranked.recipes, ask = ranked, loaded = true),
            LibraryActions(),
            remember { SnackbarHostState() },
        )
    }

    private val aim = RecipeAim(MealTargets(kcalMax = 650.0, proteinMinG = 30.0))
    private val ideas = listOf(
        RecipeIdea("Thai basil chicken", "Lean chicken and lots of herbs, quick on a weeknight.", "Thai", 25, "thai basil chicken recipe"),
        RecipeIdea("Teriyaki salmon rice bowl", "A filling bowl with fish, rice and crisp vegetables.", "Japanese", 30, "teriyaki salmon bowl"),
        RecipeIdea("Chicken and broccoli stir-fry", "Mostly vegetables and lean meat, with a light sauce.", "Chinese", 20, "chicken broccoli stir fry"),
    )

    private fun ideasState(phase: IdeasPhase) = IdeasUiState("650 kcal, high protein, Asian", aim, "en", phase)

    @Composable
    private fun Sheet(phase: IdeasPhase) = Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { IdeasContent(ideasState(phase), IdeasActions()) }

    @Test fun ideas() = capture("${name}_ideas") { Sheet(IdeasPhase.Ready(ideas, "Gemini 3.5 Flash-Lite")) }

    @Test fun ideasAsking() {
        if (!phone) return
        capture("${name}_ideas_asking") { Sheet(IdeasPhase.Asking("Gemini 3.5 Flash-Lite")) }
    }

    @Test fun ideasFailed() {
        if (!phone) return
        capture("${name}_ideas_failed") { Sheet(IdeasPhase.Failed(AiError.QuotaExhausted(null), "Gemini 3.5 Flash-Lite")) }
    }

    @Test fun ideasWithoutAi() {
        if (!phone) return
        capture("${name}_ideas_no_ai") { Sheet(IdeasPhase.NotReady(off = false)) }
    }

    @Test fun write() = capture("${name}_write") {
        WriteRecipeScreen(WriteUiState(loaded = true, text = "650 kcal chicken dinner, Asian flavors", hasProfile = true), WriteActions())
    }

    private val written = RecipeDraft(
        title = "Thai basil chicken",
        description = "A quick stir-fry with lots of basil.",
        servings = 2.0,
        prepMin = 10,
        cookMin = 12,
        cuisine = "Thai",
        ingredients = listOf(
            DraftIngredient("400 g chicken thighs, sliced", aiName = "chicken, thigh", aiGrams = 400.0),
            DraftIngredient("2 tbsp vegetable oil", aiName = "oil, vegetable", aiGrams = 28.0),
            DraftIngredient("300 g cooked jasmine rice", aiName = "rice, white, cooked", aiGrams = 300.0),
        ),
        steps = listOf(DraftStep("Stir-fry the chicken."), DraftStep("Add the basil and serve over the rice.")),
        origin = Origin.AI_GENERATED,
        aim = aim,
        aiService = "Gemini 3.5 Flash-Lite",
        userText = "Thai basil chicken. Lean chicken and lots of herbs, quick on a weeknight.",
    )

    @Composable
    private fun WrittenReview(draft: RecipeDraft, check: AimCheck) {
        var n = 0
        val recipe = DraftRecipes.toRecipe(draft) { it }.let { r ->
            r.copy(ingredients = r.ingredients.map { it.copy(id = "row${n++}") }, steps = r.steps.map { it.copy(id = "row${n++}") })
        }
        val form = EditorForm.from(recipe, Locale.US) { "new${n++}" }
        RecipeEditorScreen(
            EditorUiState(loaded = true, isNew = true, form = form, review = ReviewState.of("j", draft, null, recipe), aimCheck = check),
            EditorActions(),
            remember { SnackbarHostState() },
        )
    }

    private val over = AimCheck(listOf(AimMiss(NutrientKey.ENERGY_KCAL, 170.0)), sure = true, servingsThatFit = 3)

    @Test fun reviewWritten() = capture("${name}_review_written") { WrittenReview(written, over) }

    @Test fun reviewFitted() {
        if (!phone) return
        val fitted = written.copy(
            servings = 3.0,
            changes = listOf("400 g chicken thighs → 400 g chicken breast", "2 tbsp vegetable oil → 1 tbsp vegetable oil", "2 servings → 3 servings"),
        )
        capture("${name}_review_fitted") { WrittenReview(fitted, AimCheck(emptyList(), sure = true, servingsThatFit = null)) }
    }

    @Test fun largeText() {
        if (!phone) return
        capture("${name}_ideas_font200", fontScale = 2f) { Sheet(IdeasPhase.Ready(ideas, "Gemini 3.5 Flash-Lite")) }
        capture("${name}_review_written_font200", fontScale = 2f) { WrittenReview(written, over) }
        capture("${name}_write_font200", fontScale = 2f) {
            WriteRecipeScreen(WriteUiState(loaded = true, text = "650 kcal chicken dinner, Asian flavors", hasProfile = true), WriteActions())
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
