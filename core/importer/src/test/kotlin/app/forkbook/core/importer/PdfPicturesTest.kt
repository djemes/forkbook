package app.forkbook.core.importer

import app.forkbook.core.importer.PdfPictureChoice.Reason
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Phase 8.11: which picture on a PDF page is a recipe's, and an offset between printed and file page numbers. */
class PdfPicturesTest {
    private fun picture(index: Int, box: PageBox, w: Int = 1200, h: Int = 900) = PagePicture(index, w, h, box)

    private fun page(number: Int, vararg pictures: PagePicture, text: String = "") = PdfPageContent(number, pictures.toList(), text)

    private val photo = PageBox(0.1f, 0.1f, 0.9f, 0.6f)
    private val textPage = { n: Int -> page(n, text = "Some words on page $n") }

    @Test fun theLargestPictureIsTheRecipes() {
        val logo = picture(0, PageBox(0.05f, 0.9f, 0.1f, 0.95f), 64, 64)
        val small = picture(1, PageBox(0.6f, 0.65f, 0.8f, 0.8f))
        val choice = PdfPictures.choose(page(12, logo, small, picture(2, photo)), textPage(11), textPage(13))
        assertThat(choice).isEqualTo(PdfPictureChoice.Found(12, picture(2, photo)))
    }

    @Test fun aPageWithoutAPictureIsDoubtful() {
        assertThat(PdfPictures.choose(page(4, text = "Lemon tart"), null, null)).isEqualTo(PdfPictureChoice.Doubtful(4, Reason.NONE))
        // Only things too small, too thin or too few pixels to be a cover.
        val rule = picture(0, PageBox(0f, 0.5f, 1f, 0.52f), 2000, 40)
        val icon = picture(1, PageBox(0.1f, 0.1f, 0.12f, 0.12f), 300, 300)
        val tiny = picture(2, PageBox(0.1f, 0.1f, 0.6f, 0.6f), 100, 100)
        assertThat(PdfPictures.choose(page(4, rule, icon, tiny), null, null)).isEqualTo(PdfPictureChoice.Doubtful(4, Reason.NONE))
    }

    @Test fun twoPicturesOfAboutTheSameSizeAreDoubtful() {
        val left = picture(0, PageBox(0.05f, 0.1f, 0.48f, 0.5f))
        val right = picture(1, PageBox(0.52f, 0.1f, 0.95f, 0.48f))
        assertThat(PdfPictures.choose(page(7, left, right), null, null)).isEqualTo(PdfPictureChoice.Doubtful(7, Reason.SEVERAL))
        // A much smaller second one doesn't count against it.
        val thumb = picture(1, PageBox(0.7f, 0.7f, 0.9f, 0.85f))
        assertThat(PdfPictures.choose(page(7, left, thumb), null, null)).isInstanceOf(PdfPictureChoice.Found::class.java)
    }

    @Test fun aFullPagePhotoIsFoundButAScannedBookIsNot() {
        val full = { n: Int -> page(n, picture(0, PageBox.WholePage, 2480, 3508)) }
        assertThat(PdfPictures.choose(full(9), textPage(8), textPage(10))).isInstanceOf(PdfPictureChoice.Found::class.java)
        assertThat(PdfPictures.choose(full(9), full(8), full(10))).isEqualTo(PdfPictureChoice.Doubtful(9, Reason.SCANNED))
        // The last page of a scanned book has a page on one side only.
        assertThat(PdfPictures.choose(full(9), full(8), null)).isEqualTo(PdfPictureChoice.Doubtful(9, Reason.SCANNED))
    }

    @Test fun aPictureReachingOffThePageCountsOnlyWhatShows() {
        val bleed = picture(0, PageBox(-0.2f, -0.1f, 0.3f, 0.2f))
        val usable = PdfPictures.usable(page(1, bleed))
        assertThat(usable.single().box).isEqualTo(PageBox(0f, 0f, 0.3f, 0.2f))
    }

    @Test fun titlesOnOrBesideTheirPageMeanNoOffset() {
        val text = mapOf(3 to "Lemon tart\nFor the pastry", 6 to "Roast chicken", 9 to "Pão de queijo")
        val recipes = listOf("Lemon tart" to 3, "Roast chicken" to 5, "Pão de Queijo" to 9)
        assertThat(PdfPictures.offset(recipes, 20) { text[it].orEmpty() }).isEqualTo(0)
    }

    @Test fun printedPageNumbersShiftedByTheFrontMatterAreFound() {
        // A cover, a title page and contents: printed page 1 is the file's page 5.
        val titles = listOf("Lemon tart", "Roast chicken", "Green curry", "Banana bread")
        val printed = listOf(10, 14, 18, 22)
        val text = printed.zip(titles).associate { (p, t) -> p + 4 to "$t\nServes 4" }
        val recipes = titles.zip(printed)
        assertThat(PdfPictures.offset(recipes, 60) { text[it].orEmpty() }).isEqualTo(4)
        // And the other way: the file starts partway into the book.
        val back = printed.zip(titles).associate { (p, t) -> p - 3 to t }
        assertThat(PdfPictures.offset(recipes, 60) { back[it].orEmpty() }).isEqualTo(-3)
    }

    @Test fun noOffsetWithoutTextOrWhenTheTitlesDisagree() {
        val recipes = listOf("Lemon tart" to 10, "Roast chicken" to 14, "Green curry" to 18)
        assertThat(PdfPictures.offset(recipes, 60) { "" }).isEqualTo(0)
        val scattered = mapOf(5 to "Some other words", 30 to "Lemon tart", 8 to "Roast chicken", 50 to "Green curry")
        assertThat(PdfPictures.offset(recipes, 60) { scattered[it].orEmpty() }).isEqualTo(0)
    }

    @Test fun aTitleMatchesWholeWordsAcrossLinesAccentsAndLigatures() {
        assertThat(PdfPictures.tidy("Pão  de\nQUEIJO")).isEqualTo("pao de queijo")
        assertThat(PdfPictures.tidy("Souﬄé")).isEqualTo("souffle")
        // "rice" isn't found inside "price".
        assertThat(PdfPictures.hasWords(PdfPictures.tidy("Full price list"), PdfPictures.tidy("Rice"))).isFalse()
        assertThat(PdfPictures.hasWords(PdfPictures.tidy("Rice\npudding, serves 4"), PdfPictures.tidy("Rice Pudding"))).isTrue()
    }

    @Test fun whereAPictureShowsOnATurnedPage() {
        // A4 in points, a picture at the top left quarter: x 0–297.5, y 421–842 (y counts up from the bottom).
        val xs = listOf(0f, 297.5f, 0f, 297.5f)
        val ys = listOf(421f, 421f, 842f, 842f)
        val a4 = listOf(0f, 0f, 595f, 842f)
        fun box(rotation: Int) = PdfPictures.boxOnPage(xs, ys, a4, rotation).let { b -> listOf(b.left, b.top, b.right, b.bottom).map { "%.2f".format(java.util.Locale.ROOT, it) } }
        assertThat(box(0)).containsExactly("0.00", "0.00", "0.50", "0.50").inOrder()
        // Turned a quarter clockwise, the top left goes to the top right.
        assertThat(box(90)).containsExactly("0.50", "0.00", "1.00", "0.50").inOrder()
        assertThat(box(180)).containsExactly("0.50", "0.50", "1.00", "1.00").inOrder()
        assertThat(box(270)).containsExactly("0.00", "0.50", "0.50", "1.00").inOrder()
        // A crop box that starts away from 0.
        val cropped = PdfPictures.boxOnPage(listOf(100f, 200f), listOf(100f, 300f), listOf(100f, 100f, 400f, 400f), 0)
        assertThat(cropped).isEqualTo(PageBox(0f, 0.5f, 0.25f, 1f))
    }
}
