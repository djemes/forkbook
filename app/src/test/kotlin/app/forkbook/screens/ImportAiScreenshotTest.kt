package app.forkbook.screens

import app.forkbook.core.data.recipe.DraftRecipes
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.ai.BackupOffer
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.AttemptRecord
import app.forkbook.core.model.DraftField
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.ImportJob
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportPhase
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.TierLabel
import app.forkbook.ui.editor.EditorActions
import app.forkbook.ui.editor.EditorForm
import app.forkbook.ui.editor.EditorUiState
import app.forkbook.ui.editor.RecipeEditorScreen
import app.forkbook.ui.editor.ReviewState
import app.forkbook.ui.imports.ImportActions
import app.forkbook.ui.imports.ImportAiState
import app.forkbook.ui.imports.ImportsScreen
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.TimeZone

/** AI in link imports (Phase 5.2): the status card's states and the AI-read review, on every size and theme. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ImportAiScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    // "Next try at 14:00" reads the same on every machine.
    private val zone: TimeZone = TimeZone.getDefault()

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After fun restoreZone() = TimeZone.setDefault(zone)

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"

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

    private fun attempt(service: String, result: String, model: String = "gemini-3.5-flash-lite") =
        AttemptRecord(STARTED, "id-$service", service, model, DURATION, result, httpStatus = if (result == "OK") null else STATUS_429)

    private fun job(id: String, status: ImportStatus, step: AiStep = AiStep.PARSE_PAGE) = ImportJob(
        id = id, createdAt = STARTED, kind = ImportKind.URL, input = "https://example.com/grandmas-carrot-cake", status = status,
        aiStep = step, runStartedAt = STARTED, tries = 1,
        draft = RecipeDraft(title = "Grandma's carrot cake", siteName = "Example Kitchen"),
    )

    private val services = ImportAiState(
        services = listOf(
            AiProfile("a", "Gemini 3.5 Flash-Lite", ProviderId.GEMINI, "gemini-3.5-flash-lite", null, TierLabel.FREE, 0, true, false, null),
            AiProfile("b", "Claude Haiku 5.5", ProviderId.CLAUDE, "claude-haiku-5-5", null, TierLabel.PAID, 1, true, false, null),
        ),
    )

    private val working = listOf(
        job("a", ImportStatus.FETCHING).copy(phase = ImportPhase.WAITING, activeService = "Gemini 3.5 Flash-Lite"),
        job("b", ImportStatus.QUEUED).copy(nextTryAt = NEXT_TRY, attempts = listOf(attempt("Gemini 3.5 Flash-Lite", "Timeout"))),
        job("c", ImportStatus.WAITING_AI_QUOTA, AiStep.PARSE_CAPTION).copy(nextTryAt = RESET, attempts = listOf(attempt("Gemini 3.5 Flash-Lite", "QuotaExhausted"))),
    )

    private val stopped = listOf(
        job("a", ImportStatus.FAILED).copy(
            problem = ImportProblem.AI_FAILED,
            aiError = "ContentRefused",
            aiErrorService = "Claude Haiku 5.5",
            attempts = listOf(attempt("Gemini 3.5 Flash-Lite", "QuotaExhausted"), attempt("Claude Haiku 5.5", "ContentRefused", "claude-haiku-5-5")),
        ),
        job("b", ImportStatus.NEEDS_INPUT, AiStep.PARSE_TEXT).copy(problem = ImportProblem.AI_NEEDS_PERMISSION, aiErrorService = "Gemini 3.5 Flash-Lite"),
        job("c", ImportStatus.READY_FOR_REVIEW).copy(draft = RecipeDraft(title = "Grandma's carrot cake", aiService = "Gemini 3.5 Flash-Lite")),
    )

    @Test fun importsAiWorking() = capture("${name}_imports_ai_working") { ImportsScreen(working, {}, ImportActions(), ai = services) }

    @Test fun importsAiStopped() = capture("${name}_imports_ai_stopped") {
        ImportsScreen(stopped, {}, ImportActions(), ai = services.copy(backupOffer = BackupOffer("a", "Gemini 3.5 Flash-Lite", "gemini-3.8-flash", "Gemini 3.8 Flash")))
    }

    private val aiDraft = RecipeDraft(
        title = "Garlic butter noodles",
        servings = 2.0,
        ingredients = listOf(
            DraftIngredient("200 g noodles"),
            DraftIngredient("4 cloves garlic"),
            DraftIngredient("2 tbsp butter"),
            DraftIngredient("1 tbsp soy sauce", inferred = true),
        ),
        steps = listOf(DraftStep("Boil the noodles.", inferred = true), DraftStep("Melt the butter with the garlic, then toss the noodles in it.")),
        author = "ana.cooks",
        sourceUrl = "https://www.tiktok.com/@ana.cooks/video/1",
        platform = SourcePlatform.TIKTOK,
        aiService = "Gemini 3.5 Flash-Lite",
        aiFilled = listOf(DraftField.SERVINGS),
        userText = "Garlic noodles!! 200g noodles, 4 cloves garlic, 2 tbsp butter. So good",
    )

    @Composable
    private fun AiReview(correcting: ImportJob? = null) {
        var n = 0
        val recipe = DraftRecipes.toRecipe(aiDraft) { it }.let { r ->
            r.copy(ingredients = r.ingredients.map { it.copy(id = "row${n++}") }, steps = r.steps.map { it.copy(id = "row${n++}") })
        }
        val form = EditorForm.from(recipe, Locale.US) { "new${n++}" }
        RecipeEditorScreen(
            EditorUiState(loaded = true, isNew = true, form = form, review = ReviewState.of("j", aiDraft, null, recipe), correcting = correcting),
            EditorActions(),
            remember { SnackbarHostState() },
            ai = services,
        )
    }

    @Test fun reviewAi() = capture("${name}_review_ai") { AiReview() }

    @Test fun reviewCorrecting() = capture("${name}_review_correcting") {
        AiReview(job("j", ImportStatus.FETCHING, AiStep.CORRECT).copy(phase = ImportPhase.SENDING, activeService = "Gemini 3.5 Flash-Lite"))
    }

    @Test fun importsAiLargeText() {
        if (size != ScreensScreenshotTest.ScreenSize.PHONE) return
        capture("${name}_imports_ai_font200", fontScale = 2f) { ImportsScreen(stopped, {}, ImportActions(), ai = services) }
        capture("${name}_review_ai_font200", fontScale = 2f) { AiReview() }
    }

    companion object {
        /** 2026-11-06 21:30 UTC, the next try at 21:32, and the limit resetting at 07:00 the next morning. */
        private const val STARTED = 1_794_000_600_000L
        private const val NEXT_TRY = STARTED + 120_000L
        private const val RESET = 1_794_034_800_000L
        private const val DURATION = 4_200L
        private const val STATUS_429 = 429

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
