package app.forkbook.core.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.ai.AiErrorCodes
import app.forkbook.core.data.ai.AiRun
import app.forkbook.core.data.imports.BookRead
import app.forkbook.core.data.imports.DraftPictures
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportPipeline
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.imports.ImportRunner
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.MealTargets
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeAim
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.SocialClient
import app.forkbook.core.network.ai.AdaptInput
import app.forkbook.core.network.ai.AdaptedRecipe
import app.forkbook.core.network.ai.WriteInput
import app.forkbook.core.network.ai.WrittenRecipe
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Recipes an AI writes (Phase 6.2, DSC-4): queued like an import, written in one call with their food hints, sent to
 * review with what they were aimed at, and "Make it fit" in one more. The AI is a stand-in; nothing leaves the machine.
 */
@RunWith(AndroidJUnit4::class)
class WriteImportTest {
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

    private val aim = RecipeAim(MealTargets(kcalMax = 650.0, proteinMinG = 30.0), maxMinutes = 30)
    private val written = RecipeDraft(
        title = "Thai basil chicken",
        servings = 2.0,
        ingredients = listOf(DraftIngredient("300 g chicken thighs", aiName = "chicken, thigh", aiQuery = "chicken thigh", aiGrams = 300.0)),
        steps = listOf(DraftStep("Stir-fry the chicken."), DraftStep("Add the basil.")),
    )

    @Test fun aWrittenRecipeGoesToReviewWithWhatItWasAimedAt() = runTest {
        ai.answers["write_recipe"] = { FakeAi.answer(WrittenRecipe(written)) }
        val id = intake.addWrite("  Thai basil chicken: lean and quick ", aim, "pt-BR")
        val queued = queue.job(id)!!
        assertThat(queued.kind).isEqualTo(ImportKind.WRITE)
        assertThat(queued.input).isEqualTo("Thai basil chicken: lean and quick")
        assertThat(queued.aiStep).isEqualTo(AiStep.WRITE)

        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        with(job.draft!!) {
            assertThat(title).isEqualTo("Thai basil chicken")
            assertThat(origin).isEqualTo(Origin.AI_GENERATED)
            assertThat(this.aim).isEqualTo(aim)
            assertThat(language).isEqualTo("pt-BR")
            assertThat(aiService).isEqualTo("Gemini 3.5 Flash-Lite")
            assertThat(ingredients.single().aiGrams).isEqualTo(300.0)
        }
        // One call: the hints came with the recipe, so no ingredient call followed.
        assertThat(ai.asked.map { it.first }).containsExactly("write_recipe")
        val sent = ai.asked.single().second as WriteInput
        assertThat(sent).isEqualTo(WriteInput("Thai basil chicken: lean and quick", aim.targets, 30, "pt-BR"))
    }

    @Test fun withNoAiThereIsNothingToReview() = runTest {
        ai.isAvailable = false
        val id = intake.addWrite("ramen", RecipeAim(), null)
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.FAILED)
        assertThat(job.problem).isEqualTo(ImportProblem.AI_FAILED)
        assertThat(job.aiError).isEqualTo(AiErrorCodes.NO_SERVICE)
        assertThat(job.draft?.aim).isNull()
    }

    @Test fun waitsForPermissionLikeAnyImport() = runTest {
        ai.answers["write_recipe"] = { AiRun.NeedsConsent(FakeAi.GEMINI) }
        val id = intake.addWrite("ramen", aim, "en")
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.NEEDS_INPUT)
        assertThat(job.problem).isEqualTo(ImportProblem.AI_NEEDS_PERMISSION)
    }

    @Test fun offlineItWaitsForAConnection() = runTest {
        online = false
        val id = intake.addWrite("ramen", aim, "en")
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.WAITING_NETWORK)
    }

    @Test fun makeItFitSendsTheFormAndWhatItMisses() = runTest {
        ai.answers["write_recipe"] = { FakeAi.answer(WrittenRecipe(written)) }
        val id = intake.addWrite("Thai basil chicken", aim, "en")
        runner.runDue()
        val onForm = queue.job(id)!!.draft!!.copy(servings = 3.0)
        val lighter = written.copy(ingredients = listOf(DraftIngredient("250 g chicken breast", aiName = "chicken, breast", aiGrams = 250.0)))
        ai.answers["adapt_recipe"] = { FakeAi.answer(AdaptedRecipe(lighter, listOf("300 g chicken thighs → 250 g chicken breast"))) }

        queue.fit(id, onForm, setOf(NutrientKey.ENERGY_KCAL))
        assertThat(queue.job(id)!!.aiStep).isEqualTo(AiStep.FIT)
        runner.runDue()

        val sent = ai.asked.last().second as AdaptInput
        assertThat(sent.recipe.servings).isEqualTo(3.0)
        assertThat(sent.misses).containsExactly(NutrientKey.ENERGY_KCAL)
        assertThat(sent.targets).isEqualTo(aim.targets)
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        with(job.draft!!) {
            assertThat(ingredients.single().text).isEqualTo("250 g chicken breast")
            assertThat(changes).containsExactly("300 g chicken thighs → 250 g chicken breast")
            // Still what it was written for.
            assertThat(origin).isEqualTo(Origin.AI_GENERATED)
            assertThat(this.aim).isEqualTo(aim)
        }
    }

    @Test fun makeItFitWithoutAiGoesBackToReviewAsItWas() = runTest {
        ai.answers["write_recipe"] = { FakeAi.answer(WrittenRecipe(written)) }
        val id = intake.addWrite("Thai basil chicken", aim, "en")
        runner.runDue()
        ai.isAvailable = false
        queue.fit(id, queue.job(id)!!.draft!!, setOf(NutrientKey.ENERGY_KCAL))
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.ingredients.single().text).isEqualTo("300 g chicken thighs")
        assertThat(job.aiStep).isNull()
    }
}
