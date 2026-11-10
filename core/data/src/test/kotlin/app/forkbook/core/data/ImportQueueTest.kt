package app.forkbook.core.data

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.imports.BookRead
import app.forkbook.core.data.imports.DraftPictures
import app.forkbook.core.data.imports.DuplicateFinder
import app.forkbook.core.data.imports.ImportDiscards
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportPipeline
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.imports.ImportRunner
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.notify.OpenExtra
import app.forkbook.core.importer.ImportPolicy
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.SocialClient
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayOutputStream

/** The queue with the real database and pipeline, and a network the test answers for. Nothing leaves the machine. */
@RunWith(AndroidJUnit4::class)
class ImportQueueTest {
    private val t = TestDb()
    private var online = true
    private val scheduled = mutableListOf<Long>()
    private val responses = mutableMapOf<String, Pair<Int, String>>()
    private val asked = mutableListOf<String>()

    /** Runs while a page is being fetched. */
    private var duringFetch: suspend () -> Unit = {}

    private val http = HttpClientFactory.create(
        "Test",
        MockEngine { request ->
            val url = request.url.toString().substringBefore('?')
            asked += url
            duringFetch()
            val (status, body) = responses[url] ?: (HttpStatusCode.NotFound.value to "")
            respond(body, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString()))
        },
    )
    private val pages = PageClient(http)
    private var foreground = false
    private val notifier = object : Notifier(t.context) {
        override fun appInForeground() = foreground
    }
    private val notifications = ImportNotifications(t.context, notifier, t.settings)
    private val manager = shadowOf(t.context.getSystemService(NotificationManager::class.java))
    private val ai = FakeAi()
    private val queue = ImportRepository(t.db, { scheduled += it }, { online }, notifications, ai, t.books) { t.now }
    private val discards = ImportDiscards(t.db, { scheduled += it }, t.covers, notifications, t.books)
    private val intake = ImportIntake(t.db, { scheduled += it }, { online }, ai, t.books) { t.now }
    private val pipeline = ImportPipeline(pages, SocialClient(http) { null })
    private val runner = ImportRunner(
        t.db, pipeline, DraftPictures(pages, t.covers), { online }, notifications, ai, { false }, t.books, { _, _, _ -> BookRead.Unreadable },
    ) { t.now }

    @Before fun setUp() {
        shadowOf(t.context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Channel.createAll(t.context)
        // Notifications open the app through its launcher entry, and this module has no activity of its own.
        val launcher = ComponentName(t.context, "Launcher")
        val packages = shadowOf(t.context.packageManager)
        packages.addActivityIfNotPresent(launcher)
        packages.addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    @After fun close() = t.close()

    private val recipePage = """<html><script type="application/ld+json">
        {"@type":"Recipe","name":"Soup","recipeYield":"4","recipeIngredient":["1 cup lentils","2 carrots"],"recipeInstructions":"Simmer."}</script></html>"""

    @Test fun aSharedLinkIsSavedAtOnceAndAskedToRun() = runTest {
        val id = intake.add("https://a.com/soup")
        val job = queue.job(id)!!
        assertThat(job.kind).isEqualTo(ImportKind.URL)
        assertThat(job.status).isEqualTo(ImportStatus.QUEUED)
        assertThat(scheduled).containsExactly(0L)
    }

    @Test fun aLinkWithAFewWordsAroundItIsThatLink() = runTest {
        assertThat(queue.job(intake.add("Look at this https://a.com/soup"))!!.input).isEqualTo("https://a.com/soup")
    }

    @Test fun offlineItWaits() = runTest {
        online = false
        assertThat(queue.job(intake.add("https://a.com/soup"))!!.status).isEqualTo(ImportStatus.WAITING_NETWORK)
    }

    @Test fun aRecipePageIsReadyToReview() = runTest {
        responses["https://a.com/soup"] = 200 to recipePage
        val id = intake.add("https://a.com/soup")
        assertThat(runner.runDue()).isNull()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.title).isEqualTo("Soup")
        assertThat(job.draft!!.sourceUrl).isEqualTo("https://a.com/soup")
    }

    @Test fun aPageWithNoRecipeFailsInPlainWords() = runTest {
        responses["https://a.com/news"] = 200 to "<html><body><p>News.</p></body></html>"
        val id = intake.add("https://a.com/news")
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.FAILED)
        assertThat(queue.job(id)!!.problem).isEqualTo(ImportProblem.NO_RECIPE)
    }

    @Test fun aRefusingSiteFailsWithoutRetrying() = runTest {
        responses["https://a.com/soup"] = 403 to ""
        val id = intake.add("https://a.com/soup")
        runner.runDue()
        assertThat(queue.job(id)!!.problem).isEqualTo(ImportProblem.REFUSED)
        assertThat(queue.job(id)!!.tries).isEqualTo(0)
    }

    @Test fun anUnreachableSiteTriesAgainThenGivesUp() = runTest {
        responses["https://a.com/soup"] = 503 to ""
        val id = intake.add("https://a.com/soup")
        for (attempt in 1 until ImportPolicy.MAX_TRIES) {
            val delay = runner.runDue()
            assertThat(delay).isEqualTo(ImportPolicy.backoffMs(attempt))
            val job = queue.job(id)!!
            assertThat(job.status).isEqualTo(ImportStatus.QUEUED)
            assertThat(job.nextTryAt).isEqualTo(t.now + delay!!)
            t.now += delay
        }
        assertThat(runner.runDue()).isNull()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.FAILED)
        assertThat(queue.job(id)!!.problem).isEqualTo(ImportProblem.UNREACHABLE)
    }

    @Test fun losingTheConnectionDoesntUseUpATry() = runTest {
        responses["https://a.com/soup"] = 503 to ""
        val id = intake.add("https://a.com/soup")
        online = false
        assertThat(runner.runDue()).isNotNull()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.WAITING_NETWORK)
        assertThat(queue.job(id)!!.tries).isEqualTo(0)
    }

    @Test fun retryStartsOver() = runTest {
        responses["https://a.com/soup"] = 403 to ""
        val id = intake.add("https://a.com/soup")
        runner.runDue()
        responses["https://a.com/soup"] = 200 to recipePage
        queue.retry(id)
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(queue.job(id)!!.problem).isNull()
    }

    @Test fun pastedTextNeedsNoNetwork() = runTest {
        val id = intake.add("Soup\nIngredients\n1 cup lentils\n2 carrots\nMethod\nSimmer for 25 minutes.")
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.ingredients).hasSize(2)
        assertThat(job.draft!!.platform).isEqualTo(SourcePlatform.TEXT)
        assertThat(scheduled).isEmpty()
    }

    @Test fun textThatIsntARecipeStillReachesReview() = runTest {
        val job = queue.job(intake.add("Grandma's soup, ask her about it"))!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.notes).isEqualTo("Grandma's soup, ask her about it")
    }

    @Test fun aTiktokCaptionWithARecipeIsRead() = runTest {
        val caption = "Pasta\\nIngredients\\n200 g spaghetti\\n2 cloves garlic\\nMethod\\nBoil the pasta and toss it with garlic."
        responses["https://www.tiktok.com/oembed"] = 200 to """{"title":"$caption","author_name":"ana"}"""
        val id = intake.add("https://www.tiktok.com/@ana/video/1")
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.platform).isEqualTo(SourcePlatform.TIKTOK)
        assertThat(job.draft!!.author).isEqualTo("ana")
        assertThat(job.draft!!.sourceUrl).isEqualTo("https://www.tiktok.com/@ana/video/1")
    }

    /** Phase 8.15: a post that is a video is the recipe's video; a page's own player is found by rules. */
    @Test fun videosComeWithTheRecipe() = runTest {
        val caption = "Pasta\nIngredients\n200 g spaghetti\n2 cloves garlic\nMethod\nBoil the pasta and toss it with garlic."
        responses["https://www.tiktok.com/oembed"] = 200 to """{"title":"$caption","author_name":"ana"}"""
        val post = intake.add("https://www.tiktok.com/@ana/video/1")
        val player = """<body><article><iframe src="https://www.youtube.com/embed/aaaaaaaaaaa"></iframe></article></body></html>"""
        responses["https://a.com/tart"] = 200 to recipePage.replace("</html>", player)
        val page = intake.add("https://a.com/tart")
        runner.runDue()
        assertThat(queue.job(post)!!.draft!!.videoUrl).isEqualTo("https://www.tiktok.com/@ana/video/1")
        assertThat(queue.job(page)!!.draft!!.videoUrl).isEqualTo("https://www.youtube.com/watch?v=aaaaaaaaaaa")
        assertThat(ImportPipeline.postVideo("https://www.instagram.com/reel/Cabc/")).isEqualTo("https://www.instagram.com/reel/Cabc/")
        assertThat(ImportPipeline.postVideo("https://www.instagram.com/p/Cabc/")).isNull()
        assertThat(ImportPipeline.postVideo("https://youtu.be/bbbbbbbbbbb")).isEqualTo("https://www.youtube.com/watch?v=bbbbbbbbbbb")
    }

    @Test fun aCaptionsLinkIsFollowedAndThePostRemembered() = runTest {
        responses["https://www.tiktok.com/oembed"] = 200 to """{"title":"Best soup, recipe at https://a.com/soup"}"""
        responses["https://a.com/soup"] = 200 to recipePage
        val id = intake.add("https://www.tiktok.com/@ana/video/1")
        runner.runDue()
        val draft = queue.job(id)!!.draft!!
        assertThat(draft.sourceUrl).isEqualTo("https://a.com/soup")
        assertThat(draft.foundFrom).isEqualTo("https://www.tiktok.com/@ana/video/1")
    }

    @Test fun aPostWithNoRecipeAsksForAHand() = runTest {
        responses["https://www.tiktok.com/oembed"] = 200 to """{"title":"Best soup ever"}"""
        val id = intake.add("https://www.tiktok.com/@ana/video/1")
        runner.runDue()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.NEEDS_INPUT)
        assertThat(job.problem).isEqualTo(ImportProblem.POST_HAS_NO_RECIPE)
        assertThat(job.draft!!.title).isEqualTo("Best soup ever")

        queue.useWhatsThere(id)
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
    }

    @Test fun aHiddenInstagramCaptionCanBePasted() = runTest {
        val hidden = """<html><head><meta property="og:description" content="Log in to see photos"></head></html>"""
        responses["https://www.instagram.com/p/x/"] = 200 to hidden
        val id = intake.add("https://www.instagram.com/p/x/")
        runner.runDue()
        assertThat(queue.job(id)!!.problem).isEqualTo(ImportProblem.CAPTION_HIDDEN)

        queue.provideText(id, "Soup\nIngredients\n1 cup lentils\n2 carrots\nMethod\nSimmer gently until soft.")
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.ingredients).hasSize(2)
        assertThat(job.draft!!.platform).isEqualTo(SourcePlatform.INSTAGRAM)
        assertThat(job.draft!!.sourceUrl).isEqualTo("https://www.instagram.com/p/x/")
    }

    @Test fun thePageFoundForAPostReplacesIt() = runTest {
        responses["https://www.tiktok.com/oembed"] = 200 to """{"title":"Best soup ever"}"""
        responses["https://a.com/soup"] = 200 to recipePage
        val post = intake.add("https://www.tiktok.com/@ana/video/1")
        runner.runDue()
        queue.findingFullRecipe(post)

        t.now += 60_000L
        val page = intake.add("https://a.com/soup")
        runner.runDue()

        assertThat(queue.job(page)!!.linkedJobId).isEqualTo(post)
        assertThat(queue.job(page)!!.draft!!.foundFrom).isEqualTo("https://www.tiktok.com/@ana/video/1")
        assertThat(queue.job(post)!!.status).isEqualTo(ImportStatus.DISCARDED)
    }

    @Test fun aLinkSharedMuchLaterIsntLinked() = runTest {
        responses["https://www.tiktok.com/oembed"] = 200 to """{"title":"Best soup ever"}"""
        val post = intake.add("https://www.tiktok.com/@ana/video/1")
        runner.runDue()
        queue.findingFullRecipe(post)
        t.now += 31 * 60_000L
        assertThat(queue.job(intake.add("https://a.com/soup"))!!.linkedJobId).isNull()
    }

    @Test fun savedAndDiscardedLeaveTheQueue() = runTest {
        val a = intake.add("One\nIngredients\n1 a\n2 b\nMethod\nMix these two together.")
        val b = intake.add("Two\nIngredients\n1 a\n2 b\nMethod\nMix these two together.")
        assertThat(queue.jobs.first()).hasSize(2)
        queue.markSaved(a, "r")
        discards.discard(b)
        assertThat(queue.jobs.first()).isEmpty()
        assertThat(queue.job(a)!!.resultRecipeId).isEqualTo("r")
    }

    @Test fun aDraftsEditsAreKept() = runTest {
        val id = intake.add("Soup\nIngredients\n1 a\n2 b\nMethod\nMix these two together.")
        queue.saveDraft(id, RecipeDraft(title = "Better soup"))
        assertThat(queue.job(id)!!.draft!!.title).isEqualTo("Better soup")
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
    }

    @Test fun whateverWasLeftRunsAgainAfterARestart() = runTest {
        online = false
        intake.add("https://a.com/soup")
        scheduled.clear()
        queue.recover()
        assertThat(scheduled).containsExactly(0L)
    }

    @Test fun aDiscardDuringTheFetchStaysDiscarded() = runTest {
        responses["https://a.com/soup"] = 200 to recipePage
        val id = intake.add("https://a.com/soup")
        duringFetch = { discards.discard(id) }
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.DISCARDED)
        assertThat(queue.jobs.first()).isEmpty()
    }

    @Test fun undoOnDiscardBringsItAllBack() = runTest {
        val id = intake.add("Soup\nIngredients\n1 cup lentils\n2 carrots\nMethod\nSimmer for 25 minutes.")
        val before = queue.job(id)!!
        val discarded = discards.discard(id)!!
        assertThat(queue.jobs.first()).isEmpty()
        discards.restore(discarded)
        assertThat(queue.job(id)).isEqualTo(before)
    }

    @Test fun undoOnADiscardedQueuedLinkPutsItBackToWork() = runTest {
        val id = intake.add("https://a.com/soup")
        val discarded = discards.discard(id)!!
        scheduled.clear()
        discards.restore(discarded)
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.QUEUED)
        assertThat(scheduled).containsExactly(0L)
    }

    @Test fun whenTheUndoEndsNothingOfTheDraftStays() = runTest {
        val png = ByteArrayOutputStream().also { Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val cover = t.covers.importBytes(png.toByteArray())
        val id = intake.add("Soup, ask about it")
        queue.saveDraft(id, queue.job(id)!!.draft!!.copy(coverPath = cover))
        discards.discard(id)
        assertThat(t.covers.file(cover).exists()).isTrue()
        discards.forget(id)
        assertThat(t.covers.file(cover).exists()).isFalse()
        assertThat(queue.job(id)!!.draft).isNull()
    }

    @Test fun aDiscardTheAppClosedOnIsClearedAtTheNextStart() = runTest {
        val id = intake.add("Soup, ask about it")
        discards.discard(id)
        discards.forgetDiscarded()
        assertThat(queue.job(id)!!.draft).isNull()
    }

    @Test fun aReadyImportNotifiesAndOpensItsReview() = runTest {
        responses["https://a.com/soup"] = 200 to recipePage
        val id = intake.add("https://a.com/soup")
        runner.runDue()
        val posted = manager.activeNotifications.single { it.tag == id }.notification
        assertThat(posted.channelId).isEqualTo(Channel.IMPORTS.id)
        val intent = shadowOf(posted.contentIntent).savedIntent
        assertThat(intent.getStringExtra(OpenExtra.NAME)).isEqualTo("review:$id")
    }

    @Test fun aFailureNotifiesAndOpensImports() = runTest {
        responses["https://a.com/soup"] = 403 to ""
        val id = intake.add("https://a.com/soup")
        runner.runDue()
        val posted = manager.activeNotifications.single { it.tag == id }.notification
        assertThat(shadowOf(posted.contentIntent).savedIntent.getStringExtra(OpenExtra.NAME)).isEqualTo("import:$id")
    }

    @Test fun theSwitchTurnsImportNotificationsOff() = runTest {
        t.settings.update { it.copy(notifications = it.notifications.copy(importsEnabled = false)) }
        responses["https://a.com/soup"] = 200 to recipePage
        val id = intake.add("https://a.com/soup")
        runner.runDue()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(manager.activeNotifications).isEmpty()
    }

    @Test fun nothingShowsWhileTheAppIsOnScreen() = runTest {
        foreground = true
        responses["https://a.com/soup"] = 200 to recipePage
        intake.add("https://a.com/soup")
        runner.runDue()
        assertThat(manager.activeNotifications).isEmpty()
    }

    @Test fun savingOrDiscardingClearsItsNotification() = runTest {
        responses["https://a.com/soup"] = 200 to recipePage
        val id = intake.add("https://a.com/soup")
        runner.runDue()
        assertThat(manager.activeNotifications).hasLength(1)
        queue.markSaved(id, "r")
        assertThat(manager.activeNotifications).isEmpty()
    }

    @Test fun findsWhatsAlreadyInTheLibrary() = runTest {
        t.repository.save(
            Recipe(
                id = "r",
                title = "Lentil soup",
                source = RecipeSource(url = "https://a.com/soup/"),
                ingredients = listOf(app.forkbook.core.model.Ingredient("i", "1 cup lentils"), app.forkbook.core.model.Ingredient("j", "2 carrots")),
            ),
        )
        val finder = DuplicateFinder(t.db)
        assertThat(finder.find(RecipeDraft(sourceUrl = "https://www.a.com/soup?utm=1"))).isEqualTo("r")
        val lines = listOf(app.forkbook.core.model.DraftIngredient("2 cups lentils"), app.forkbook.core.model.DraftIngredient("1 carrot"))
        assertThat(finder.find(RecipeDraft(title = "LENTIL SOUP", ingredients = lines))).isEqualTo("r")
        assertThat(finder.find(RecipeDraft(title = "Other", ingredients = lines))).isNull()
    }
}
