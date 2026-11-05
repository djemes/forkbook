package app.forkbook.core.data.imports

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.TestDb
import app.forkbook.core.data.backup.CoverArchive
import app.forkbook.core.data.backup.OpenedRecipeFile
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.model.ImportStatus
import app.forkbook.core.model.ReviewNeed
import app.forkbook.core.network.HttpClientFactory
import app.forkbook.core.network.PageClient
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Phase 8.11: a recipe file's `image_pdf_page`, and the PDF picked on its checklist. The PDFs are made here with
 * PdfBox, with JPEG photos on known pages, so what's found can be checked by its colour.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfPicturesTest {
    private val t = TestDb()
    private val pages = PageClient(HttpClientFactory.create("Test", MockEngine { respond("", HttpStatusCode.NotFound) }))
    private val notifier = object : Notifier(t.context) {
        override fun appInForeground() = false
    }
    private val notifications = ImportNotifications(t.context, notifier, t.settings)
    private val discards = ImportDiscards(t.db, {}, t.covers, notifications, t.books)
    private val archive = CoverArchive(t.context)
    private val downloads = PictureDownloads(t.db, DraftPictures(pages, t.covers), t.covers, t.repository, {}, { false }) { t.now }
    private val bundles = RecipeBundles(t.db, archive, t.repository, t.covers, downloads, DuplicateFinder(t.db), discards, t.books) { t.now }
    private val matcher = PdfPictureMatcher(archive, AndroidPdfBooks(t.context))
    private val dao = t.db.importDao()

    @After fun tearDown() {
        archive.stage(CoverArchive.RECIPE_FILE_STAGING).deleteRecursively()
        File(t.context.filesDir, "covers").deleteRecursively()
        File(t.context.filesDir, "cookbooks").deleteRecursively()
        t.close()
    }

    /** A photo of one colour, as a JPEG. */
    private fun jpeg(color: Int, w: Int = 640, h: Int = 480): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(Bitmap.CompressFormat.JPEG, 90, it)
    }.toByteArray()

    /** A picture on a page: its colour, and where it's drawn in points from the bottom left (A4 is 595 × 842). */
    private class Drawn(val color: Int, val x: Float, val y: Float, val w: Float, val h: Float)

    private class Page(val title: String? = null, vararg val pictures: Drawn)

    private fun photo(color: Int) = Drawn(color, 60f, 300f, 475f, 356f)

    private fun pdf(vararg pages: Page): File {
        PDFBoxResourceLoader.init(t.context)
        val file = File(t.context.cacheDir, "${UUID.randomUUID()}.pdf")
        PDDocument().use { doc ->
            for (spec in pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { content ->
                    for (p in spec.pictures) {
                        val image = PDImageXObject(doc, ByteArrayInputStream(jpeg(p.color)), COSName.DCT_DECODE, 640, 480, 8, PDDeviceRGB.INSTANCE)
                        content.drawImage(image, p.x, p.y, p.w, p.h)
                    }
                    spec.title?.let {
                        content.beginText()
                        content.setFont(PDType1Font.HELVETICA_BOLD, 20f)
                        content.newLineAtOffset(60f, 760f)
                        content.showText(it)
                        content.endText()
                    }
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun recipe(name: String, page: Int) =
        """{"name": "$name", "servings": 4, "ingredients": [{"section": null, "items": ["200 g flour", "2 eggs"]}],""" +
            """ "steps": [{"section": null, "items": ["Mix.", "Bake."]}], "image_pdf_page": $page}"""

    private suspend fun opened(vararg recipes: String): OpenedRecipeFile.Drafts {
        val json = """{"format": "forkbook-recipes", "version": 1, "recipes": [${recipes.joinToString(",")}]}"""
        val file = File(t.context.cacheDir, UUID.randomUUID().toString()).apply { writeText(json) }
        return bundles.open(file) as OpenedRecipeFile.Drafts
    }

    private fun colorOf(file: File): Int {
        val bitmap = BitmapFactory.decodeFile(file.path)
        return bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
    }

    private fun near(actual: Int, expected: Int) = listOf(Color::red, Color::green, Color::blue).all { c -> kotlin.math.abs(c(actual) - c(expected)) < 24 }

    @Test fun eachRecipeTakesThePictureOnItsPageAndOneWithoutGoesToReview() = runTest {
        val book = pdf(
            Page("The Weeknight Kitchen"),
            Page("Lemon tart", photo(Color.RED), Drawn(Color.BLUE, 500f, 40f, 40f, 30f)),
            Page("Some notes on pastry"),
            Page("Roast chicken", photo(Color.GREEN)),
            Page("Green curry"),
        )
        val file = opened(recipe("Lemon tart", 2), recipe("Roast chicken", 4), recipe("Green curry", 5))
        assertThat(file.waitingOnPdf).isEqualTo(3)
        assertThat(file.recipes.map { it.needs }).containsExactly(emptySet<ReviewNeed>(), emptySet<ReviewNeed>(), emptySet<ReviewNeed>())

        val matched = matcher.withPdf(file, book) as PdfPicked.Matched
        assertThat(matched.found).isEqualTo(2)
        assertThat(matched.toChoose).isEqualTo(1)
        val rows = matched.file.recipes
        // The largest picture on the page, not the small one in its corner, taken as the PDF stores it.
        assertThat(near(colorOf(rows[0].cover!!), Color.RED)).isTrue()
        assertThat(near(colorOf(rows[1].cover!!), Color.GREEN)).isTrue()
        assertThat(rows[2].cover).isNull()
        assertThat(rows[2].needs).containsExactly(ReviewNeed.CHOOSE_PICTURE)
        assertThat(matched.file.waitingOnPdf).isEqualTo(1)

        val added = bundles.add(matched.file, rows.map { it.id }.toSet())
        assertThat(added.recipeIds).hasSize(2)
        assertThat(added.recipeIds.map { t.repository.get(it)!!.coverImagePath }).doesNotContain(null)
        val review = dao.job(added.reviewIds.single())!!
        assertThat(review.status).isEqualTo(ImportStatus.READY_FOR_REVIEW)
        val ref = review.toModel().draft!!.pdfPicture!!
        assertThat(ref.page).isEqualTo(5)
        // The PDF stays for review, until nothing uses it.
        val kept = t.books.pictureSource(ref.source)
        assertThat(kept).isNotNull()
        discards.discard(review.id)
        assertThat(t.books.pictureSource(ref.source)).isNotNull()
        discards.forget(review.id)
        assertThat(t.books.pictureSource(ref.source)).isNull()
    }

    @Test fun printedPageNumbersOffByTheFrontMatterStillFindThePictures() = runTest {
        // A cover and a contents page: the book's page 1 is the file's page 3.
        val book = pdf(
            Page("A Year of Baking"),
            Page("Contents"),
            Page("Introduction"),
            Page("Banana bread", photo(Color.YELLOW)),
            Page("Method, continued"),
            Page("Apple crumble", photo(Color.RED)),
            Page("Method, continued"),
            Page("Carrot cake", photo(Color.GREEN)),
        )
        val file = opened(recipe("Banana bread", 2), recipe("Apple crumble", 4), recipe("Carrot cake", 6))
        val matched = matcher.withPdf(file, book) as PdfPicked.Matched
        assertThat(matched.found).isEqualTo(3)
        assertThat(near(colorOf(matched.file.recipes[2].cover!!), Color.GREEN)).isTrue()
    }

    @Test fun twoPicturesAlikeOrAPageThatIsntThereAreChosenInReview() = runTest {
        val book = pdf(
            Page("Breakfast"),
            Page("Pancakes", Drawn(Color.RED, 40f, 300f, 250f, 190f), Drawn(Color.BLUE, 305f, 300f, 250f, 190f)),
        )
        val file = opened(recipe("Pancakes", 2), recipe("Waffles", 9))
        val matched = matcher.withPdf(file, book) as PdfPicked.Matched
        assertThat(matched.found).isEqualTo(0)
        assertThat(matched.file.recipes.map { it.needs }).containsExactly(setOf(ReviewNeed.CHOOSE_PICTURE), setOf(ReviewNeed.CHOOSE_PICTURE))
        // A page past the end is reviewed from the last page.
        assertThat(matched.file.drafts.values.map { it.draft.pdfPicture?.page }).containsExactly(2, 2)
    }

    @Test fun aFileThatIsntAPdfSaysSo() = runTest {
        val file = opened(recipe("Lemon tart", 2))
        val notPdf = File(t.context.cacheDir, "${UUID.randomUUID()}.pdf").apply { writeText("not a pdf") }
        assertThat(matcher.withPdf(file, notPdf)).isEqualTo(PdfPicked.Unreadable)
        // Nothing changed: it can be added without the pictures.
        assertThat(file.waitingOnPdf).isEqualTo(1)
    }
}
