package app.forkbook.core.data

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.imports.BookRead
import app.forkbook.core.data.imports.CookbookReader
import app.forkbook.core.data.imports.Cookbooks
import app.forkbook.core.data.imports.DraftPictures
import app.forkbook.core.data.imports.ImportDiscards
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.data.imports.ImportNotifications
import app.forkbook.core.data.imports.ImportPipeline
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.imports.ImportRunner
import app.forkbook.core.data.notify.Channel
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.model.CookbookLimits
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import app.forkbook.core.network.SocialClient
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
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** Cookbook page photos through the queue (IMP-8, Phase 5.4): stored clean, read on the phone, kept for review. */
@RunWith(AndroidJUnit4::class)
// Real image decoding, so a file that isn't a picture fails as it does on a phone.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CookbookPhotosTest {
    private val t = TestDb()
    private var online = true
    private val scheduled = mutableListOf<Long>()
    private val http = HttpClientFactory.create("Test", MockEngine { respond("", HttpStatusCode.NotFound) })
    private val pages = PageClient(http)
    private val notifier = object : Notifier(t.context) {
        override fun appInForeground() = false
    }
    private val notifications = ImportNotifications(t.context, notifier, t.settings)
    private val ai = FakeAi()

    /** What text recognition finds on each photo, in the order they were stored. */
    private var words: List<String> = emptyList()
    private val photosRead = mutableListOf<String>()
    private val reader = object : CookbookReader {
        override suspend fun read(file: File, from: Int, max: Int): BookRead = BookRead.Unreadable

        override suspend fun readPhoto(file: File): String {
            photosRead += file.name
            val index = file.name.removePrefix("photo-").removeSuffix(".jpg").toInt()
            return words.getOrElse(index) { "" }
        }
    }

    private val queue = ImportRepository(t.db, { scheduled += it }, { online }, notifications, ai, t.books) { t.now }
    private val discards = ImportDiscards(t.db, { scheduled += it }, t.covers, notifications, t.books)
    private val intake = ImportIntake(t.db, { scheduled += it }, { online }, ai, t.books) { t.now }
    private val runner = ImportRunner(
        t.db, ImportPipeline(pages, SocialClient(http) { null }), DraftPictures(pages, t.covers), { online }, notifications, ai, { false }, t.books, reader,
    ) { t.now }

    @Before fun setUp() {
        shadowOf(t.context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Channel.createAll(t.context)
    }

    @After fun close() = t.close()

    private fun jpeg(width: Int = 40, height: Int = 30): ByteArray =
        ByteArrayOutputStream().also { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()

    private fun photos(n: Int): List<() -> InputStream?> = List(n) { { jpeg().inputStream() } }

    private fun recipe(title: String) = """
        $title
        Serves 4
        Ingredients
        200 g flour
        2 eggs
        Method
        1. Mix everything together well.
        2. Bake for 20 minutes.
    """.trimIndent()

    private suspend fun readAll() {
        while (runner.readBooks()) Unit
    }

    @Test fun photosAreStoredAtOnceAndReadWithNoConnection() = runTest {
        online = false
        words = listOf(recipe("Lemon Cake"), recipe("Pea Soup"), recipe("Fish Pie"))
        val id = intake.addPhotos("Weeknight Kitchen", photos(3), strict = true)!!
        val added = queue.job(id)!!
        assertThat(added.kind).isEqualTo(ImportKind.IMAGE)
        assertThat(added.status).isEqualTo(ImportStatus.QUEUED)
        assertThat(added.bookTitle).isEqualTo("Weeknight Kitchen")
        assertThat(added.pageCount).isEqualTo(3)
        assertThat(t.books.photos(id).map { it.name }).containsExactly("photo-0.jpg", "photo-1.jpg", "photo-2.jpg").inOrder()
        // Reading needs no connection, and the queue's own worker leaves photos to the book reader.
        assertThat(runner.runDue()).isNull()
        readAll()
        assertThat(photosRead).containsExactly("photo-0.jpg", "photo-1.jpg", "photo-2.jpg").inOrder()
        val found = queue.job(id)!!
        assertThat(found.status).isEqualTo(ImportStatus.CANDIDATES_READY)
        assertThat(found.candidates.map { it.title }).containsExactly("Lemon Cake", "Pea Soup", "Fish Pie").inOrder()
        // The photos stay for the review.
        assertThat(t.books.photos(id)).hasSize(3)
    }

    @Test fun aStoredPhotoIsANewJpegWithNoExifAndCapped() = runTest {
        val id = intake.addPhotos(null, listOf({ jpeg(4000, 3000).inputStream() }), strict = true)!!
        val file = t.books.photos(id).single()
        val bytes = file.readBytes()
        // No APP1 segment: no EXIF, so no location or camera data (CLAUDE.md rule 5).
        assertThat(String(bytes, Charsets.ISO_8859_1)).doesNotContain("Exif")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        assertThat(maxOf(bounds.outWidth, bounds.outHeight)).isAtMost(Cookbooks.PHOTO_EDGE)
    }

    @Test fun onTheCameraScreenOneUnreadablePhotoKeepsNothing() = runTest {
        val id = intake.addPhotos(null, listOf({ jpeg().inputStream() }, { "not a picture".byteInputStream() }), strict = true)
        assertThat(id).isNull()
        assertThat(queue.jobs.first()).isEmpty()
        assertThat(scheduled).isEmpty()
    }

    @Test fun aShareKeepsTheReadablePhotosAndSaysSoWhenThereAreNone() = runTest {
        val some = intake.addPhotos(null, listOf({ "not a picture".byteInputStream() }, { jpeg().inputStream() }), strict = false)!!
        assertThat(queue.job(some)!!.pageCount).isEqualTo(1)
        assertThat(queue.job(some)!!.status).isEqualTo(ImportStatus.QUEUED)
        val none = intake.addPhotos(null, listOf({ null }, { "not a picture".byteInputStream() }), strict = false)!!
        assertThat(queue.job(none)!!.status).isEqualTo(ImportStatus.FAILED)
        assertThat(queue.job(none)!!.problem).isEqualTo(ImportProblem.PHOTOS_UNREADABLE)
    }

    @Test fun noMoreThanTenPhotosAreTaken() = runTest {
        val id = intake.addPhotos(null, photos(CookbookLimits.MAX_PHOTOS + 2), strict = false)!!
        assertThat(t.books.photos(id)).hasSize(CookbookLimits.MAX_PHOTOS)
    }

    @Test fun photosWithNoWordsAreUnreadable() = runTest {
        words = listOf("", "  ")
        val id = intake.addPhotos(null, photos(2), strict = true)!!
        readAll()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.FAILED)
        assertThat(job.problem).isEqualTo(ImportProblem.PHOTOS_UNREADABLE)
    }

    @Test fun oneRecipeIsReviewedWithItsPhotosWhichGoWhenItsSaved() = runTest {
        words = listOf(recipe("Lemon Cake").lines().take(4).joinToString("\n"), recipe("Lemon Cake").lines().drop(4).joinToString("\n"))
        val id = intake.addPhotos("Weeknight Kitchen", photos(2), strict = true)!!
        readAll()
        val job = queue.job(id)!!
        assertThat(job.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        val draft = job.draft!!
        assertThat(draft.platform).isEqualTo(SourcePlatform.PHOTO)
        assertThat(draft.cookbookTitle).isEqualTo("Weeknight Kitchen")
        // A photo's number is the order it was taken in, not the book's page.
        assertThat(draft.cookbookPage).isNull()
        assertThat(queue.photos(id)).hasSize(2)
        queue.markSaved(id, "r1")
        assertThat(t.books.photos(id)).isEmpty()
    }

    @Test fun aPickedRecipeShowsItsOwnPhotosAndTheLastOneSavedTakesThemAway() = runTest {
        words = listOf(recipe("Lemon Cake"), recipe("Pea Soup"), recipe("Fish Pie"))
        val id = intake.addPhotos(null, photos(3), strict = true)!!
        readAll()
        queue.importRecipes(id, setOf(1, 2), "The Weeknight Kitchen")
        val children = queue.job(id)!!.candidates.mapNotNull { it.childId }.map { queue.job(it)!! }
        assertThat(children.map { it.draft!!.platform }).containsExactly(SourcePlatform.PHOTO, SourcePlatform.PHOTO)
        assertThat(children.map { it.draft!!.cookbookTitle }).containsExactly("The Weeknight Kitchen", "The Weeknight Kitchen")
        assertThat(children.map { it.draft!!.cookbookPage }).containsExactly(null, null)
        assertThat(queue.photos(children[0].id).map { it.name }).containsExactly("photo-1.jpg")
        assertThat(queue.photos(children[1].id).map { it.name }).containsExactly("photo-2.jpg")
        queue.markSaved(children[0].id, "r1")
        assertThat(t.books.photos(id)).hasSize(3)
        discards.discard(children[1].id)
        discards.forget(children[1].id)
        assertThat(t.books.photos(id)).isEmpty()
    }

    @Test fun aDiscardedPhotoImportLeavesNoFiles() = runTest {
        val id = intake.addPhotos(null, photos(2), strict = true)!!
        discards.discard(id)
        discards.forget(id)
        assertThat(t.books.photos(id)).isEmpty()
    }

    @Test fun otherImportsHaveNoPhotos() = runTest {
        val id = intake.add(recipe("Lemon Cake"))
        assertThat(queue.photos(id)).isEmpty()
    }
}
