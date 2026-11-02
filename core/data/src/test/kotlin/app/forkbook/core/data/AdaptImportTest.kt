package app.forkbook.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.ai.AiErrorCodes
import app.forkbook.core.data.imports.BookRead
import app.forkbook.core.data.imports.DraftPictures
import app.forkbook.core.data.imports.DuplicateFinder
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportPipeline
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.imports.ImportRunner
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.model.AdaptGoal
import app.forkbook.core.model.AdaptPreset
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeAim
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TagKind
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.SocialClient
import app.forkbook.core.network.ai.AdaptInput
import app.forkbook.core.network.ai.AdaptedRecipe
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * "Adapt…" (Phase 6.3, DSC-5): a saved recipe goes to an AI with the goal picked, comes back to review with what
 * changed, and is set to save as a new recipe linked to the original. The AI is a stand-in; nothing leaves the machine.
 */
@RunWith(AndroidJUnit4::class)
class AdaptImportTest {
    private val t = TestDb()
    private var online = true
    private val http = HttpClientFactory.create("Test", MockEngine { respond("", HttpStatusCode.NotFound) })
    private val pages = PageClient(http)
    private val notifications = ImportNotifications(t.context, object : Notifier(t.context) {}, t.settings)
    private val ai = FakeAi().apply { isAvailable = true }
    private val queue = ImportRepository(t.db, {}, { online }, notifications, ai, t.books) { t.now }
    private val intake = ImportIntake(t.db, {}, { online }, ai, t.books) { t.now }
    private val runner = ImportRunner(
        t.db, ImportPipeline(pages, SocialClient(http) { null }), DraftPictures(pages, t.covers), { online }, notifications, ai, { true },
        t.books, { _, _, _ -> BookRead.Unreadable },
    ) { t.now }

    @After fun close() = t.close()

    private val original = Recipe(
        id = "lasagna",
        title = "Lasagna",
        servings = 4.0,
        cuisine = "Italian",
        totalMin = 90,
        totalMinIsManual = true,
        source = RecipeSource(platform = SourcePlatform.PDF, cookbookTitle = "The Weeknight Kitchen", cookbookPage = "12"),
        personalOnly = true,
        statedNutritionJson = """{"ENERGY_KCAL":620}""",
        ingredients = listOf(Ingredient("i1", "500 g ricotta", groupLabel = "Filling"), Ingredient("i2", "250 g beef mince")),
        steps = listOf(Step("s1", "Layer it.", "Assemble"), Step("s2", "Bake.")),
        tags = listOf(Tag("t1", "family"), Tag("t2", "Dinner", TagKind.COURSE)),
    )

    private val lighter = RecipeDraft(
        title = "Lighter lasagna",
        servings = 4.0,
        ingredients = listOf(DraftIngredient("400 g part-skim ricotta", aiName = "ricotta, part skim", aiGrams = 400.0)),
        steps = listOf(DraftStep("Layer it."), DraftStep("Bake.")),
    )

    @Test fun anAdaptedRecipeGoesToReviewLinkedToItsOriginal() = runTest {
        ai.answers["adapt_recipe"] = { FakeAi.answer(AdaptedRecipe(lighter, listOf("500 g ricotta → 400 g part-skim ricotta"))) }
        val id = intake.addAdapt(original, AdaptGoal(AdaptPreset.LIGHTER, words = "  "), aim = null, coverPath = "covers/copy.webp")
        val queued = queue.job(id)!!
        assertThat(queued.kind).isEqualTo(ImportKind.ADAPT)
        assertThat(queued.input).isEqualTo("Lasagna")
        assertThat(queued.aiStep).isEqualTo(AiStep.ADAPT)

        runner.runDue()
        val sent = ai.asked.single().second as AdaptInput
        assertThat(sent.goal).isEqualTo(AdaptGoal(AdaptPreset.LIGHTER))
        assertThat(sent.recipe.ingredients.map { it.text }).containsExactly("500 g ricotta", "250 g beef mince").inOrder()
        assertThat(sent.recipe.ingredients.first().group).isEqualTo("Filling")
        // The original's language is unknown, so none is asked for: the recipe keeps its own.
        assertThat(sent.language).isNull()
        assertThat(sent.targets.isEmpty).isTrue()

        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        with(job.draft!!) {
            assertThat(title).isEqualTo("Lighter lasagna")
            assertThat(origin).isEqualTo(Origin.AI_ADAPTED)
            assertThat(parentRecipeId).isEqualTo("lasagna")
            assertThat(parentTitle).isEqualTo("Lasagna")
            assertThat(changes).containsExactly("500 g ricotta → 400 g part-skim ricotta")
            assertThat(aiService).isEqualTo("Gemini 3.5 Flash-Lite")
            // What the AI left out stays the original's; the source stays, so a cookbook's recipe stays personal.
            assertThat(cuisine).isEqualTo("Italian")
            assertThat(totalMin).isEqualTo(90)
            assertThat(cookbookTitle).isEqualTo("The Weeknight Kitchen")
            assertThat(cookbookPage).isEqualTo("12")
            assertThat(coverPath).isEqualTo("covers/copy.webp")
            assertThat(keywords).containsExactly("family")
            // The source's own numbers are the original's, not this recipe's.
            assertThat(statedNutritionJson).isNull()
        }
        // It's meant to sit beside the original, so review doesn't say "You already have this".
        assertThat(DuplicateFinder(t.db).find(job.draft!!)).isNull()
    }

    @Test fun aCalorieTargetGoesWithItAndMakeItFitKeepsTheGoal() = runTest {
        ai.answers["adapt_recipe"] = { FakeAi.answer(AdaptedRecipe(lighter, listOf("500 g ricotta → 400 g part-skim ricotta"))) }
        val aim = RecipeAim(MealTargets(kcalMax = 500.0))
        val id = intake.addAdapt(original, AdaptGoal(AdaptPreset.CALORIE_TARGET), aim, coverPath = null)
        runner.runDue()
        assertThat((ai.asked.single().second as AdaptInput).targets).isEqualTo(aim.targets)
        assertThat(queue.job(id)!!.draft!!.aim).isEqualTo(aim)

        ai.answers["adapt_recipe"] = { FakeAi.answer(AdaptedRecipe(lighter.copy(servings = 5.0), listOf("4 servings → 5 servings"))) }
        queue.fit(id, queue.job(id)!!.draft!!, setOf(NutrientKey.ENERGY_KCAL))
        runner.runDue()
        val sent = ai.asked.last().second as AdaptInput
        assertThat(sent.goal).isEqualTo(AdaptGoal(AdaptPreset.CALORIE_TARGET))
        assertThat(sent.misses).containsExactly(NutrientKey.ENERGY_KCAL)
        with(queue.job(id)!!.draft!!) {
            assertThat(servings).isEqualTo(5.0)
            // Both rounds, from the original.
            assertThat(changes).containsExactly("500 g ricotta → 400 g part-skim ricotta", "4 servings → 5 servings").inOrder()
            assertThat(parentRecipeId).isEqualTo("lasagna")
        }
    }

    @Test fun withNoAiThereIsNothingToReview() = runTest {
        ai.isAvailable = false
        val id = intake.addAdapt(original, AdaptGoal(AdaptPreset.VEGETARIAN), aim = null, coverPath = null)
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.FAILED)
        assertThat(job.problem).isEqualTo(ImportProblem.AI_FAILED)
        assertThat(job.aiError).isEqualTo(AiErrorCodes.NO_SERVICE)
    }

    @Test fun offlineItWaitsForAConnection() = runTest {
        online = false
        val id = intake.addAdapt(original, AdaptGoal(AdaptPreset.OWN_WORDS, "less salt"), aim = null, coverPath = null)
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.WAITING_NETWORK)
        assertThat(job.draft!!.adaptGoal).isEqualTo(AdaptGoal(AdaptPreset.OWN_WORDS, "less salt"))
    }
}
