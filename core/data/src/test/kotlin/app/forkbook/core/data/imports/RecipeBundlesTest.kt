package app.forkbook.core.data.imports

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.TestDb
import app.forkbook.core.data.backup.CoverArchive
import app.forkbook.core.data.backup.OpenedRecipeFile
import app.forkbook.core.data.backup.RecipeFileProblem
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.ReviewNeed
import app.forkbook.core.model.Step
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import com.google.common.truth.Truth.assertThat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Phase 8.8: recipe JSON and zips of it, through the checklist into the Library or Imports. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecipeBundlesTest {
    private val t = TestDb()
    private val pages = PageClient(HttpClientFactory.create("Test", MockEngine { respond("", HttpStatusCode.NotFound) }))
    private val notifier = object : Notifier(t.context) {
        override fun appInForeground() = false
    }
    private val notifications = ImportNotifications(t.context, notifier, t.settings)
    private val discards = ImportDiscards(t.db, {}, t.covers, notifications, t.books)
    private val archive = CoverArchive(t.context)
    private val downloads = PictureDownloads(t.db, DraftPictures(pages, t.covers), t.covers, t.repository, {}, { false }) { t.now }
    private val bundles = RecipeBundles(t.db, archive, t.repository, t.covers, downloads, DuplicateFinder(t.db), discards, AndroidPdfBooks(t.context), t.books) { t.now }
    private val dao = t.db.importDao()

    @After fun tearDown() {
        archive.stage(CoverArchive.RECIPE_FILE_STAGING).deleteRecursively()
        File(t.context.filesDir, "covers").deleteRecursively()
        t.close()
    }

    private val png: ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private fun recipe(name: String, image: String? = null, servings: String = "4 servings", ingredients: String = "\"200 g rice\", \"1 onion\"") =
        """{"@type":"Recipe","name":"$name","recipeYield":"$servings",${image?.let { "\"image\":\"$it\"," }.orEmpty()}""" +
            """"recipeIngredient":[$ingredients],"recipeInstructions":[{"@type":"HowToStep","text":"Cook it."}]}"""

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

    private suspend fun opened(file: File) = bundles.open(file) as OpenedRecipeFile.Drafts

    @Test fun aMixedBulkFileAddsTheCleanOnesAndSendsTheRestToReview() = runTest {
        val broken = Base64.getEncoder().encodeToString(ByteArray(400) { 3 })
        val text = "﻿[" + listOf(
            recipe("Clean rice"),
            recipe("Clean beans", ingredients = "\"400 g beans\", \"salt, to taste\""),
            recipe("No servings", servings = ""),
            recipe("Flour", ingredients = "\"flour\", \"2 eggs\""),
            recipe("Broken picture", image = "data:image/png;base64,$broken"),
        ).joinToString(",") + "]"
        val file = opened(file(text))
        assertThat(file.recipes.map { it.title }).containsExactly("Clean rice", "Clean beans", "No servings", "Flour", "Broken picture").inOrder()
        assertThat(file.recipes.map { it.needs }).containsExactly(
            emptySet<ReviewNeed>(),
            emptySet<ReviewNeed>(),
            setOf(ReviewNeed.NO_SERVINGS),
            setOf(ReviewNeed.NO_AMOUNT),
            setOf(ReviewNeed.PICTURE),
        ).inOrder()
        assertThat(file.recipes[3].noAmount).isEqualTo(1)

        val added = bundles.add(file, file.recipes.map { it.id }.toSet())
        assertThat(added.recipeIds).hasSize(2)
        assertThat(added.recipeIds.map { t.repository.get(it)?.title }).containsExactly("Clean rice", "Clean beans").inOrder()
        assertThat(added.reviewIds).hasSize(3)
        val jobs = added.reviewIds.map { dao.job(it)!!.toModel() }
        assertThat(jobs.map { it.status }.toSet()).containsExactly(ImportStatus.READY_FOR_REVIEW)
        assertThat(jobs.map { it.draft?.title }).containsExactly("No servings", "Flour", "Broken picture").inOrder()
        assertThat(jobs.last().draft?.pictureFailed).isTrue()

        bundles.undo(added)
        assertThat(added.recipeIds.mapNotNull { t.repository.get(it) }).isEmpty()
        assertThat(added.reviewIds.map { dao.job(it)?.status }.toSet()).containsExactly(ImportStatus.DISCARDED)
    }

    @Test fun onlyThePickedOnesAreAdded() = runTest {
        val file = opened(file("[" + recipe("One") + "," + recipe("Two") + "]"))
        val added = bundles.add(file, setOf(file.recipes[1].id))
        assertThat(added.recipeIds.map { t.repository.get(it)?.title }).containsExactly("Two")
        assertThat(added.reviewIds).isEmpty()
    }

    @Test fun aBase64PictureBecomesTheCover() = runTest {
        val file = opened(file(recipe("Rice", image = "data:image/png;base64," + Base64.getEncoder().encodeToString(png))))
        assertThat(file.recipes.single().cover).isNotNull()
        assertThat(file.recipes.single().needs).isEmpty()
        val added = bundles.add(file, file.recipes.map { it.id }.toSet())
        val cover = t.repository.get(added.recipeIds.single())?.coverImagePath
        assertThat(cover).startsWith("covers/")
        // Saved again as a JPEG, never kept as it came.
        assertThat(t.covers.file(cover!!).readBytes().take(2)).containsExactly(0xFF.toByte(), 0xD8.toByte()).inOrder()
    }

    @Test fun aZipBundleFindsPicturesByName() = runTest {
        val json = "[" + recipe("Soup", image = "soup.png") + "," + recipe("Stew", image = "photos/stew.png") + "," + recipe("Pie", image = "missing.jpg") + "]"
        val file = opened(zip(mapOf("recipes/all.json" to json.encodeToByteArray(), "recipes/soup.png" to png, "photos/stew.png" to png, "notes.txt" to "hi".encodeToByteArray())))
        assertThat(file.recipes.map { it.title }).containsExactly("Soup", "Stew", "Pie").inOrder()
        assertThat(file.recipes.map { it.cover != null }).containsExactly(true, true, false).inOrder()
        assertThat(file.recipes[2].needs).containsExactly(ReviewNeed.PICTURE)
        val added = bundles.add(file, file.recipes.map { it.id }.toSet())
        assertThat(added.recipeIds.mapNotNull { t.repository.get(it)?.coverImagePath }).hasSize(2)
        assertThat(added.reviewIds).hasSize(1)
    }

    @Test fun aPictureThatIsNotOneIsFlagged() = runTest {
        val notPicture = "GIF89a, not a picture Forkbook reads".encodeToByteArray()
        val file = opened(zip(mapOf("r.json" to recipe("Soup", image = "soup.png").encodeToByteArray(), "soup.png" to notPicture)))
        assertThat(file.recipes.single().cover).isNull()
        assertThat(file.recipes.single().needs).containsExactly(ReviewNeed.PICTURE)
    }

    @Test fun aRecipeAlreadyHereIsADuplicate() = runTest {
        val lines = listOf(Ingredient("i1", "200 g rice"), Ingredient("i2", "1 onion"))
        t.repository.save(Recipe(id = "r1", title = "Clean rice", servings = 4.0, ingredients = lines, steps = listOf(Step("s1", "Cook it."))))
        val file = opened(file(recipe("Clean rice")))
        assertThat(file.recipes.single().duplicateOf).isEqualTo("r1")
        assertThat(file.recipes.single().needs).containsExactly(ReviewNeed.DUPLICATE)
    }

    @Test fun aForkbookFileOrWordsAreLeftToTheirReader() = runTest {
        assertThat(bundles.open(zip(mapOf("manifest.json" to "{}".encodeToByteArray(), "forkbook.json" to "{}".encodeToByteArray())))).isNull()
        assertThat(bundles.open(file("Just some words, no recipe."))).isNull()
    }

    @Test fun aZipWithNoRecipesSaysSo() = runTest {
        val opened = bundles.open(zip(mapOf("readme.txt" to "hello".encodeToByteArray())))
        assertThat((opened as OpenedRecipeFile.Rejected).problem).isEqualTo(RecipeFileProblem.EMPTY)
    }

    @Test fun pastedTextWithSeveralRecipesReadsTheSame() = runTest {
        val opened = bundles.openText("Here you go:\n```json\n[" + recipe("A") + "," + recipe("B") + "]\n```") as OpenedRecipeFile.Drafts
        assertThat(opened.recipes.map { it.title }).containsExactly("A", "B").inOrder()
    }
}
