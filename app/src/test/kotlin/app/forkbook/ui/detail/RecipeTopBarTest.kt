package app.forkbook.ui.detail

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.screens.SampleRecipes
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The recipe page's top bar (8.13, 8.14): pin, star and Share, with Share no longer in ⋮. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w320dp-h640dp-port-xxhdpi", fontScale = 2f)
class RecipeTopBarTest {
    @get:Rule val compose = createComposeRule()

    @Test fun shareIsInTheBarNotInTheMenuEvenNarrowAndAt200Percent() {
        var shared = 0
        compose.setContent {
            ForkbookTheme {
                RecipeDetailScreen(DetailUiState(loaded = true, recipe = SampleRecipes.curry), DetailActions(onBack = {}, onShare = { shared++ }))
            }
        }
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        compose.onNodeWithContentDescription("Pin to top").assertIsDisplayed()
        compose.onNodeWithContentDescription("favorites", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("More options").assertIsDisplayed()
        compose.onNodeWithContentDescription("Share recipe").assertIsDisplayed().performClick()
        assertThat(shared).isEqualTo(1)

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Duplicate").assertIsDisplayed()
        compose.onNodeWithText("Share…").assertDoesNotExist()
        compose.onNodeWithText("Share").assertDoesNotExist()
    }
}
