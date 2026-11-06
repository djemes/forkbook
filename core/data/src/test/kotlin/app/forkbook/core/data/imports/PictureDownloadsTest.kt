package app.forkbook.core.data.imports

import android.graphics.Bitmap
import androidx.datastore.core.DataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.FakeAi
import app.forkbook.core.data.FakeAppLanguage
import app.forkbook.core.data.TestDb
import app.forkbook.core.data.backup.CoverArchive
import app.forkbook.core.data.backup.OpenedRecipeFile
import app.forkbook.core.data.backup.RecipeFiles
import app.forkbook.core.data.backup.RoomBackupRepository
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.settings.AppSettingsSerializer
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.model.ImportKind
import app.forkbook.core.model.ImportProblem
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.PictureState
import app.forkbook.core.model.ReviewNeed
import app.forkbook.core.model.TagKind
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Phase 8.10: Forkbook's own recipe JSON through the checklist, with its pictures downloaded after Add. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PictureDownloadsTest {
    private val t = TestDb()
    private var online = true
    private var allowed = true
    private val fetched = mutableListOf<String>()

    private val png: ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private val pages = PageClient(
        HttpClientFactory.create(
            "Test",
            MockEngine { request ->
                fetched += request.url.encodedPath
                if (request.url.encodedPath.startsWith("/ok")) {
                    respond(png, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/png"))
                } else {
                    respond("", HttpStatusCode.NotFound)
                }
            },
        ),
    )
    private val notifier = object : Notifier(t.context) {
        override fun appInForeground() = false
    }
    private val notifications = ImportNotifications(t.context, notifier, t.settings)
    private val discards = ImportDiscards(t.db, {}, t.covers, notifications, t.books)
    private val archive = CoverArchive(t.context)
    private val draftPictures = DraftPictures(pages, t.covers) { allowed }
    private val downloads = PictureDownloads(t.db, draftPictures, t.covers, t.repository, {}, { online }) { t.now }
    private val bundles = RecipeBundles(t.db, archive, t.repository, t.covers, downloads, DuplicateFinder(t.db), discards, t.books) { t.now }
    private val queue = ImportRepository(t.db, {}, { online }, notifications, FakeAi(), t.books) { t.now }
    private val dao = t.db.importDao()

    @After fun tearDown() {
        archive.stage(CoverArchive.RECIPE_FILE_STAGING).deleteRecursively()
        File(t.context.filesDir, "covers").deleteRecursively()
        t.close()
    }

    private fun recipe(name: String, image: String? = null, servings: Int? = 4, extra: String = "") =
        """{"name": "$name", ${servings?.let { "\"servings\": $it," }.orEmpty()} ${image.orEmpty()} $extra
            "ingredients": [{"section": "Main", "items": ["200 g rice", "1 onion"]}],
            "steps": [{"section": null, "items": ["Cook it."]}]}"""

    private fun json(vararg recipes: String) = """{"format": "forkbook-recipes", "version": 1, "ai_converted": true, "recipes": [${recipes.joinToString(",")}]}"""

    private fun file(text: String): File = File(t.context.cacheDir, UUID.randomUUID().toString()).apply { writeText(text) }

    private fun zip(entries: Map<String, ByteArray>): File = File(t.context.cacheDir, UUID.randomUUID().toString()).apply {
        ZipOutputStream(outputStream()).use { out ->
            entries.forEach { (name, bytes) ->
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
        }
    }

    private suspend fun addAll(file: File): AddedRecipes {
        val opened = bundles.open(file) as OpenedRecipeFile.Drafts
        return bundles.add(opened, opened.recipes.map { it.id }.toSet())
    }

    private suspend fun entry(added: AddedRecipes) = dao.job(added.picturesId!!)!!.toModel()

    @Test fun linksAreDownloadedAfterAddAndFailuresAreListed() = runTest {
        val added = addAll(
            file(
                json(
                    recipe("Works", "\"image\": \"https://example.com/ok-1.png\","),
                    recipe("Broken link", "\"image\": \"https://example.com/missing.jpg\","),
                    recipe("No servings", "\"image\": \"https://example.com/ok-2.png\",", servings = null),
                    recipe("No picture"),
                ),
            ),
        )
        // Add waits on nothing: the recipes are in, without their pictures, and one entry downloads them.
        assertThat(fetched).isEmpty()
        assertThat(added.recipeIds.map { t.repository.get(it)!!.title }).containsExactly("Works", "Broken link", "No picture").inOrder()
        assertThat(added.recipeIds.map { t.repository.get(it)!!.coverImagePath }).containsExactly(null, null, null)
        val waiting = entry(added)
        assertThat(waiting.kind).isEqualTo(ImportKind.PICTURES)
        assertThat(waiting.status).isEqualTo(ImportStatus.QUEUED)
        assertThat(waiting.pictures.map { it.title }).containsExactly("Works", "Broken link", "No servings").inOrder()

        assertThat(downloads.runDue()).isNull()
        val (works, broken) = added.recipeIds.map { t.repository.get(it)!! }
        assertThat(works.coverImagePath).startsWith("covers/")
        assertThat(broken.coverImagePath).isNull()
        // The one waiting for review got its picture in its draft.
        assertThat(dao.job(added.reviewIds.single())!!.toModel().draft?.coverPath).startsWith("covers/")
        val done = entry(added)
        assertThat(done.status).isEqualTo(ImportStatus.NEEDS_INPUT)
        assertThat(done.problem).isEqualTo(ImportProblem.PICTURES_FAILED)
        assertThat(done.pictures.map { it.state }).containsExactly(PictureState.DONE, PictureState.FAILED, PictureState.DONE).inOrder()
    }

    @Test fun allInAndTheEntryGoes() = runTest {
        val added = addAll(file(json(recipe("Works", "\"image\": \"https://example.com/ok.png\","))))
        downloads.runDue()
        assertThat(entry(added).status).isEqualTo(ImportStatus.SAVED)
        assertThat(t.repository.get(added.recipeIds.single())!!.coverImagePath).isNotNull()
    }

    @Test fun retryTriesTheFailedOnesAgain() = runTest {
        val added = addAll(file(json(recipe("Later", "\"image\": \"https://example.com/missing.jpg\","))))
        downloads.runDue()
        assertThat(entry(added).problem).isEqualTo(ImportProblem.PICTURES_FAILED)
        queue.retry(added.picturesId!!)
        val again = entry(added)
        assertThat(again.status).isEqualTo(ImportStatus.QUEUED)
        assertThat(again.pictures.single().state).isEqualTo(PictureState.WAITING)
        downloads.runDue()
        assertThat(fetched.count { it == "/missing.jpg" }).isEqualTo(2)
    }

    @Test fun offlineItWaitsAndNothingFails() = runTest {
        online = false
        val added = addAll(file(json(recipe("Later", "\"image\": \"https://example.com/ok.png\","))))
        assertThat(entry(added).status).isEqualTo(ImportStatus.WAITING_NETWORK)
        assertThat(downloads.runDue()).isNotNull()
        assertThat(fetched).isEmpty()
        online = true
        downloads.runDue()
        assertThat(t.repository.get(added.recipeIds.single())!!.coverImagePath).isNotNull()
    }

    @Test fun withTheSettingOffNothingIsDownloaded() = runTest {
        allowed = false
        val added = addAll(file(json(recipe("Plain", "\"image\": \"https://example.com/ok.png\","))))
        assertThat(added.picturesId).isNull()
        assertThat(downloads.runDue()).isNull()
        assertThat(fetched).isEmpty()
        assertThat(t.repository.get(added.recipeIds.single())!!.coverImagePath).isNull()
        // A page import's picture too.
        assertThat(draftPictures.save("https://example.com/ok.png")).isNull()
    }

    @Test fun undoStopsTheDownloads() = runTest {
        val added = addAll(file(json(recipe("Gone", "\"image\": \"https://example.com/ok.png\","))))
        bundles.undo(added)
        assertThat(entry(added).status).isEqualTo(ImportStatus.DISCARDED)
        assertThat(downloads.runDue()).isNull()
        assertThat(fetched).isEmpty()
        // The snackbar's Undo carries the entry, and an older one without it still reads.
        assertThat(AddedRecipes.decode(added.encode())).isEqualTo(added)
        assertThat(AddedRecipes.decode("a,b|c")).isEqualTo(AddedRecipes(listOf("a", "b"), listOf("c")))
    }

    @Test fun aCoverAddedMeanwhileStays() = runTest {
        val added = addAll(file(json(recipe("Mine", "\"image\": \"https://example.com/ok.png\","))))
        val id = added.recipeIds.single()
        val own = t.covers.importBytes(png)
        t.repository.save(t.repository.get(id)!!.copy(coverImagePath = own))
        downloads.runDue()
        assertThat(t.repository.get(id)!!.coverImagePath).isEqualTo(own)
        assertThat(entry(added).status).isEqualTo(ImportStatus.SAVED)
        assertThat(fetched).isEmpty()
    }

    @Test fun addPhotoFillsOneThatFailed() = runTest {
        val added = addAll(file(json(recipe("Broken", "\"image\": \"https://example.com/missing.jpg\","))))
        downloads.runDue()
        // Robolectric's ImageDecoder can't open a content Uri; the picked photo is saved the way any cover is.
        val photo = t.covers.importBytes(png)
        downloads.usePicture(added.picturesId!!, 0, photo)
        assertThat(t.repository.get(added.recipeIds.single())!!.coverImagePath).isEqualTo(photo)
        assertThat(entry(added).status).isEqualTo(ImportStatus.SAVED)
    }

    @Test fun aZipsImageFileComesFirstAndItsLinkIsTheFallback() = runTest {
        val text = json(
            recipe("In the zip", "\"image_file\": \"photos/soup.png\", \"image\": \"https://example.com/ok-unused.png\","),
            recipe("Not in the zip", "\"image_file\": \"photos/missing.png\", \"image\": \"https://example.com/ok-fallback.png\","),
            recipe("Nowhere", "\"image_file\": \"photos/missing.png\","),
        )
        val opened = bundles.open(zip(mapOf("recipes.json" to text.encodeToByteArray(), "photos/soup.png" to png))) as OpenedRecipeFile.Drafts
        assertThat(opened.recipes.map { it.cover != null }).containsExactly(true, false, false).inOrder()
        // A missing file with a link to fall back on isn't a problem; with none, it's a picture to look at.
        assertThat(opened.recipes.map { it.needs }).containsExactly(emptySet<ReviewNeed>(), emptySet<ReviewNeed>(), setOf(ReviewNeed.PICTURE)).inOrder()
        val added = bundles.add(opened, opened.recipes.map { it.id }.toSet())
        assertThat(entry(added).pictures.map { it.url }).containsExactly("https://example.com/ok-fallback.png")
        downloads.runDue()
        assertThat(added.recipeIds.map { t.repository.get(it)!!.coverImagePath != null }).containsExactly(true, true).inOrder()
        assertThat(fetched).containsExactly("/ok-fallback.png")
    }

    @Test fun aRecipeFromTheTemplateSurvivesSharingToAnotherPhone() = runTest {
        val added = addAll(
            zip(
                mapOf(
                    "recipes.json" to json(
                        recipe(
                            "Margherita pizza",
                            "\"image_file\": \"pizza.png\",",
                            extra = "\"cuisine\": \"Italian\", \"course\": \"Mains\", \"tags\": [\"weekend\"], \"total_minutes\": 110, \"source_name\": \"Example Kitchen\",",
                        ),
                    ).encodeToByteArray(),
                    "pizza.png" to png,
                ),
            ),
        )
        val original = t.repository.get(added.recipeIds.single())!!
        assertThat(original.origin).isEqualTo(Origin.AI_CONVERTED)

        val other = TestDb()
        try {
            val sent = ByteArrayOutputStream().also { files(t).write(listOf(original.id), includeNotes = true, out = it) }.toByteArray()
            val receiving = files(other)
            val opened = receiving.open(sent.inputStream()) as OpenedRecipeFile.Ok
            val copy = other.repository.get(receiving.add(opened, opened.recipes.map { it.id }.toSet()).single())!!
            receiving.close()
            assertThat(copy.title).isEqualTo("Margherita pizza")
            assertThat(copy.origin).isEqualTo(Origin.AI_CONVERTED)
            assertThat(copy.cuisine).isEqualTo("Italian")
            assertThat(copy.tags.filter { it.kind == TagKind.COURSE }.map { it.name }).containsExactly("Mains")
            assertThat(copy.tags.map { it.name }).contains("weekend")
            assertThat(copy.totalMin).isEqualTo(110)
            assertThat(copy.ingredients.map { it.originalText to it.groupLabel }).isEqualTo(original.ingredients.map { it.originalText to it.groupLabel })
            assertThat(copy.ingredients.first().groupLabel).isEqualTo("Main")
            assertThat(copy.coverImagePath).isNotNull()
            assertThat(other.covers.file(copy.coverImagePath!!).isFile).isTrue()
        } finally {
            other.close()
        }
    }

    private fun files(db: TestDb): RecipeFiles = runBlocking {
        val settings = DataStoreFactory.create(AppSettingsSerializer) { File(db.context.cacheDir, "pd-settings-${UUID.randomUUID()}.json") }
        val backups = RoomBackupRepository(db.context, db.db, settings, { db.now }, "1.0.0", DevicePrefs(db.context), FakeAppLanguage())
        RecipeFiles(db.db, backups, db.repository, CoverArchive(db.context), db.covers, DuplicateFinder(db.db), "1.0.0") { db.now }
    }
}
