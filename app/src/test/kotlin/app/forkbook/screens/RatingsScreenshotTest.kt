package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Rating
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.UnitSystem
import app.forkbook.core.network.ai.AiError
import app.forkbook.ui.cooking.CookingActions
import app.forkbook.ui.cooking.CookingScreen
import app.forkbook.ui.cooking.CookingUiState
import app.forkbook.ui.cooking.CookingViewModel
import app.forkbook.ui.detail.AiMatchUi
import app.forkbook.ui.detail.Versions
import app.forkbook.ui.nutrition.NutritionBasis
import app.forkbook.ui.nutrition.NutritionPanel
import app.forkbook.ui.recipe.RatingChips
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phase 10.1: the rating after cooking and on the page, a recipe's versions, and "Let AI match the rest". */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class RatingsScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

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

    private val original = RecipeSummary(
        id = "o", title = "Chickpea curry", coverImagePath = null, origin = Origin.MANUAL, sourcePlatform = null, isFavorite = false,
        personalOnly = false, totalMin = 40, servings = 4.0, cuisine = null, createdAt = 0, lastCookedAt = null,
        kcalPerServing = 610.0, proteinGPerServing = 19.0, nutritionStatus = NutritionStatus.CALCULATED,
    )
    private val protein = original.copy(
        id = "p", title = "Chickpea curry with chicken", origin = Origin.AI_ADAPTED, kcalPerServing = 540.0, proteinGPerServing = 41.0,
        nutritionStatus = NutritionStatus.PARTIAL,
    )
    private val lighter = SampleRecipes.curry.copy(id = "l", parentRecipeId = "o", rating = Rating.LIKED)

    @Composable
    private fun PageEnd() = Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            RatingChips(lighter.rating, {})
            Versions(lighter, listOf(original, protein), {}, {})
        }
    }

    @Composable
    private fun Panel(ai: AiMatchUi) = Surface(color = MaterialTheme.colorScheme.background) {
        NutritionPanel(SampleRecipes.curryNutrition, NutritionBasis.SERVING, {}, {}, Modifier.padding(16.dp), aiMatch = ai)
    }

    @Composable
    private fun Finished() = CookingScreen(
        CookingUiState(
            loaded = true,
            recipe = lighter,
            content = CookingViewModel.build(lighter, 4.0, UnitSystem.METRIC),
            servings = 4.0,
            page = lighter.steps.size + 1,
            finished = true,
        ),
        CookingActions(),
        ringProblem = null,
    )

    @Test fun versions() = capture("${name}_recipe_versions") { PageEnd() }

    @Test fun cookingRated() = capture("${name}_cooking_rated") { Finished() }

    @Test fun matchFailed() = capture("${name}_nutrition_ai_failed") { Panel(AiMatchUi(failure = AiMatchUi.Failure(AiError.Network(), "Gemini"))) }

    @Test fun largeText() {
        if (!phone) return
        capture("${name}_recipe_versions_font200", fontScale = 2f) { PageEnd() }
        capture("${name}_cooking_rated_font200", fontScale = 2f) { Finished() }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
