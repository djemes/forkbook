package app.forkbook.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.backup.FileRecipe
import app.forkbook.core.data.backup.RecipeFileProblem
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.ReviewNeed
import app.forkbook.ui.recipefile.RecipeFileActions
import app.forkbook.ui.recipefile.RecipeFileScreen
import app.forkbook.ui.recipefile.RecipeFileState
import app.forkbook.ui.share.PaperSize
import app.forkbook.ui.share.PdfLabels
import app.forkbook.ui.share.RecipePdf
import app.forkbook.ui.share.RecipePdfContent
import app.forkbook.ui.share.ShareActions
import app.forkbook.ui.share.ShareFormat
import app.forkbook.ui.share.ShareSheetContent
import app.forkbook.ui.share.ShareState
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** Phase 8.4: the Share sheet, a recipe file's checklist, and a recipe's PDF page (IMP-14, IMP-15). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ShareScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"
    private val phone get() = size == ScreensScreenshotTest.ScreenSize.PHONE

    private fun capture(file: String, fontScale: Float = 1f, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("${size.window}-${if (night) "night" else "notnight"}-${size.density}")
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(fontScale)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { ForkbookTheme(darkTheme = night) { content() } } }
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("src/test/screenshots/screens/${file}.png")
        }
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(1f)
    }

    @Composable
    private fun Sheet(state: ShareState) = Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        ShareSheetContent(state, ShareActions())
    }

    private val one = ShareState(ids = listOf("curry"), titles = listOf("Weeknight chicken curry"), anyNotes = true)
    private val many = ShareState(
        ids = listOf("a", "b", "c"),
        titles = listOf("Weeknight chicken curry", "Focaccia", "Plenty's pasta"),
        format = ShareFormat.PDF,
        includeNotes = true,
        anyNotes = true,
        anyPersonal = true,
    )

    @Test fun shareOne() = capture("${name}_share_sheet") { Sheet(one) }

    @Test fun shareSeveralAsPdf() = capture("${name}_share_sheet_pdf") { Sheet(many) }

    @Test fun shareLargeText() {
        if (!phone) return
        capture("${name}_share_sheet_font200", fontScale = 2f) { Sheet(many) }
    }

    private val checklist = RecipeFileState(
        loaded = true,
        recipes = listOf(
            FileRecipe("1", "Weeknight chicken curry", null, duplicateOf = null),
            FileRecipe("2", "Focaccia with rosemary and sea salt", null, duplicateOf = "x"),
            FileRecipe("3", "Pão de queijo", null, duplicateOf = null),
            FileRecipe("4", "Lemon tart", null, duplicateOf = null),
        ),
        picked = setOf("1", "3", "4"),
    )

    @Test fun recipeFile() = capture("${name}_recipe_file") { RecipeFileScreen(checklist, RecipeFileActions()) }

    /** Recipe JSON in bulk (Phase 8.8): rows that need a look say why. */
    private val bulk = RecipeFileState(
        loaded = true,
        json = true,
        recipes = listOf(
            FileRecipe("1", "Weeknight chicken curry", null, duplicateOf = null),
            FileRecipe("2", "Focaccia with rosemary and sea salt", null, duplicateOf = null, needs = setOf(ReviewNeed.NO_SERVINGS, ReviewNeed.NO_AMOUNT), noAmount = 2),
            FileRecipe("3", "Pão de queijo", null, duplicateOf = "x", needs = setOf(ReviewNeed.DUPLICATE)),
            FileRecipe("4", "Lemon tart", null, duplicateOf = null, needs = setOf(ReviewNeed.PICTURE)),
        ),
        picked = setOf("1", "2", "4"),
    )

    @Test fun bulkJson() = capture("${name}_bulk_json") { RecipeFileScreen(bulk, RecipeFileActions()) }

    @Test fun bulkJsonLargeText() {
        if (!phone) return
        capture("${name}_bulk_json_font200", fontScale = 2f) { RecipeFileScreen(bulk, RecipeFileActions()) }
    }

    @Test fun recipeFileLargeText() {
        if (!phone) return
        capture("${name}_recipe_file_font200", fontScale = 2f) { RecipeFileScreen(checklist, RecipeFileActions()) }
    }

    @Test fun recipeFileIsBackup() = capture("${name}_recipe_file_backup") {
        RecipeFileScreen(RecipeFileState(loaded = true, problem = RecipeFileProblem.IS_BACKUP), RecipeFileActions())
    }

    /** Recipe format 2 (Phase 8.17): an older AI template's answer, and rows with lines to check or parts off the format. */
    @Test fun recipeFileOlderTemplate() = capture("${name}_recipe_file_older_template") {
        RecipeFileScreen(RecipeFileState(loaded = true, problem = RecipeFileProblem.OLDER_TEMPLATE), RecipeFileActions())
    }

    @Test fun bulkJsonFormatTwo() = capture("${name}_bulk_json_format2") {
        RecipeFileScreen(
            RecipeFileState(
                loaded = true,
                json = true,
                recipes = listOf(
                    FileRecipe("1", "Lemon chicken with herb yogurt", null, duplicateOf = null),
                    FileRecipe("2", "Weeknight stew", null, duplicateOf = null, needs = setOf(ReviewNeed.UNCLEAR_LINES), unclear = 2),
                    FileRecipe("3", "Lemon tart", null, duplicateOf = null, needs = setOf(ReviewNeed.FORMAT)),
                ),
                picked = setOf("1", "2", "3"),
            ),
            RecipeFileActions(),
        )
    }

    /** The PDF's page, drawn as it is into the PDF; once, since paper has no dark theme or window size. */
    @Test fun pdfPage() {
        if (!phone || night) return
        RuntimeEnvironment.setQualifiers("${size.window}-notnight-${size.density}")
        val res = RuntimeEnvironment.getApplication().resources
        val recipe = SampleRecipes.curryMatched
        val labels = PdfLabels("Ingredients", "Steps", "Nutrition per serving", "Notes", "Made with Forkbook")
        val pdf = RecipePdf(labels, PaperSize.A4, Locale.US)
        // A stand-in photo, wider than the box, so the crop shows: warm bands like a dish on a table.
        val photo = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(Color.rgb(0xE9, 0xB8, 0x6B))
            val paint = android.graphics.Paint().apply { color = Color.rgb(0xB9, 0x5A, 0x22) }
            c.drawCircle(600f, 400f, 300f, paint)
            paint.color = Color.rgb(0xF3, 0xE3, 0xC3)
            c.drawCircle(600f, 400f, 170f, paint)
        }
        val content = RecipePdfContent.from(recipe, SampleRecipes.curryResult, res, Locale.US, EnergyUnit.KCAL, cover = photo)
        val scale = 2
        val bitmap = Bitmap.createBitmap(PaperSize.A4.width * scale, PaperSize.A4.height * scale, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            scale(scale.toFloat(), scale.toFloat())
            pdf.drawPage(this, content)
        }
        bitmap.captureRoboImage("src/test/screenshots/screens/pdf_page.png")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
