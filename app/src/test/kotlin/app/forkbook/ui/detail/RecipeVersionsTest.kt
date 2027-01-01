package app.forkbook.ui.detail

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Rating
import app.forkbook.core.model.RecipeSummary
import app.forkbook.screens.SampleRecipes
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The recipe page's rating (LIB-9), versions (LIB-17) and "Let AI match the rest" (NUT-9). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class RecipeVersionsTest {

    @get:Rule val compose = createComposeRule()

    private val lighter = RecipeSummary(
        id = "light", title = "Lighter curry", coverImagePath = null, origin = Origin.AI_ADAPTED, sourcePlatform = null, isFavorite = false,
        personalOnly = false, totalMin = 30, servings = 4.0, cuisine = null, createdAt = 0, lastCookedAt = null,
        kcalPerServing = 420.0, proteinGPerServing = 32.0, nutritionStatus = NutritionStatus.CALCULATED,
    )

    @Test fun versionsOpenAndALighterOneIsATapAway() {
        var opened: String? = null
        var adapting = false
        var rated: Rating? = null
        compose.setContent {
            ForkbookTheme {
                RecipeDetailScreen(
                    DetailUiState(loaded = true, recipe = SampleRecipes.curry, versions = listOf(lighter)),
                    DetailActions(onOpenVersion = { opened = it }, onLighter = { adapting = true }, onRate = { rated = it }),
                )
            }
        }
        compose.onNodeWithText("AI-adapted · 420", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Lighter curry").performClick()
        assertThat(opened).isEqualTo("light")
        compose.onNodeWithText("Make a lighter version").performScrollTo().performClick()
        assertThat(adapting).isTrue()
        compose.onNodeWithText("Loved it").performScrollTo().performClick()
        assertThat(rated).isEqualTo(Rating.LOVED)
    }

    @Test fun aPartialRecipeOffersTheAi() {
        var asked = false
        compose.setContent {
            ForkbookTheme {
                RecipeDetailScreen(
                    DetailUiState(loaded = true, recipe = SampleRecipes.curryMatched, nutrition = SampleRecipes.curryNutrition),
                    DetailActions(onAiMatch = { asked = true }),
                )
            }
        }
        compose.onNodeWithText("Let AI match the rest").performScrollTo().performClick()
        assertThat(asked).isTrue()
    }
}
