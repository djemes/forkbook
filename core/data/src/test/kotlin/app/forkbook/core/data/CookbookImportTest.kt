package app.forkbook.core.data

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.imports.BookRead
import app.forkbook.core.data.imports.DraftPictures
import app.forkbook.core.data.imports.ImportDiscards
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportPipeline
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.imports.ImportRunner
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.SocialClient
import app.forkbook.core.network.ai.ParseRecipeInput
import app.forkbook.core.network.ai.ParsedRecipe
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Cookbooks through the queue (IMP-8): a PDF's pages read on the phone, the checklist, the batch. */
@RunWith(AndroidJUnit4::class)
class CookbookImportTest {
    private val t = TestDb()
    private var online = true
    private val scheduled = mutableListOf<Long>()
    private val http = HttpClientFactory.create("Test", MockEngine { respond("", HttpStatusCode.NotFound) })
    private val pages = PageClient(http)
    private val notifier = object : Notifier(t.context) {
        override fun appInForeground() = false
    }
    private val notifications = ImportNotifications(t.context, notifier, t.settings)
    private val manager = shadowOf(t.context.getSystemService(NotificationManager::class.java))
    private val ai = FakeAi()

    /** The book the reader gives: its pages' text, or what it says instead. */
    private var book: List<String> = emptyList()
    private var bookProblem: BookRead? = null
    private val reads = mutableListOf<Pair<Int, Int>>()

    private val queue = ImportRepository(t.db, { scheduled += it }, { online }, notifications, ai, t.books) { t.now }
    private val discards = ImportDiscards(t.db, { scheduled += it }, t.covers, notifications, t.books)
    private val intake = ImportIntake(t.db, { scheduled += it }, { online }, ai, t.books) { t.now }
    private val runner = ImportRunner(
        t.db, ImportPipeline(pages, SocialClient(http) { null }), DraftPictures(pages, t.covers), { online }, notifications, ai, { false }, t.books,
        { _, from, max ->
            reads += from to max
            bookProblem ?: BookRead.Pages(book.size, book.drop(from).take(max))
        },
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

    private fun recipe(title: String, page: Int) = """
        $title
        Serves 4
        Ingredients
        200 g flour
        2 eggs
        Method
        1. Mix everything for page $page.
        2. Bake for 20 minutes.
    """.trimIndent()

    private val titles = listOf(
        "Lemon Cake", "Pea Soup", "Fish Pie", "Apple Crumble", "Corn Bread", "Bean Stew", "Rice Pudding", "Leek Tart", "Plum Jam", "Egg Fried Rice",
        "Onion Bhaji", "Fig Rolls",
    )

    /** A note about the book, then [n] recipes, one a page. */
    private fun bookOf(n: Int) = listOf("A cookbook for the tests.") + titles.take(n).mapIndexed { i, title -> recipe(title, i + 2) }

    private suspend fun addPdf(name: String = "Weeknight Kitchen.pdf") = intake.addPdf(name) { "%PDF-1.4 test".byteInputStream() }

    private suspend fun readAll() {
        while (runner.readBooks()) Unit
    }

    @Test fun aPdfIsKeptAtOnceAndReadWithNoConnection() = runTest {
        online = false
        book = bookOf(12)
        val id = addPdf()
        val added = queue.job(id)!!
        assertThat(added.kind).isEqualTo(ImportKind.PDF)
        assertThat(added.status).isEqualTo(ImportStatus.QUEUED)
        assertThat(added.bookTitle).isEqualTo("Weeknight Kitchen")
        assertThat(t.books.pdf(id).exists()).isTrue()
        // The queue's own worker, which needs a connection, leaves a book to the book reader.
        assertThat(runner.runDue()).isNull()
        assertThat(runner.readBooks()).isTrue()
        val halfway = queue.job(id)!!
        assertThat(halfway.pagesRead).isEqualTo(10)
        assertThat(halfway.pageCount).isEqualTo(13)
        assertThat(runner.readBooks()).isFalse()
        assertThat(reads).containsExactly(0 to 10, 10 to 10).inOrder()
        val found = queue.job(id)!!
        assertThat(found.status).isEqualTo(ImportStatus.CANDIDATES_READY)
        assertThat(found.candidates.map { it.title }).containsExactlyElementsIn(titles).inOrder()
        assertThat(found.candidates.first().pages).isEqualTo("2")
        assertThat(found.candidates.all { it.sure }).isTrue()
        // The PDF goes once its text is read.
        assertThat(t.books.pdf(id).exists()).isFalse()
        assertThat(manager.activeNotifications.single { it.tag == id }.notification.extras.getString("android.text")).contains("12")
    }

    @Test fun aLockedPdfSaysSo() = runTest {
        bookProblem = BookRead.Locked
        val id = addPdf()
        readAll()
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.FAILED)
        assertThat(queue.job(id)!!.problem).isEqualTo(ImportProblem.PDF_LOCKED)
        assertThat(t.books.pdf(id).exists()).isFalse()
    }

    @Test fun aPdfWithNoWordsIsUnreadable() = runTest {
        book = listOf("", "  ")
        val id = addPdf()
        readAll()
        assertThat(queue.job(id)!!.problem).isEqualTo(ImportProblem.PDF_UNREADABLE)
    }

    @Test fun aFileThatCantBeOpenedIsUnreadable() = runTest {
        val id = intake.addPdf("broken.pdf") { null }
        assertThat(queue.job(id)!!.problem).isEqualTo(ImportProblem.PDF_UNREADABLE)
    }

    @Test fun aPdfWithOneRecipeIsReadAsOne() = runTest {
        book = listOf(recipe("Lemon cake", 1))
        val id = addPdf("lemon_cake.pdf")
        readAll()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.title).isEqualTo("Lemon cake")
        assertThat(job.draft!!.cookbookTitle).isEqualTo("lemon cake")
        assertThat(job.draft!!.cookbookPage).isEqualTo("1")
        assertThat(job.draft!!.platform).isEqualTo(SourcePlatform.PDF)
        assertThat(job.draft!!.ingredients).hasSize(2)
        assertThat(ai.asked).isEmpty()
    }

    @Test fun thePickedRecipesBecomeImportsUnderTheBook() = runTest {
        book = bookOf(3)
        val id = addPdf()
        readAll()
        queue.importRecipes(id, setOf(0, 2), "The Weeknight Kitchen")
        val parent = queue.job(id)!!
        assertThat(parent.status).isEqualTo(ImportStatus.CANDIDATES_READY)
        assertThat(parent.bookTitle).isEqualTo("The Weeknight Kitchen")
        assertThat(parent.candidates.map { it.childId != null }).containsExactly(true, false, true).inOrder()
        val children = queue.jobs.first().filter { it.parentJobId == id }
        assertThat(children).hasSize(2)
        // The rules read them at once: no AI, nothing waits.
        children.forEach { child ->
            assertThat(child.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
            assertThat(child.draft!!.cookbookTitle).isEqualTo("The Weeknight Kitchen")
            assertThat(child.draft!!.ingredients).hasSize(2)
        }
        assertThat(children.map { it.draft!!.cookbookPage }).containsExactly("2", "4")
        assertThat(ai.asked).isEmpty()
        // Importing again doesn't make the same recipe twice.
        queue.importRecipes(id, setOf(0, 1, 2), "The Weeknight Kitchen")
        assertThat(queue.jobs.first().count { it.parentJobId == id }).isEqualTo(3)
    }

    @Test fun whatTheRulesCantReadGoesToAnAiOneAtATimeWithOneNotification() = runTest {
        ai.isAvailable = true
        val cake = RecipeDraft(title = "Carrot cake", ingredients = listOf(DraftIngredient("3 carrots"), DraftIngredient("2 cups flour")), steps = listOf(DraftStep("Bake.")))
        ai.answers["parse_recipe"] = { FakeAi.answer(ParsedRecipe(true, cake)) }
        // Two recipes the checklist finds by their ingredients, written in a way the rules can't take apart.
        val text = "Carrot Cake\n3 carrots\n2 cups flour\nBake for 40 min.\n\nBanana Bread\n3 bananas\n2 cups flour\nBake for 50 min."
        val id = intake.add(text)
        val book = queue.job(id)!!
        assertThat(book.status).isEqualTo(ImportStatus.CANDIDATES_READY)
        assertThat(book.platform).isEqualTo(SourcePlatform.TEXT)
        queue.importRecipes(id, setOf(0, 1), null)
        val waiting = queue.jobs.first().filter { it.parentJobId == id }
        assertThat(waiting.map { it.status }).containsExactly(ImportStatus.QUEUED, ImportStatus.QUEUED)
        runner.runDue()
        val read = queue.jobs.first().filter { it.parentJobId == id }
        assertThat(read.map { it.status }).containsExactly(ImportStatus.READY_FOR_REVIEW, ImportStatus.READY_FOR_REVIEW)
        assertThat(read.all { it.draft!!.aiService == FakeAi.GEMINI.name }).isTrue()
        // Only the recipe's own words go: one request each.
        assertThat(ai.asked.filter { it.first == "parse_recipe" }.map { (it.second as ParseRecipeInput).text.lines().first() })
            .containsExactly("Carrot Cake", "Banana Bread")
        // One notification for the book, none for each recipe.
        assertThat(manager.activeNotifications.map { it.tag }).containsExactly(id)
    }

    @Test fun withNoAiTheWordsGoToReview() = runTest {
        val text = "Carrot Cake\n3 carrots\n2 cups flour\nBake for 40 min.\n\nBanana Bread\n3 bananas\n2 cups flour\nBake for 50 min."
        val id = intake.add(text)
        queue.importRecipes(id, setOf(0), null)
        val child = queue.jobs.first().single { it.parentJobId == id }
        assertThat(child.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(child.draft!!.title).isEqualTo("Carrot Cake")
        assertThat(child.draft!!.notes).contains("3 carrots")
        assertThat(ai.asked).isEmpty()
    }

    @Test fun savingTheLastRecipeSettlesTheBook() = runTest {
        book = bookOf(2)
        val id = addPdf()
        readAll()
        queue.importRecipes(id, setOf(0, 1), null)
        val (first, second) = queue.jobs.first().filter { it.parentJobId == id }
        queue.markSaved(first.id, "r1")
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.CANDIDATES_READY)
        discards.discard(second.id)
        discards.forget(second.id)
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.SAVED)
        assertThat(t.books.recipes(id)).isEmpty()
    }

    @Test fun aDiscardedBookLeavesNoFiles() = runTest {
        book = bookOf(2)
        val id = addPdf()
        readAll()
        assertThat(t.books.recipes(id)).hasSize(2)
        discards.discard(id)
        discards.forget(id)
        assertThat(t.books.recipes(id)).isEmpty()
        assertThat(t.books.pages(id)).isEmpty()
    }

    @Test fun pastedTextWithOneRecipeIsReadAsBefore() = runTest {
        val id = intake.add(recipe("Lemon cake", 1))
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.candidates).isEmpty()
    }

    private fun json(title: String, image: String? = null) =
        """{"@type": "Recipe", "forkbookTemplate": 1, "name": "$title", """ +
            (image?.let { """"image": "$it", """ } ?: "") +
            """"recipeIngredient": ["200 g flour", "2 eggs"], "recipeInstructions": ["Mix.", "Bake for 20 minutes."]}"""

    @Test fun pastedRecipeJsonGoesToReviewLabeledAiConverted() = runTest {
        online = false
        val id = intake.add("Here you go:\n```json\n${json("Lemon cake", image = "https://example.com/cake.jpg")}\n```")
        val job = queue.job(id)!!
        // Offline, the picture is skipped and review needn't wait.
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.title).isEqualTo("Lemon cake")
        assertThat(job.draft!!.ingredients.map { it.text }).containsExactly("200 g flour", "2 eggs").inOrder()
        assertThat(job.draft!!.origin).isEqualTo(Origin.AI_CONVERTED)
        assertThat(ai.asked).isEmpty()
    }

    @Test fun onlineAPictureLinkIsFetchedBeforeReview() = runTest {
        val id = intake.add(json("Lemon cake", image = "https://example.com/cake.jpg"))
        assertThat(queue.job(id)!!.status).isEqualTo(ImportStatus.QUEUED)
        runner.runDue()
        val job = queue.job(id)!!
        // The test server has no picture: the recipe goes to review without one.
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(job.draft!!.title).isEqualTo("Lemon cake")
        assertThat(job.draft!!.origin).isEqualTo(Origin.AI_CONVERTED)
    }

    @Test fun severalRecipesInJsonMakeTheChecklist() = runTest {
        online = false
        val id = intake.add("[${json("Lemon cake")}, ${json("Pea soup")}]")
        val book = queue.job(id)!!
        assertThat(book.status).isEqualTo(ImportStatus.CANDIDATES_READY)
        assertThat(book.candidates.map { it.title }).containsExactly("Lemon cake", "Pea soup").inOrder()
        queue.importRecipes(id, setOf(1), null)
        val child = queue.jobs.first().single { it.parentJobId == id }
        assertThat(child.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        assertThat(child.draft!!.title).isEqualTo("Pea soup")
        assertThat(child.draft!!.origin).isEqualTo(Origin.AI_CONVERTED)
        assertThat(child.draft!!.steps).hasSize(2)
    }
}
