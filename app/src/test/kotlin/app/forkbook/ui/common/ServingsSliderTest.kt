package app.forkbook.ui.common

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The servings slider (Phase 4.6), after Forkcast's `PortionSliderTest`: headline, labels, Custom…, TalkBack. Set up
 * as Forkcast's is, on Robolectric's default screen: with the `w411dp-h891dp` qualifier, Compose never goes idle once
 * the Custom… dialog opens. VERIFY: why a dialog window stays busy under that qualifier.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class ServingsSliderTest {

    @get:Rule val compose = createComposeRule()

    private var servings by mutableDoubleStateOf(4.0)

    private fun show() = compose.setContent { ForkbookTheme { ServingsSlider(servings, written = 4.0, onChange = { servings = it }) } }

    private fun spoken(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    @Test fun headlineAndTalkBackFollowTheServings() {
        show()
        compose.onNodeWithText("4 servings").assertExists()
        compose.onNodeWithContentDescription("Servings").assert(spoken("4 servings"))
        servings = 12.0
        compose.onNodeWithText("12 servings · 3×").assertExists()
        compose.onNodeWithContentDescription("Servings").assert(spoken("12 servings"))
    }

    @Test fun labelsJumpAdjustStepsAndResetGoesBackToTheRecipe() {
        show()
        compose.onNodeWithText("12").performClick()
        assertThat(servings).isEqualTo(12.0)
        compose.onNodeWithText("1").performClick()
        assertThat(servings).isEqualTo(1.0)
        // Adjust gestures and volume keys set the next stop's index: 1 2 3 | 4 | 6 8 12.
        compose.onNodeWithContentDescription("Servings").performSemanticsAction(SemanticsActions.SetProgress) { it(4f) }
        assertThat(servings).isEqualTo(6.0)
        val actions = compose.onNodeWithContentDescription("Servings").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle { actions.single { it.label == "Back to the recipe’s servings" }.action() }
        assertThat(servings).isEqualTo(4.0)
    }

    @Test fun customSitsInTheHeadlineRowWithItsOwnLabel() {
        show()
        val headline = compose.onNodeWithText("4 servings", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val custom = compose.onNodeWithContentDescription("Custom number of servings").assertHasClickAction().fetchSemanticsNode().boundsInRoot
        assertThat(custom.left).isAtLeast(headline.right)
        assertThat(custom.top).isLessThan(headline.bottom)
        assertThat(custom.bottom).isGreaterThan(headline.top)
        assertThat(custom.height).isAtLeast(48f * compose.density.density - 0.5f)
    }

    @Test fun customTakesAnyNumberInRange() {
        show()
        compose.onNodeWithContentDescription("Custom number of servings").performClick()
        compose.onNodeWithText("Custom servings").assertExists()
        val field = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
        field.performTextReplacement("1000")
        compose.onNodeWithText("OK").assertIsNotEnabled()
        field.performTextReplacement("5")
        compose.onNodeWithText("OK").performClick()
        assertThat(servings).isEqualTo(5.0)
        compose.onNodeWithText("5 servings · 1¼×").assertExists()
    }
}
