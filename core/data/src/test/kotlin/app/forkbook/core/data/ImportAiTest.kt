package app.forkbook.core.data

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.ai.AiErrorCodes
import app.forkbook.core.data.ai.AiRun
import app.forkbook.core.data.imports.DraftPictures
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportPipeline
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.imports.ImportRunner
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.notify.OpenExtra
import app.forkbook.core.importer.ImportPolicy
import app.forkbook.core.model.AiStep
import app.forkbook.core.model.DraftField
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.SocialClient
import app.forkbook.core.network.ai.AiChain
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.IngredientHint
import app.forkbook.core.network.ai.ParseRecipeInput
import app.forkbook.core.network.ai.ParsedRecipe
import app.forkbook.core.network.ai.SourceGuess
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/**
 * AI in link imports (Phase 5.2): asked only when the rules find nothing, waiting and giving up on Forkcast's timing,
 * and with no AI set up, everything as before. The AI is a stand-in; nothing leaves the machine.
 */
@RunWith(AndroidJUnit4::class)
class ImportAiTest {
    private val t = TestDb()
    private var online = true
    private val scheduled = mutableListOf<Long>()
    private val responses = mutableMapOf<String, String>()
    private val fetched = mutableListOf<String>()
    private val http = HttpClientFactory.create(
        "Test",
        MockEngine { request ->
            val url = request.url.toString().substringBefore('?')
            fetched += url
            val body = responses[url]
            respond(body.orEmpty(), if (body == null) HttpStatusCode.NotFound else HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString()))
        },
    )
    private val pages = PageClient(http)
    private val notifier = object : Notifier(t.context) {
        override fun appInForeground() = false
    }
    private val notifications = ImportNotifications(t.context, notifier, t.settings)
    private val manager = shadowOf(t.context.getSystemService(NotificationManager::class.java))
    private val ai = FakeAi().apply { isAvailable = true }
    private var needsHint: (String) -> Boolean = { false }
    private val queue = ImportRepository(t.db, { scheduled += it }, { online }, notifications, ai, t.books) { t.now }
    private val intake = ImportIntake(t.db, { scheduled += it }, { online }, ai, t.books) { t.now }
    private val runner = ImportRunner(
        t.db, ImportPipeline(pages, SocialClient(http) { null }), DraftPictures(pages, t.covers), { online }, notifications, ai, { needsHint(it) },
        t.books, { _, _, _ -> app.forkbook.core.data.imports.BookRead.Unreadable },
    ) { t.now }

    @Before fun setUp() {
        shadowOf(t.context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Channel.createAll(t.context)
        val launcher = ComponentName(t.context, "Launcher")
        val packages = shadowOf(t.context.packageManager)
        packages.addActivityIfNotPresent(launcher)
        packages.addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    @After fun close() = t.close()

    private val proseUrl = "https://a.com/cake"
    private val prosePage = """<html><head><meta property="og:title" content="Grandma's carrot cake"><meta property="og:site_name" content="A Blog"></head>
        <body><main><p>My grandma grated three carrots and beat them with sugar, eggs and flour, then baked it all for forty minutes.</p></main></body></html>"""
    private val cake = RecipeDraft(
        title = "Carrot cake",
        servings = 8.0,
        ingredients = listOf(DraftIngredient("3 carrots"), DraftIngredient("2 cups flour")),
        steps = listOf(DraftStep("Beat everything."), DraftStep("Bake for 40 minutes.")),
    )

    private fun attempt(error: AiError?, cooldownUntil: Long? = null) =
        AiChain.Attempt(FakeAi.GEMINI, error, cooldownUntil, needsAttention = error is AiError.InvalidKey, startedAtMs = t.now, durationMs = 1200)

    private fun failure(error: AiError, retryAt: Long? = null, retryable: Boolean = true): () -> AiRun<Any> = {
        AiRun.Failed(AiChain.Outcome.Failure(error, retryAt, retryable, listOf(attempt(error, retryAt))))
    }

    // ---- Reading a page

    @Test fun aPageTheRulesCantReadIsReadByAi() = runTest {
        responses[proseUrl] = prosePage
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake)) }
        ai.attempts = listOf(attempt(null))
        val id = intake.add(proseUrl)
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.aiStep).isNull()
        with(job.draft!!) {
            assertThat(title).isEqualTo("Carrot cake")
            assertThat(ingredients).hasSize(2)
            // The source stays the source's.
            assertThat(sourceUrl).isEqualTo(proseUrl)
            assertThat(siteName).isEqualTo("A Blog")
            assertThat(aiService).isEqualTo("Gemini 3.5 Flash-Lite")
        }
        // What was sent: the page's words, in read mode.
        val input = ai.asked.single().second as ParseRecipeInput
        assertThat(input.fill).isFalse()
        assertThat(input.text).contains("grated three carrots")
        assertThat(input.knownTitle).isEqualTo("Grandma's carrot cake")
        // Details lists the request.
        assertThat(job.attempts.single().serviceName).isEqualTo("Gemini 3.5 Flash-Lite")
        assertThat(job.attempts.single().ok).isTrue()
    }

    @Test fun aRecipePageNeverAsksAi() = runTest {
        responses["https://a.com/soup"] = """<html><script type="application/ld+json">
            {"@type":"Recipe","name":"Soup","recipeIngredient":["1 cup lentils","2 carrots"],"recipeInstructions":"Simmer."}</script></html>"""
        intake.add("https://a.com/soup")
        runner.runDue()
        assertThat(ai.asked).isEmpty()
    }

    @Test fun withNoAiThePageFailsAsBefore() = runTest {
        ai.isAvailable = false
        responses[proseUrl] = prosePage
        val id = intake.add(proseUrl)
        runner.runDue()
        assertThat(queue.job(id)!!.problem).isEqualTo(ImportProblem.NO_RECIPE)
        assertThat(queue.job(id)!!.aiStep).isNull()
    }

    @Test fun aServiceWaitingForPermissionAsksTheUser() = runTest {
        responses[proseUrl] = prosePage
        ai.answers["parse_recipe"] = { AiRun.NeedsConsent(FakeAi.GEMINI) }
        val id = intake.add(proseUrl)
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.NEEDS_INPUT)
        assertThat(job.problem).isEqualTo(ImportProblem.AI_NEEDS_PERMISSION)
        assertThat(job.aiErrorService).isEqualTo("Gemini 3.5 Flash-Lite")

        // Allowed: Retry asks again with the same words, without fetching the page again.
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake)) }
        queue.retry(id)
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(fetched.count { it == proseUrl }).isEqualTo(1)
    }

    // ---- Waiting and giving up, Forkcast's way

    @Test fun aDailyLimitWaitsForTheReset() = runTest {
        responses[proseUrl] = prosePage
        val reset = t.now + 5 * 60 * 60_000L
        ai.answers["parse_recipe"] = failure(AiError.QuotaExhausted(reset), reset)
        val id = intake.add(proseUrl)
        assertThat(runner.runDue()).isEqualTo(reset - t.now)
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.WAITING_AI_QUOTA)
        assertThat(job.nextTryAt).isEqualTo(reset)
        assertThat(job.aiError).isEqualTo(AiErrorCodes.QUOTA)

        t.now = reset
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake)) }
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(queue.job(id)!!.attempts).hasSize(1)
    }

    @Test fun aLimitPastTheCapFailsAtOnce() = runTest {
        responses[proseUrl] = prosePage
        val reset = t.now + ImportPolicy.HARD_CAP_MS + 60_000L
        ai.answers["parse_recipe"] = failure(AiError.QuotaExhausted(reset), reset)
        val id = intake.add(proseUrl)
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.FAILED)
        assertThat(queue.job(id)!!.problem).isEqualTo(ImportProblem.AI_FAILED)
    }

    @Test fun aBusyServiceIsTriedThreeTimesThenFails() = runTest {
        responses[proseUrl] = prosePage
        ai.answers["parse_recipe"] = failure(AiError.Timeout())
        val id = intake.add(proseUrl)
        for (tries in 1 until ImportPolicy.MAX_TRIES) {
            val delay = runner.runDue()!!
            assertThat(delay).isEqualTo(ImportPolicy.backoffMs(tries))
            assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.QUEUED)
            assertThat(queue.job(id)!!.tries).isEqualTo(tries)
            t.now += delay
        }
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.FAILED)
        assertThat(job.problem).isEqualTo(ImportProblem.AI_FAILED)
        assertThat(job.aiError).isEqualTo("Timeout")
        assertThat(job.attempts).hasSize(ImportPolicy.MAX_TRIES)
    }

    @Test fun offlineItWaitsUntilTheCapThenStops() = runTest {
        responses[proseUrl] = prosePage
        ai.answers["parse_recipe"] = failure(AiError.Network())
        val id = intake.add(proseUrl)
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.WAITING_NETWORK)

        t.now += ImportPolicy.HARD_CAP_MS + 1
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.FAILED)
        assertThat(queue.job(id)!!.problem).isEqualTo(ImportProblem.STOPPED)

        // Retry starts it again, and the cap counts from then.
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake)) }
        queue.retry(id)
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
    }

    @Test fun aRefusalStopsAndSaysWhoRefused() = runTest {
        responses[proseUrl] = prosePage
        ai.answers["parse_recipe"] = failure(AiError.ContentRefused(), retryable = false)
        val id = intake.add(proseUrl)
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.problem).isEqualTo(ImportProblem.AI_FAILED)
        assertThat(job.aiError).isEqualTo("ContentRefused")
        assertThat(job.aiErrorService).isEqualTo("Gemini 3.5 Flash-Lite")
        val posted = manager.activeNotifications.single { it.tag == id }.notification
        assertThat(shadowOf(posted.contentIntent).savedIntent.getStringExtra(OpenExtra.NAME)).isEqualTo("import:$id")
    }

    @Test fun aRejectedKeyPointsAtAiServices() = runTest {
        responses[proseUrl] = prosePage
        ai.answers["parse_recipe"] = failure(AiError.InvalidKey(), retryable = true)
        val id = intake.add(proseUrl)
        runner.runDue()
        assertThat(queue.job(id)!!.aiError).isEqualTo(AiErrorCodes.INVALID_KEY)
        val posted = manager.activeNotifications.single().notification
        assertThat(shadowOf(posted.contentIntent).savedIntent.getStringExtra(OpenExtra.NAME)).isEqualTo(OpenExtra.aiSettings())
    }

    @Test fun anotherServiceAndRetryNowReachTheNextRun() = runTest {
        responses[proseUrl] = prosePage
        ai.answers["parse_recipe"] = failure(AiError.ContentRefused(), retryable = false)
        val id = intake.add(proseUrl)
        runner.runDue()
        queue.retryWith(id, FakeAi.CLAUDE.id)
        runner.runDue()
        assertThat(ai.options.last()).isEqualTo(FakeAi.CLAUDE.id to true)
        queue.retry(id)
        runner.runDue()
        assertThat(ai.options.last()).isEqualTo(null to true)
    }

    @Test fun theLogKeepsTheNewestThirty() = runTest {
        responses[proseUrl] = prosePage
        ai.attempts = List(40) { attempt(AiError.Server(503)) }
        ai.answers["parse_recipe"] = failure(AiError.Server(503))
        val id = intake.add(proseUrl)
        runner.runDue()
        assertThat(queue.job(id)!!.attempts).hasSize(ImportPolicy.MAX_ATTEMPT_RECORDS)
    }

    // ---- Posts

    @Test fun aCaptionThatReadsLikeARecipeIsRead() = runTest {
        responses["https://www.tiktok.com/oembed"] = """{"title":"Garlic noodles! 200g noodles, 4 cloves garlic, 2 tbsp butter. So good","author_name":"ana"}"""
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake.copy(title = "Garlic noodles"))) }
        val id = intake.add("https://www.tiktok.com/@ana/video/1")
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.author).isEqualTo("ana")
        assertThat(ai.asked.map { it.first }).containsExactly("parse_recipe")
    }

    @Test fun aCaptionThatIsntARecipeLooksForTheFullOne() = runTest {
        responses["https://www.tiktok.com/oembed"] = """{"title":"Made 200g of these with 2 cups of love, 3 batches already","author_name":"ana"}"""
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(false, RecipeDraft())) }
        ai.answers["find_source"] = { FakeAi.answer(SourceGuess("Brownies", "Ana", null, "ana brownies recipe")) }
        val id = intake.add("https://www.tiktok.com/@ana/video/1")
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(ai.asked.map { it.first }).containsExactly("parse_recipe", "find_source").inOrder()
        assertThat(job.problem).isEqualTo(ImportProblem.POST_HAS_NO_RECIPE)
        assertThat(job.draft!!.searchQuery).isEqualTo("ana brownies recipe")
    }

    @Test fun aSearchThatFailsStillLeavesThePostsWords() = runTest {
        responses["https://www.tiktok.com/oembed"] = """{"title":"Best soup ever"}"""
        ai.answers["find_source"] = failure(AiError.QuotaExhausted(t.now + 3_600_000L), t.now + 3_600_000L)
        val id = intake.add("https://www.tiktok.com/@ana/video/1")
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.NEEDS_INPUT)
        assertThat(job.problem).isEqualTo(ImportProblem.POST_HAS_NO_RECIPE)
        assertThat(job.draft!!.searchQuery).isNull()
        assertThat(job.draft!!.title).isEqualTo("Best soup ever")
    }

    @Test fun useWhatsThereBuildsARecipeAndMarksWhatsAdded() = runTest {
        responses["https://www.tiktok.com/oembed"] = """{"title":"Best soup ever"}"""
        ai.answers["find_source"] = { FakeAi.answer(SourceGuess(null, null, null, "best soup")) }
        val id = intake.add("https://www.tiktok.com/@ana/video/1")
        runner.runDue()
        val filled = cake.copy(steps = listOf(DraftStep("Simmer.", inferred = true)), aiFilled = listOf(DraftField.SERVINGS))
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, filled)) }
        queue.useWhatsThere(id)
        assertThat(queue.job(id)!!.aiStep).isEqualTo(AiStep.FILL)
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.steps.single().inferred).isTrue()
        assertThat(job.draft!!.aiFilled).containsExactly(DraftField.SERVINGS)
        assertThat((ai.asked.last().second as ParseRecipeInput).fill).isTrue()
    }

    @Test fun withNoAiUseWhatsThereSendsTheWordsAsTheyAre() = runTest {
        ai.isAvailable = false
        responses["https://www.tiktok.com/oembed"] = """{"title":"Best soup ever"}"""
        val id = intake.add("https://www.tiktok.com/@ana/video/1")
        runner.runDue()
        queue.useWhatsThere(id)
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(queue.job(id)!!.draft!!.aiService).isNull()
    }

    // ---- Pasted text, review without AI, Correct it

    @Test fun pastedTextTheRulesCantReadIsReadInTheBackground() = runTest {
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake)) }
        val id = intake.add("my grandma's carrot cake: grate three carrots, beat with sugar and eggs, bake")
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.QUEUED)
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.userText).startsWith("my grandma's carrot cake")
    }

    @Test fun reviewWithoutAiTakesTheWordsNow() = runTest {
        ai.answers["parse_recipe"] = failure(AiError.Network())
        val id = intake.add("my grandma's carrot cake: grate three carrots, beat with sugar and eggs, bake")
        runner.runDue()
        queue.reviewWithoutAi(id)
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.aiStep).isNull()
        assertThat(job.draft!!.notes).startsWith("my grandma's carrot cake")
    }

    @Test fun editAndRetrySendsTheNewWords() = runTest {
        ai.answers["parse_recipe"] = failure(AiError.ContentRefused(), retryable = false)
        val id = intake.add("my grandma's carrot cake: grate three carrots, beat with sugar and eggs, bake")
        runner.runDue()
        queue.editAndRetry(id, "carrot cake: 3 carrots, 2 cups flour")
        runner.runDue()
        assertThat((ai.asked.last().second as ParseRecipeInput).text).isEqualTo("carrot cake: 3 carrots, 2 cups flour")
    }

    @Test fun correctItSendsTheFormAndTheUsersWords() = runTest {
        responses[proseUrl] = prosePage
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake)) }
        val id = intake.add(proseUrl)
        runner.runDue()
        val edited = queue.job(id)!!.draft!!.copy(title = "Grandma's cake")
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake.copy(servings = 12.0))) }
        queue.correct(id, edited, "It makes 12 slices")
        runner.runDue()
        val sent = ai.asked.last().second as ParseRecipeInput
        assertThat(sent.correction).isEqualTo("It makes 12 slices")
        assertThat(sent.previous!!.title).isEqualTo("Grandma's cake")
        assertThat(sent.text).contains("grated three carrots")
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.servings).isEqualTo(12.0)
        assertThat(job.draft!!.sourceUrl).isEqualTo(proseUrl)
    }

    // ---- Ingredient hints (NUT-3)

    @Test fun linesTheDatabaseCantPlaceGetOneBatchOfHints() = runTest {
        responses[proseUrl] = prosePage
        needsHint = { it.contains("carrots") }
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake)) }
        ai.answers["normalize_ingredients"] = { FakeAi.answer(listOf(IngredientHint(0, "carrots, raw", "carrots raw", 180.0))) }
        val id = intake.add(proseUrl)
        runner.runDue()
        assertThat(ai.asked.last()).isEqualTo("normalize_ingredients" to listOf("3 carrots"))
        val lines = queue.job(id)!!.draft!!.ingredients
        assertThat(lines[0].aiName).isEqualTo("carrots, raw")
        assertThat(lines[0].aiGrams).isEqualTo(180.0)
        assertThat(lines[1].aiName).isNull()
    }

    @Test fun hintsThatDontComeDontHoldTheImportUp() = runTest {
        responses[proseUrl] = prosePage
        needsHint = { true }
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake)) }
        ai.answers["normalize_ingredients"] = failure(AiError.QuotaExhausted(t.now + 3_600_000L), t.now + 3_600_000L)
        val id = intake.add(proseUrl)
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(queue.job(id)!!.draft!!.ingredients.all { it.aiName == null }).isTrue()
    }
}
