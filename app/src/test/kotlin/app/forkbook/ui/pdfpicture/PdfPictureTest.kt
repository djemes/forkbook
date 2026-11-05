package app.forkbook.ui.pdfpicture

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import app.forkbook.ui.editor.ReviewGap
import app.forkbook.ui.editor.ReviewState
import app.forkbook.ui.recipefile.PdfResult
import app.forkbook.ui.recipefile.PdfStep
import app.forkbook.ui.recipefile.RecipeFileActions
import app.forkbook.ui.recipefile.RecipeFileScreen
import app.forkbook.ui.recipefile.RecipeFileState
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/** Phase 8.11: Pick the PDF on a recipe file's checklist, From the PDF in review, the picker and its crop frame. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class PdfPictureTest {

    @get:Rule val compose = createComposeRule()

    @Before fun images() = TestImages.install()

    private val rows = listOf(
        FileRecipe("1", "Lemon tart", null, duplicateOf = null),
        FileRecipe("2", "Roast chicken", null, duplicateOf = null),
        FileRecipe("3", "Green curry", null, duplicateOf = null),
    )

    @Test fun theChecklistAsksForThePdfThenSaysWhatItFound() {
        var picked = 0
        var state by mutableStateOf(RecipeFileState(loaded = true, recipes = rows, picked = rows.map { it.id }.toSet(), json = true, pdf = PdfStep(waiting = 3)))
        compose.setContent { ForkbookTheme { RecipeFileScreen(state, RecipeFileActions(onPickPdf = { picked++ })) } }
        compose.onNodeWithText("3 recipes have their pictures in a PDF. Pick that PDF to take the pictures from its pages.").assertIsDisplayed()
        compose.onNodeWithText("Pick the PDF").performClick()
        assertThat(picked).isEqualTo(1)

        state = state.copy(
            recipes = rows.mapIndexed { i, r -> if (i == 2) r.copy(needs = setOf(ReviewNeed.CHOOSE_PICTURE)) else r },
            pdf = PdfStep(waiting = 1, result = PdfResult.Matched(found = 2, toChoose = 1)),
        )
        compose.onNodeWithText("Found 2 pictures.").assertIsDisplayed()
        compose.onNodeWithText("1 recipe goes to review, to choose its picture there.").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Needs a look: a picture to choose"))
        compose.onNodeWithText("Needs a look: a picture to choose").assertIsDisplayed()
        compose.onNodeWithText("Pick another PDF").performClick()
        assertThat(picked).isEqualTo(2)
    }

    @Test fun aLockedPdfSaysWhatToDo() {
        val state = RecipeFileState(loaded = true, recipes = rows, json = true, pdf = PdfStep(waiting = 3, result = PdfResult.Locked))
        compose.setContent { ForkbookTheme { RecipeFileScreen(state, RecipeFileActions()) } }
        compose.onNodeWithText("This PDF needs a password. Save a copy without one, then pick that.").assertIsDisplayed()
        compose.onNodeWithText("Pick another PDF").assertIsDisplayed()
    }

    @Test fun reviewOffersFromThePdfWhileItsThere() {
        var n = 0
        val draft = RecipeDraft(
            title = "Green curry",
            servings = 4.0,
            ingredients = listOf(DraftIngredient("400 ml coconut milk")),
            steps = listOf(DraftStep("Simmer for 20 minutes.")),
            pdfPicture = PdfPictureRef("s", 12),
        )
        val recipe = DraftRecipes.toRecipe(draft) { it }
        val form = EditorForm.from(recipe, Locale.US) { "row${n++}" }
        val review = ReviewState.of("j", draft, null, recipe, pdf = draft.pdfPicture)
        assertThat(review.gaps).contains(ReviewGap.PDF_PICTURE)
        // Without the PDF (a backup restored elsewhere) it says the picture couldn't be had, with no button.
        assertThat(ReviewState.of("j", draft, null, recipe).gaps).contains(ReviewGap.PICTURE)
        assertThat(ReviewState.of("j", draft.copy(coverPath = "covers/x.jpg"), null, recipe, pdf = draft.pdfPicture).gaps).containsNoneOf(ReviewGap.PICTURE, ReviewGap.PDF_PICTURE)

        var opened: PdfPictureRef? = null
        compose.setContent {
            ForkbookTheme {
                RecipeEditorScreen(
                    EditorUiState(loaded = true, isNew = true, form = form, review = review),
                    EditorActions(onPdfPicture = { opened = it }),
                    remember { SnackbarHostState() },
                )
            }
        }
        compose.onNodeWithText("Choose its picture from the PDF.").assertIsDisplayed()
        compose.onNodeWithText("From the PDF").performScrollTo().performClick()
        assertThat(opened).isEqualTo(PdfPictureRef("s", 12))
    }

    private val picture = PagePicture(0, 1200, 900, PageBox(0.1f, 0.1f, 0.9f, 0.6f))

    @Test fun thePickerUsesTheTappedPictureOrCropsFromThePage() {
        val file = File.createTempFile("thumb", ".jpg")
        val state = PdfPictureState(
            loaded = true,
            pageCount = 40,
            pages = listOf(PickerPage(11, file, ready = true), PickerPage(12, file, listOf(PickerPicture(picture, file)), ready = true), PickerPage(13)),
        )
        var used: Pair<Int, PagePicture>? = null
        var cropped: Int? = null
        var later = 0
        compose.setContent {
            ForkbookTheme { PdfPictureScreen(state, PdfPictureActions(onUse = { n, p -> used = n to p }, onCrop = { cropped = it }, onLater = { later++ })) }
        }
        compose.onNodeWithText("Page 11").assertIsDisplayed()
        compose.onNodeWithText("No pictures on this page.").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Picture 1 on page 12"))
        compose.onNodeWithContentDescription("Picture 1 on page 12").performClick()
        assertThat(used).isEqualTo(12 to picture)
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Page 11"))
        compose.onNodeWithContentDescription("Page 11").performClick()
        assertThat(cropped).isEqualTo(11)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Later pages"))
        compose.onNodeWithText("Later pages").performClick()
        assertThat(later).isEqualTo(1)
    }

    @Test fun theCropUsesThePart() {
        val crop = CropPage(12, File.createTempFile("page", ".jpg"), 1131, 1600, picture.box)
        var used = 0
        var closed = 0
        compose.setContent {
            ForkbookTheme { PdfPictureScreen(PdfPictureState(loaded = true, pageCount = 40, crop = crop), PdfPictureActions(onUseCrop = { used++ }, onCloseCrop = { closed++ })) }
        }
        compose.onNodeWithText("Crop from page 12").assertIsDisplayed()
        compose.onNodeWithContentDescription("The part of the page to keep").assertIsDisplayed()
        compose.onNodeWithText("Use this part").performClick()
        assertThat(used).isEqualTo(1)
        compose.onNodeWithContentDescription("Back").performClick()
        assertThat(closed).isEqualTo(1)
    }

    @Test fun aPdfThatsGoneSaysSo() {
        compose.setContent { ForkbookTheme { PdfPictureScreen(PdfPictureState(loaded = true, gone = true), PdfPictureActions()) } }
        compose.onNodeWithText("The PDF isn’t on this phone any more. Choose a photo instead.").assertIsDisplayed()
    }

    @Test fun theFrameGrabsACornerOrMovesAndStaysOnThePage() {
        val box = PageBox(0.2f, 0.2f, 0.6f, 0.6f)
        assertThat(CropFrame.handleAt(box, 0.21f, 0.19f, 0.05f, 0.05f)).isEqualTo(CropHandle.TOP_LEFT)
        assertThat(CropFrame.handleAt(box, 0.6f, 0.62f, 0.05f, 0.05f)).isEqualTo(CropHandle.BOTTOM_RIGHT)
        assertThat(CropFrame.handleAt(box, 0.4f, 0.4f, 0.05f, 0.05f)).isEqualTo(CropHandle.MOVE)
        assertThat(CropFrame.handleAt(box, 0.9f, 0.9f, 0.05f, 0.05f)).isNull()

        fun PageBox.rounded() = listOf(left, top, right, bottom).map { Math.round(it * 100) }
        assertThat(CropFrame.drag(box, CropHandle.MOVE, 0.6f, -0.5f).rounded()).containsExactly(60, 0, 100, 40).inOrder()
        assertThat(CropFrame.drag(box, CropHandle.TOP_LEFT, -0.5f, 0.1f).rounded()).containsExactly(0, 30, 60, 60).inOrder()
        // A corner never passes the other side: the frame keeps its smallest size.
        val squeezed = CropFrame.drag(box, CropHandle.BOTTOM_RIGHT, -0.9f, -0.9f)
        assertThat(squeezed.width).isWithin(1e-4f).of(CropFrame.MIN_SIZE)
        assertThat(squeezed.height).isWithin(1e-4f).of(CropFrame.MIN_SIZE)
    }
}
