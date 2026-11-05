package app.forkbook.ui.legal

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** FIRST-1: two required confirmations, Decline closes, and one acceptance per phone. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AgreementScreenTest {

    @get:Rule val compose = createComposeRule()

    @Test fun agreeNeedsBothConfirmations() {
        var accepted = 0
        compose.setContent { ForkbookTheme { AgreementScreen(onAccept = { accepted++ }, onDecline = {}) } }
        compose.onNodeWithText("In short").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("3. Recipes, allergens, and food safety").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("11. General").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("agree").assertIsNotEnabled()
        compose.onNodeWithText("I am 18 or older").performClick()
        compose.onNodeWithTag("agree").assertIsNotEnabled()
        compose.onNodeWithText("I have read and agree to the Terms of Use and Disclaimer").performClick()
        compose.onNodeWithText("Check both boxes to continue.").assertDoesNotExist()
        compose.onNodeWithTag("agree").assertIsEnabled().performClick()
        assertThat(accepted).isEqualTo(1)
    }

    @Test fun declineAsksThenCloses() {
        var declined = false
        compose.setContent { ForkbookTheme { AgreementScreen(onAccept = {}, onDecline = { declined = true }) } }
        compose.onNodeWithText("Decline").performClick()
        compose.onNodeWithText("Back to the terms").performClick()
        assertThat(declined).isFalse()
        compose.onNodeWithText("Decline").performClick()
        compose.onNodeWithText("Close Forkbook").performClick()
        assertThat(declined).isTrue()
    }

    /** Once accepted on a phone, a newer version never asks again (owner, 2026-11-03). */
    @Test fun acceptedOnceIsEnough() {
        assertThat(Agreement.needsAcceptance(acceptedVersion = null)).isTrue()
        assertThat(Agreement.needsAcceptance(acceptedVersion = 1)).isFalse()
        assertThat(Agreement.needsAcceptance(acceptedVersion = Agreement.VERSION)).isFalse()
    }
}
