package app.forkbook.ui.settings

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.R
import app.forkbook.core.model.MealTargetWords
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** SET-5: Forkcast's Daily targets, for what Ask's words mean. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class MealTargetsTest {

    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun aTargetIsSetInItsDialog() {
        val set = mutableListOf<Pair<TargetWord, Double?>>()
        compose.setContent { ForkbookTheme { MealTargetsScreen(MealTargetWords(), { word, amount -> set += word to amount }, {}) } }
        compose.onNodeWithText(context.getString(R.string.targets_word_light)).performClick()
        // Reset shows only on a custom target.
        compose.onAllNodesWithText(context.getString(R.string.targets_reset)).assertCountEquals(0)
        compose.onNode(hasSetTextAction()).performTextReplacement("450")
        compose.onNodeWithText(context.getString(R.string.targets_save)).performClick()
        assertThat(set).containsExactly(TargetWord.LIGHT to 450.0)
    }

    @Test fun aCustomTargetShowsTheChipAndItsDefault() {
        compose.setContent { ForkbookTheme { MealTargetsScreen(MealTargetWords(lightKcal = 450.0), { _, _ -> }, {}) } }
        compose.onNodeWithText(context.getString(R.string.targets_custom)).assertIsDisplayed()
        // "Energy · Limit · Default 500 kcal", however the number and unit are spaced.
        compose.onNodeWithText(context.getString(R.string.targets_default, ""), substring = true).assertTextContains("500", substring = true)
    }

    @Test fun aCustomTargetResets() {
        val set = mutableListOf<Pair<TargetWord, Double?>>()
        compose.setContent { ForkbookTheme { MealTargetsScreen(MealTargetWords(quickMinutes = 20), { word, amount -> set += word to amount }, {}) } }
        compose.onNodeWithText(context.getString(R.string.targets_word_quick)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.targets_reset)).performClick()
        assertThat(set).containsExactly(TargetWord.QUICK to null)
    }

    @Test fun wordsSetAndResetTheirOwnNumber() {
        val words = TargetWord.HIGH_PROTEIN.set(MealTargetWords(), 40.0)
        assertThat(words.highProtein).isEqualTo(40.0)
        assertThat(TargetWord.HIGH_PROTEIN.isCustom(words)).isTrue()
        assertThat(TargetWord.HIGH_PROTEIN.set(words, null)).isEqualTo(MealTargetWords())
        assertThat(TargetWord.QUICK.set(MealTargetWords(), 19.6).quickMinutes).isEqualTo(20)
    }
}
