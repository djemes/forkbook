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
import app.forkbook.core.domain.nutrition.NutritionCalculator
import app.forkbook.core.model.AdaptGoal
import app.forkbook.core.model.AdaptPreset
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientValue
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeAim
import app.forkbook.core.model.RecipeDraft
import app.forkbook.ui.ask.AdaptActions
import app.forkbook.ui.ask.AdaptContent
import app.forkbook.ui.ask.AdaptUiState
import app.forkbook.ui.editor.EditorActions
import app.forkbook.ui.editor.EditorForm
import app.forkbook.ui.editor.EditorUiState
import app.forkbook.ui.editor.RecipeEditorScreen
import app.forkbook.ui.editor.ReviewState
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

/** Adapt (Phase 6.3): the sheet's states and an adapted recipe's review with its before → after. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class AdaptScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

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

    private val sheet = AdaptUiState("lasagna", "Weeknight lasagna", preset = AdaptPreset.USE_WHAT_I_HAVE, have = "cottage cheese, spinach")

    @Composable
    private fun Sheet(state: AdaptUiState) = Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { AdaptContent(state, AdaptActions()) }

    @Test fun adapt() = capture("${name}_adapt") { Sheet(sheet) }

    @Test fun adaptCalories() {
        if (!phone) return
        capture("${name}_adapt_calories") { Sheet(sheet.copy(preset = AdaptPreset.CALORIE_TARGET, kcal = 500.0)) }
    }

    @Test fun adaptWithoutAi() {
        if (!phone) return
        capture("${name}_adapt_no_ai") { Sheet(sheet.copy(hasProfile = false)) }
    }

    private val adapted = RecipeDraft(
        title = "Lighter weeknight lasagna",
        description = "The family lasagna with part-skim ricotta and more spinach.",
        servings = 6.0,
        totalMin = 80,
        cuisine = "Italian",
        ingredients = listOf(
            DraftIngredient("400 g part-skim ricotta", aiName = "ricotta, part skim", aiGrams = 400.0),
            DraftIngredient("300 g spinach", aiName = "spinach, raw", aiGrams = 300.0),
            DraftIngredient("250 g lasagna sheets", aiName = "pasta, dry", aiGrams = 250.0),
        ),
        steps = listOf(DraftStep("Layer the sheets, ricotta and spinach."), DraftStep("Bake for 40 minutes.")),
        origin = Origin.AI_ADAPTED,
        aiService = "Gemini 3.5 Flash-Lite",
        parentRecipeId = "lasagna",
        parentTitle = "Weeknight lasagna",
        adaptGoal = AdaptGoal(AdaptPreset.LIGHTER),
        changes = listOf("500 g whole-milk ricotta → 400 g part-skim ricotta", "Added 300 g spinach", "4 servings → 6 servings"),
    )

    private fun serving(kcal: Double, protein: Double, carbs: Double, fat: Double) = mapOf(
        NutrientKey.ENERGY_KCAL to kcal,
        NutrientKey.PROTEIN_G to protein,
        NutrientKey.CARBS_G to carbs,
        NutrientKey.FAT_G to fat,
    ).mapValues { (_, v) -> NutrientValue(v, NutritionStatus.CALCULATED, 1.0) }

    private val before = serving(720.0, 34.0, 58.0, 38.0)
    private val after = serving(480.0, 31.0, 44.0, 19.0)

    @Composable
    private fun AdaptedReview(draft: RecipeDraft, check: AimCheck? = null) {
        var n = 0
        val recipe = DraftRecipes.toRecipe(draft) { it }.let { r ->
            r.copy(ingredients = r.ingredients.map { it.copy(id = "row${n++}") }, steps = r.steps.map { it.copy(id = "row${n++}") })
        }
        val form = EditorForm.from(recipe, Locale.US) { "new${n++}" }
        val nutrition = NutritionCalculator.Result(after, after, emptyMap(), NutritionStatus.CALCULATED, 3, 0, 950.0, 950.0, 6.0)
        RecipeEditorScreen(
            EditorUiState(
                loaded = true,
                isNew = true,
                form = form,
                review = ReviewState.of("j", draft, null, recipe).copy(before = before),
                nutrition = nutrition,
                aimCheck = check,
            ),
            EditorActions(),
            remember { SnackbarHostState() },
        )
    }

    @Test fun reviewAdapted() = capture("${name}_review_adapted") { AdaptedReview(adapted) }

    @Test fun reviewAdaptedToCalories() {
        if (!phone) return
        val toTarget = adapted.copy(adaptGoal = AdaptGoal(AdaptPreset.CALORIE_TARGET), aim = RecipeAim(MealTargets(kcalMax = 500.0)))
        capture("${name}_review_adapted_calories") { AdaptedReview(toTarget, AimCheck(emptyList(), sure = true, servingsThatFit = null)) }
    }

    @Test fun largeText() {
        if (!phone) return
        capture("${name}_adapt_font200", fontScale = 2f) { Sheet(sheet) }
        capture("${name}_review_adapted_font200", fontScale = 2f) { AdaptedReview(adapted) }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
