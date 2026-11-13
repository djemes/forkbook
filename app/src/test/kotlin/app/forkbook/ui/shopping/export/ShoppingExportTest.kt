package app.forkbook.ui.shopping.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.R
import app.forkbook.core.domain.shopping.ShoppingRows
import app.forkbook.core.model.ShoppingView
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.share.PaperSize
import app.forkbook.ui.shopping.ShoppingSamples
import com.github.takahirom.roborazzi.captureRoboImage
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.util.Locale

/** Phase 8.17, §8: the shopping list's text export against a golden string, and the PDF's pages drawn to a PNG. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "en-rUS")
class ShoppingExportTest {

    private val res = ApplicationProvider.getApplicationContext<Context>().resources
    private val date = LocalDate.of(2026, 11, 12)

    private fun list(view: ShoppingView = ShoppingView.BY_AISLE, collapsed: List<String> = emptyList()) =
        ShoppingRows.list(ShoppingSamples.items, ShoppingRows.Options(view, UnitSystem.US, collapsed = collapsed))

    @Test fun textIsOneLinePerItemUnderPlainAisleHeadings() {
        val content = ShoppingExport.content(list(), ExportOptions(ExportFormat.TEXT), res, date)
        assertThat(ShoppingExport.text(content, res)).isEqualTo(
            """
            Shopping list · Nov 12, 2026
            From: Shawarma, Tzatziki, Lentil soup, Garlic bread and Roast potatoes

            Fruit and vegetables
            ☐ Garlic · 15 cloves (about 2 heads)
            ☐ Lemon · 3
            ☐ Red onion · 2 (you need 1½)
            ☐ Cucumber · 1

            Meat and fish
            ☐ Chicken thigh · 1⅓ lb

            Dairy and eggs
            ☐ Greek yogurt · 1⅛ lb

            Pantry
            ☐ Olive oil · ½ cup + 1 tbsp
            ☐ Red lentils · 7 oz

            Spices and seasonings
            ☐ Ground turmeric · 1½ tsp
            ☐ Salt · 1 tsp

            Household
            ☐ Paper towels

            """.trimIndent(),
        )
    }

    @Test fun theCartIsLeftOutUnlessAskedForAndTickedItemsShowTicked() {
        val without = ShoppingExport.content(list(), ExportOptions(ExportFormat.TEXT), res, date)
        assertThat(without.sections.map { it.heading }).doesNotContain(res.getString(R.string.shopping_export_in_cart))

        val with = ShoppingExport.content(list(), ExportOptions(ExportFormat.TEXT, leaveOutCart = false), res, date)
        assertThat(with.sections.last().heading).isEqualTo("In cart")
        assertThat(ShoppingExport.text(with, res)).endsWith("In cart\n☑ Baguette · 1\n☑ Coffee\n")
        assertThat(with.count).isEqualTo(without.count + 2)
    }

    @Test fun aToZHasNoHeadingsAndStaplesGoUnderProbablyHave() {
        val content = ShoppingExport.content(list(ShoppingView.A_TO_Z, collapsed = listOf("salt")), ExportOptions(ExportFormat.TEXT), res, date)
        assertThat(content.sections.map { it.heading }).containsExactly(null, "Probably have").inOrder()
        assertThat(content.sections.last().rows.map { it.text }).containsExactly("Salt · 1 tsp")
        // What a row is for goes with it, for the PDF; the text keeps one line per item.
        assertThat(content.sections.first().rows.first { it.text.startsWith("Lemon") }.uses).isEqualTo("for juice and zest")
        assertThat(ShoppingExport.text(content, res)).doesNotContain("for juice")
    }

    @Test fun theFileIsNamedLikeARecipeFile() {
        assertThat(ShoppingExport.fileName(date, ExportFormat.PDF, res)).isEqualTo("Forkbook 2026-11-12 Shopping list.pdf")
    }

    @Test fun aListWithNothingFromRecipesSaysNoFromLine() {
        val typed = ShoppingRows.list(listOf(ShoppingSamples.typed("Paper towels")), ShoppingRows.Options(system = UnitSystem.US))
        val content = ShoppingExport.content(typed, ExportOptions(), res, date)
        assertThat(content.recipes).isNull()
        assertThat(ShoppingExport.text(content, res)).isEqualTo("Shopping list · Nov 12, 2026\n\nHousehold\n☐ Paper towels\n")
    }

    /** Robolectric can't write PDFs; the page is drawn to a PNG instead, and the file itself is checked on the emulator. */
    @Test fun thePdfPageIsDrawn() {
        val content = ShoppingExport.content(list(collapsed = listOf("salt")), ExportOptions(leaveOutCart = false), res, date)
        val scale = 2
        val pages = mutableListOf<Bitmap>()
        val pdf = ShoppingPdf(ShoppingPdfLabels(res.getString(R.string.share_pdf_made_with)) { res.getString(R.string.shopping_export_page, it) }, PaperSize.LETTER, Locale.US)
        val count = pdf.draw(
            content,
            start = {
                val bitmap = Bitmap.createBitmap(PaperSize.LETTER.width * scale, PaperSize.LETTER.height * scale, Bitmap.Config.ARGB_8888)
                pages += bitmap
                Canvas(bitmap).apply {
                    drawColor(Color.WHITE)
                    scale(scale.toFloat(), scale.toFloat())
                }
            },
            finish = {},
        )
        assertThat(count).isEqualTo(pages.size)
        pages.first().captureRoboImage("src/test/screenshots/screens/shopping_export_pdf_page.png")
    }

    @Test fun aLongListRunsOntoMorePagesEachWithItsNumber() {
        val many = ShoppingRows.list((1..90).map { ShoppingSamples.typed("Item $it") }, ShoppingRows.Options(ShoppingView.A_TO_Z, UnitSystem.US))
        val content = ShoppingExport.content(many, ExportOptions(), res, date)
        val numbers = mutableListOf<Int>()
        val pdf = ShoppingPdf(ShoppingPdfLabels("Made with Forkbook") { "Page $it" }, PaperSize.A4, Locale.US)
        val count = pdf.draw(content, start = { numbers += it; Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)) }, finish = {})
        assertThat(count).isAtLeast(2)
        assertThat(numbers).isEqualTo((1..count).toList())
    }
}
