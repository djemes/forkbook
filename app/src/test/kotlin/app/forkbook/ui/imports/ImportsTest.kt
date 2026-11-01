package app.forkbook.ui.imports

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.ui.editor.DraftRecipes
import app.forkbook.ui.editor.ReviewGap
import app.forkbook.ui.editor.ReviewState
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ImportsTest {

    @get:Rule val compose = createComposeRule()

    private fun job(status: ImportStatus, problem: ImportProblem? = null, draft: RecipeDraft? = null, nextTryAt: Long? = null) =
        ImportJob("j", 0L, ImportKind.URL, "https://a.com/soup", status = status, problem = problem, draft = draft, tries = 1, nextTryAt = nextTryAt)

    @Test fun oneStatusAtATime() {
        assertThat(ImportStage.of(job(ImportStatus.QUEUED))).isEqualTo(ImportStage.Working)
        assertThat(ImportStage.of(job(ImportStatus.FETCHING))).isEqualTo(ImportStage.Working)
        assertThat(ImportStage.of(job(ImportStatus.WAITING_NETWORK))).isEqualTo(ImportStage.WaitingForConnection)
        assertThat(ImportStage.of(job(ImportStatus.QUEUED, nextTryAt = 9L))).isEqualTo(ImportStage.TryingAgain(1, 3, 9L))
        assertThat(ImportStage.of(job(ImportStatus.READY_FOR_REVIEW))).isEqualTo(ImportStage.Ready)
        assertThat(ImportStage.of(job(ImportStatus.NEEDS_INPUT, ImportProblem.CAPTION_HIDDEN))).isEqualTo(ImportStage.NeedsText(ImportProblem.CAPTION_HIDDEN))
        assertThat(ImportStage.of(job(ImportStatus.FAILED, ImportProblem.REFUSED))).isEqualTo(ImportStage.Failed(ImportProblem.REFUSED))
    }

    @Test fun everyProblemHasHelp() {
        ImportProblem.entries.forEach { assertThat(it.help()).isNotNull() }
    }

    @Test fun aReadyImportOpensReview() {
        var opened: String? = null
        val ready = job(ImportStatus.READY_FOR_REVIEW, draft = RecipeDraft(title = "Soup"))
        compose.setContent { ForkbookTheme { ImportsScreen(listOf(ready), {}, ImportActions(onReview = { opened = it })) } }
        compose.onNodeWithText("Soup").assertIsDisplayed()
        compose.onNodeWithText("Review").performClick()
        assertThat(opened).isEqualTo("j")
    }

    @Test fun aHiddenCaptionCanBePastedAndIsHonestAboutWhy() {
        var pasted: String? = null
        compose.setContent {
            ForkbookTheme {
                ImportsScreen(listOf(job(ImportStatus.NEEDS_INPUT, ImportProblem.CAPTION_HIDDEN)), {}, ImportActions(onProvideText = { _, text -> pasted = text }))
            }
        }
        compose.onNodeWithText("Instagram hid the caption").assertIsDisplayed()
        compose.onNodeWithText("Paste the caption").performClick()
        compose.onNodeWithText("Text").performTextInput("1 cup flour")
        compose.onNodeWithText("Import").performClick()
        assertThat(pasted).isEqualTo("1 cup flour")
    }

    @Test fun aFailureOffersItsFixes() {
        var retried = false
        compose.setContent {
            ForkbookTheme { ImportsScreen(listOf(job(ImportStatus.FAILED, ImportProblem.UNREACHABLE)), {}, ImportActions(onRetry = { retried = true })) }
        }
        compose.onNodeWithText("Couldn't reach the site").assertIsDisplayed()
        compose.onNodeWithText("Discard").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Retry now").performClick()
        assertThat(retried).isTrue()
    }

    @Test fun anEmptyQueueSaysHowToFillIt() {
        compose.setContent { ForkbookTheme { ImportsScreen(emptyList(), {}, ImportActions()) } }
        compose.onNodeWithText("Nothing here. Share a link from any app, or tap Add in the Library.").assertIsDisplayed()
    }

    @Test fun theFullRecipeSearchUsesThePostsWords() {
        val post = job(ImportStatus.NEEDS_INPUT, draft = RecipeDraft(title = "Lemon pasta", author = "ana"))
        assertThat(fullRecipeSearch(post)).isEqualTo("https://www.google.com/search?q=Lemon+pasta+ana+recipe")
    }

    private val draft = RecipeDraft(
        title = "Soup",
        description = "Warm.",
        servings = 4.0,
        prepMin = 10,
        cookMin = 20,
        keywords = listOf("easy"),
        ingredients = listOf(DraftIngredient("1 cup lentils", "Soup")),
        steps = listOf(DraftStep("Simmer.", "Cook")),
        coverPath = "covers/a.jpg",
        author = "Ana",
        siteName = "Kitchen",
        sourceUrl = "https://a.com/soup",
        platform = SourcePlatform.WEB,
        statedNutritionJson = """{"ENERGY_KCAL":230}""",
    )

    @Test fun aDraftBecomesARecipeWithItsSource() {
        val recipe = DraftRecipes.toRecipe(draft) { it }
        assertThat(recipe.title).isEqualTo("Soup")
        assertThat(recipe.origin).isEqualTo(Origin.IMPORTED_WEB)
        assertThat(recipe.source.url).isEqualTo("https://a.com/soup")
        assertThat(recipe.source.name).isEqualTo("Kitchen")
        assertThat(recipe.source.author).isEqualTo("Ana")
        assertThat(recipe.statedNutritionJson).isEqualTo("""{"ENERGY_KCAL":230}""")
        assertThat(recipe.totalMin).isEqualTo(30)
        assertThat(recipe.totalMinIsManual).isFalse()
        assertThat(recipe.coverImagePath).isEqualTo("covers/a.jpg")
        assertThat(recipe.ingredients.single().groupLabel).isEqualTo("Soup")
        assertThat(recipe.steps.single().sectionLabel).isEqualTo("Cook")
        assertThat(recipe.tags.single().name).isEqualTo("easy")
        assertThat(RecipeRules.problems(recipe)).isEmpty()
    }

    @Test fun thePostThatLedHereJoinsTheNotes() {
        val recipe = DraftRecipes.toRecipe(draft.copy(notes = "Mine.", foundFrom = "https://t.co/x")) { "Found from $it" }
        assertThat(recipe.notes).isEqualTo("Mine.\nFound from https://t.co/x")
    }

    @Test fun socialPostsArentWebImports() {
        assertThat(DraftRecipes.toRecipe(draft.copy(platform = SourcePlatform.TIKTOK)) { it }.origin).isEqualTo(Origin.IMPORTED_SOCIAL)
    }

    @Test fun whatsMissingIsSaid() {
        val gaps = ReviewState.of("j", RecipeDraft(title = "Soup"), null).gaps
        assertThat(gaps).containsExactly(ReviewGap.SERVINGS, ReviewGap.INGREDIENTS, ReviewGap.STEPS, ReviewGap.TIME)
        assertThat(ReviewState.of("j", draft, null).gaps).isEmpty()
    }

    @Test fun aDraftsEditsGoBackIntoIt() {
        val recipe = DraftRecipes.toRecipe(draft) { it }.copy(title = "Better soup", servings = 6.0)
        val kept = DraftRecipes.toDraft(recipe, draft)
        assertThat(kept.title).isEqualTo("Better soup")
        assertThat(kept.servings).isEqualTo(6.0)
        assertThat(kept.sourceUrl).isEqualTo("https://a.com/soup")
        assertThat(kept.ingredients).isEqualTo(draft.ingredients)
    }
}
