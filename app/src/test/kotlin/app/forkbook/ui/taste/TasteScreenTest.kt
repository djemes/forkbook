package app.forkbook.ui.taste

import android.content.Context
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteOrigin
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteState
import app.forkbook.core.model.TasteSubject
import app.forkbook.testing.TestRepositories
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** "Your taste" on the real database (PLAN-16, PLAN-19). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class TasteScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var repos: TestRepositories
    private lateinit var viewModel: TasteViewModel

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
        repos = TestRepositories(context, db)
        viewModel = TasteViewModel(repos.taste)
    }

    @After fun tearDown() {
        viewModel.viewModelScope.cancel()
        db.close()
    }

    private fun show() = compose.setContent { ForkbookTheme { TasteRoute(onBack = {}, viewModel) } }

    private fun rules() = runBlocking { repos.taste.rules.first() }

    private fun until(check: () -> Boolean) = compose.waitUntil(TIMEOUT_MS) { check() }

    private fun waitFor(text: String) = until { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun anAllergenIsOneTapAndComesOffWithUndo() {
        show()
        waitFor("free of an allergen")
        compose.onNodeWithText("Peanuts").performClick()
        until { rules().singleOrNull() == TasteRule(TasteKind.NEVER, TasteSubject.FOOD, "#PEANUTS") }
        compose.waitForIdle()
        compose.onNodeWithText("Peanuts").performClick()
        until { rules().isEmpty() }
        waitFor("Undo")
        compose.onNodeWithText("Undo").performClick()
        until { rules().size == 1 }
    }

    @Test fun whatWasNoticedCanBeForgottenAndWhatWasSetStays() {
        runBlocking {
            repos.taste.set(TasteRule(TasteKind.LIKE, TasteSubject.CUISINE, "ITALIAN"))
            repos.taste.answer(TasteRule(TasteKind.DISLIKE, TasteSubject.FOOD, "#FISH", TasteOrigin.LEARNED, TasteState.SUGGESTED, 3), yes = true)
        }
        show()
        until { compose.onAllNodes(hasContentDescription("Remove Fish")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Forget what Forkbook noticed").performScrollTo().performClick()
        until { rules().map { it.value } == listOf("ITALIAN") }
        compose.onNodeWithContentDescription("Remove Italian").performScrollTo().performClick()
        until { rules().isEmpty() }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
