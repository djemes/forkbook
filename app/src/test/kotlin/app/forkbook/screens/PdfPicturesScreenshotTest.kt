package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.backup.FileRecipe
import app.forkbook.core.data.recipe.DraftRecipes
import app.forkbook.core.importer.PageBox
import app.forkbook.core.importer.PagePicture
import app.forkbook.core.model.DraftIngredient
import app.forkbook.core.model.DraftStep
import app.forkbook.core.model.PdfPictureRef
import app.forkbook.core.model.RecipeDraft
import app.forkbook.core.model.ReviewNeed
import app.forkbook.testing.TestImages
import app.forkbook.ui.editor.EditorActions
import app.forkbook.ui.editor.EditorForm
import app.forkbook.ui.editor.EditorUiState
import app.forkbook.ui.editor.RecipeEditorScreen
import app.forkbook.ui.editor.ReviewState
import app.forkbook.ui.pdfpicture.CropPage
import app.forkbook.ui.pdfpicture.PdfPictureActions
import app.forkbook.ui.pdfpicture.PdfPictureScreen
import app.forkbook.ui.pdfpicture.PdfPictureState
import app.forkbook.ui.pdfpicture.PickerPage
import app.forkbook.ui.pdfpicture.PickerPicture
import app.forkbook.ui.recipefile.PdfResult
import app.forkbook.ui.recipefile.PdfStep
import app.forkbook.ui.recipefile.RecipeFileActions
import app.forkbook.ui.recipefile.RecipeFileScreen
import app.forkbook.ui.recipefile.RecipeFileState
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

/** Phase 8.11: Pick the PDF on a recipe file's checklist, From the PDF in review, the picker and its crop. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PdfPicturesScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    @Before fun images() = TestImages.install()

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"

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

    private val thumb: File = File.createTempFile("thumb", ".jpg")

    private val rows = listOf(
        FileRecipe("1", "Lemon tart", null, duplicateOf = null),
        FileRecipe("2", "Roast chicken with lemon and thyme", null, duplicateOf = null),
        FileRecipe("3", "Green curry", null, duplicateOf = null),
        FileRecipe("4", "Banana bread", null, duplicateOf = null),
    )

    private val before = RecipeFileState(loaded = true, recipes = rows, picked = rows.map { it.id }.toSet(), json = true, pdf = PdfStep(waiting = 4))

    private val after = before.copy(
        recipes = rows.mapIndexed { i, r -> if (i == 2) r.copy(needs = setOf(ReviewNeed.CHOOSE_PICTURE)) else r.copy(cover = thumb) },
        pdf = PdfStep(waiting = 1, result = PdfResult.Matched(found = 3, toChoose = 1)),
    )

    @Test fun checklist() = capture("${name}_pdf_checklist") { RecipeFileScreen(before, RecipeFileActions()) }

    @Test fun checklistMatched() = capture("${name}_pdf_checklist_found") { RecipeFileScreen(after, RecipeFileActions()) }

    @Test fun review() = capture("${name}_pdf_review") {
        var n = 0
        val draft = RecipeDraft(
            title = "Green curry",
            servings = 4.0,
            ingredients = listOf(DraftIngredient("400 ml coconut milk"), DraftIngredient("2 tbsp green curry paste")),
            steps = listOf(DraftStep("Simmer for 20 minutes.")),
            pdfPicture = PdfPictureRef("s", 12),
        )
        val recipe = DraftRecipes.toRecipe(draft) { it }
        val form = EditorForm.from(recipe, Locale.US) { "row${n++}" }
        RecipeEditorScreen(
            EditorUiState(loaded = true, isNew = true, form = form, review = ReviewState.of("j", draft, null, recipe, pdf = draft.pdfPicture)),
            EditorActions(),
            remember { SnackbarHostState() },
        )
    }

    private val picker = PdfPictureState(
        loaded = true,
        pageCount = 40,
        pages = listOf(
            PickerPage(11, thumb, ready = true),
            PickerPage(
                12,
                thumb,
                listOf(
                    PickerPicture(PagePicture(0, 1200, 900, PageBox(0.1f, 0.1f, 0.9f, 0.6f)), thumb),
                    PickerPicture(PagePicture(1, 800, 800, PageBox(0.1f, 0.65f, 0.4f, 0.9f)), thumb),
                ),
                ready = true,
            ),
            PickerPage(13),
        ),
    )

    @Test fun pickerScreen() = capture("${name}_pdf_picker") { PdfPictureScreen(picker, PdfPictureActions()) }

    @Test fun crop() = capture("${name}_pdf_crop") {
        PdfPictureScreen(PdfPictureState(loaded = true, pageCount = 40, crop = CropPage(12, thumb, 1131, 1600, PageBox(0.1f, 0.12f, 0.9f, 0.55f))), PdfPictureActions())
    }

    @Test fun largeText() {
        if (size != ScreensScreenshotTest.ScreenSize.PHONE) return
        capture("${name}_pdf_checklist_font200", fontScale = 2f) { RecipeFileScreen(after, RecipeFileActions()) }
        capture("${name}_pdf_picker_font200", fontScale = 2f) { PdfPictureScreen(picker, PdfPictureActions()) }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
