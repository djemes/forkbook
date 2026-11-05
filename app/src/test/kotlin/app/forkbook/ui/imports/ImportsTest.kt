package app.forkbook.ui.imports

import app.forkbook.core.data.recipe.DraftRecipes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.AttemptRecord
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportPhase
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.TierLabel
import app.forkbook.core.network.ai.AiError
import app.forkbook.ui.editor.ReviewGap
import app.forkbook.ui.editor.ReviewState
import app.forkbook.ui.help.HelpEntry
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
        assertThat(ImportStage.of(job(ImportStatus.QUEUED, nextTryAt = 9L))).isEqualTo(ImportStage.TryingAgain(1, 3, 9L, null))
        assertThat(ImportStage.of(job(ImportStatus.READY_FOR_REVIEW))).isEqualTo(ImportStage.Ready)
        assertThat(ImportStage.of(job(ImportStatus.NEEDS_INPUT, ImportProblem.CAPTION_HIDDEN))).isEqualTo(ImportStage.NeedsText(ImportProblem.CAPTION_HIDDEN))
        assertThat(ImportStage.of(job(ImportStatus.FAILED, ImportProblem.REFUSED))).isEqualTo(ImportStage.Failed(ImportProblem.REFUSED))
    }

    @Test fun everyProblemHasHelp() {
        val failed = job(ImportStatus.FAILED)
        ImportProblem.entries.forEach { assertThat(failed.help(it)).isNotNull() }
        // An AI failure's Help follows its error.
        assertThat(failed.copy(aiError = "QuotaExhausted").help(ImportProblem.AI_FAILED)).isEqualTo(HelpEntry.AI_LIMITS)
        assertThat(failed.copy(aiError = "Timeout").help(ImportProblem.AI_FAILED)).isEqualTo(HelpEntry.AI_CONNECTION)
        assertThat(failed.help(ImportProblem.STOPPED)).isEqualTo(HelpEntry.IMPORT_STOPPED)
    }

    // ---- AI steps, Forkcast's stages

    private fun attempt(service: String, result: String = AttemptRecord.OK, at: Long = 10L) = AttemptRecord(at, "id-$service", service, "m", 1500, result)

    private fun aiJob(status: ImportStatus, phase: ImportPhase? = null, attempts: List<AttemptRecord> = emptyList(), active: String? = null) =
        job(status).copy(aiStep = AiStep.PARSE_PAGE, phase = phase, attempts = attempts, activeService = active, phaseSince = 5L, runStartedAt = 0L)

    @Test fun anAiRunGoesThroughItsSteps() {
        assertThat(ImportStage.of(aiJob(ImportStatus.QUEUED))).isEqualTo(ImportStage.Starting)
        assertThat(ImportStage.of(aiJob(ImportStatus.FETCHING, ImportPhase.SENDING, active = "Gemini")))
            .isEqualTo(ImportStage.Asking("Gemini", sent = false, sinceMs = 5L, after = null))
        assertThat(ImportStage.of(aiJob(ImportStatus.FETCHING, ImportPhase.WAITING, active = "Gemini")).step).isEqualTo(2)
        assertThat(ImportStage.of(aiJob(ImportStatus.FETCHING, ImportPhase.MATCHING))).isEqualTo(ImportStage.Matching)
        assertThat(ImportStage.of(aiJob(ImportStatus.FETCHING))).isEqualTo(ImportStage.Working)
    }

    @Test fun aServiceThatFailedEarlierInTheTryIsNamed() {
        val busy = attempt("Gemini", "RateLimited")
        val stage = ImportStage.of(aiJob(ImportStatus.FETCHING, ImportPhase.SENDING, listOf(busy), active = "Claude"))
        assertThat((stage as ImportStage.Asking).after).isEqualTo(busy)
    }

    @Test fun waitsSayWhatFailedAndWhen() {
        val busy = attempt("Gemini", "Timeout")
        val retry = aiJob(ImportStatus.QUEUED, attempts = listOf(busy)).copy(nextTryAt = 99L)
        assertThat(ImportStage.of(retry)).isEqualTo(ImportStage.TryingAgain(1, 3, 99L, busy))
        val limit = aiJob(ImportStatus.WAITING_AI_QUOTA, attempts = listOf(attempt("Gemini", "QuotaExhausted"))).copy(nextTryAt = 500L)
        assertThat(ImportStage.of(limit)).isInstanceOf(ImportStage.LimitWaiting::class.java)
        // A failure lists what this run tried, not what an earlier one did.
        val failed = aiJob(ImportStatus.FAILED, attempts = listOf(attempt("Old", at = -5L), busy)).copy(problem = ImportProblem.AI_FAILED)
        assertThat((ImportStage.of(failed) as ImportStage.Failed).tried).containsExactly(busy)
    }

    @Test fun storedCodesComeBackAsTheirErrors() {
        assertThat(aiErrorFromCode("InvalidKey", null)).isInstanceOf(AiError.InvalidKey::class.java)
        assertThat(aiErrorFromCode("Server", "Provider error 503")).isInstanceOf(AiError.Server::class.java)
        assertThat((aiErrorFromCode("Server", "Provider error 503") as AiError.Server).code).isEqualTo(503)
        assertThat(aiErrorFromCode("NoService", null)).isNull()
        assertThat(aiErrorFromCode("something new", null)).isInstanceOf(AiError.BadResponse::class.java)
    }

    @Test fun anAiFailureSaysWhoAndOffersForkcastsActions() {
        var retried = false
        var other: String? = null
        val failed = aiJob(ImportStatus.FAILED, attempts = listOf(attempt("Gemini 3.5 Flash-Lite", "ContentRefused").copy(serviceId = "a")))
            .copy(problem = ImportProblem.AI_FAILED, aiError = "ContentRefused", aiErrorService = "Gemini 3.5 Flash-Lite")
        val services = listOf(
            AiProfile("a", "Gemini 3.5 Flash-Lite", ProviderId.GEMINI, "m", null, TierLabel.FREE, 0, true, false, null),
            AiProfile("b", "Claude Haiku 5.5", ProviderId.CLAUDE, "m", null, TierLabel.PAID, 1, true, false, null),
        )
        compose.setContent {
            ForkbookTheme {
                ImportsScreen(listOf(failed), {}, ImportActions(onRetry = { retried = true }, onRetryWith = { _, s -> other = s }), ai = ImportAiState(services))
            }
        }
        compose.onNodeWithText("Couldn't read the recipe").assertIsDisplayed()
        compose.onNodeWithText("Gemini 3.5 Flash-Lite declined this request.").assertIsDisplayed()
        compose.onNodeWithText("What was tried").assertIsDisplayed()
        compose.onNodeWithText("Retry now").performScrollTo().performClick()
        assertThat(retried).isTrue()
        compose.onNodeWithText("Try with another AI service").performScrollTo().performClick()
        compose.onAllNodesWithText("Retry now").onLast().performClick()
        assertThat(other).isEqualTo("b")
        // A page's text can't go to review as it is: paste or open it instead.
        compose.onNodeWithText("Paste the recipe").performScrollTo().assertIsDisplayed()
    }

    @Test fun detailsListEveryRequest() {
        val failed = aiJob(ImportStatus.FAILED, attempts = listOf(attempt("Gemini", "Timeout"), attempt("Claude", "Server").copy(httpStatus = 529)))
            .copy(problem = ImportProblem.AI_FAILED, aiError = "Server")
        compose.setContent { ForkbookTheme { ImportsScreen(listOf(failed), {}, ImportActions()) } }
        compose.onNodeWithText("Details").performScrollTo().performClick()
        compose.onNodeWithText("Requests, newest first").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("HTTP 529").performScrollTo().assertIsDisplayed()
    }

    @Test fun anImportWaitingForPermissionAsksForIt() {
        var allowed: String? = null
        val waiting = job(ImportStatus.NEEDS_INPUT, ImportProblem.AI_NEEDS_PERMISSION).copy(aiStep = AiStep.PARSE_TEXT, aiErrorService = "Gemini 3.5 Flash-Lite")
        compose.setContent { ForkbookTheme { ImportsScreen(listOf(waiting), {}, ImportActions(onAllow = { allowed = it })) } }
        compose.onNodeWithText("Waiting for your permission").assertIsDisplayed()
        compose.onNodeWithText("Review without AI").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Allow and continue").performScrollTo().performClick()
        assertThat(allowed).isEqualTo("j")
    }

    @Test fun anAiReadImportIsMarkedForReview() {
        val ready = job(ImportStatus.READY_FOR_REVIEW, draft = RecipeDraft(title = "Soup", aiService = "Gemini 3.5 Flash-Lite"))
        compose.setContent { ForkbookTheme { ImportsScreen(listOf(ready), {}, ImportActions()) } }
        compose.onNodeWithText("AI·review").assertIsDisplayed()
        compose.onNodeWithText("Read by Gemini 3.5 Flash-Lite. Check it against the source before you save.").assertIsDisplayed()
    }

    @Test fun theFullRecipeSearchUsesTheAisQuery() {
        val post = job(ImportStatus.NEEDS_INPUT, draft = RecipeDraft(title = "So good!!", searchQuery = "ana miso ramen recipe"))
        assertThat(fullRecipeSearch(post)).isEqualTo("https://www.google.com/search?q=ana+miso+ramen+recipe")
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

    @Test fun theAisLinesAreMarkedAndItsHintsRideAlong() {
        val ai = draft.copy(
            ingredients = listOf(DraftIngredient("1 cup lentils", aiName = "lentils, raw", aiGrams = 190.0), DraftIngredient("1 tbsp oil", inferred = true)),
            steps = listOf(DraftStep("Simmer.", inferred = true)),
            aiService = "Gemini",
        )
        val recipe = DraftRecipes.toRecipe(ai) { it }
        assertThat(recipe.ingredients[0].aiName).isEqualTo("lentils, raw")
        assertThat(recipe.ingredients[0].aiGrams).isEqualTo(190.0)
        val review = ReviewState.of("j", ai, null, recipe)
        assertThat(review.aiRows).containsExactly(recipe.ingredients[1].id, "1 tbsp oil", recipe.steps[0].id, "Simmer.")
        // Kept as a draft, a line still as the AI wrote it keeps its mark and hint; a changed one doesn't.
        val edited = recipe.copy(ingredients = listOf(recipe.ingredients[0], recipe.ingredients[1].copy(originalText = "2 tbsp oil")))
        val kept = DraftRecipes.toDraft(edited, ai)
        assertThat(kept.ingredients[0].aiName).isEqualTo("lentils, raw")
        assertThat(kept.ingredients[1].inferred).isFalse()
        assertThat(kept.steps.single().inferred).isTrue()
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
