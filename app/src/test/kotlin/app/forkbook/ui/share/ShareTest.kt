package app.forkbook.ui.share

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.R
import app.forkbook.core.data.backup.FileRecipe
import app.forkbook.core.model.EnergyUnit
import app.forkbook.screens.SampleRecipes
import app.forkbook.core.data.imports.AddedRecipes
import app.forkbook.core.model.ReviewNeed
import app.forkbook.ui.recipefile.RecipeFileActions
import app.forkbook.ui.recipefile.addedMessage
import app.forkbook.ui.recipefile.RecipeFileScreen
import app.forkbook.ui.recipefile.RecipeFileState
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** IMP-14 and IMP-15: the Share sheet, a recipe file's checklist, and the PDF's one page per recipe. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ShareTest {

    @get:Rule val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun pickingPdfAndNotesThenShare() {
        var shared: ShareState? = null
        compose.setContent {
            var state by remember { mutableStateOf(ShareState(ids = listOf("a"), titles = listOf("Lentil soup"), anyNotes = true)) }
            ForkbookTheme {
                ShareSheetContent(
                    state,
                    ShareActions(
                        onFormat = { state = state.copy(format = it) },
                        onNotes = { state = state.copy(includeNotes = it) },
                        onShare = { shared = state },
                    ),
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.share_title_one, "Lentil soup")).assertExists()
        compose.onNodeWithText(context.getString(R.string.share_notes)).assertIsOff()
        // PDF is preselected (8.14); a Forkbook file is one tap away, and back.
        compose.onNodeWithText(context.getString(R.string.share_format_pdf)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.share_format_file)).performClick()
        compose.onNodeWithText(context.getString(R.string.share_format_file)).assertIsSelected()
        compose.onNodeWithText(context.getString(R.string.share_format_pdf)).performClick()
        compose.onNodeWithText(context.getString(R.string.share_notes)).performClick()
        compose.onNodeWithText(context.getString(R.string.share_notes)).assertIsOn()
        compose.onNodeWithText(context.getString(R.string.share_button)).performClick()
        assertThat(shared?.format).isEqualTo(ShareFormat.PDF)
        assertThat(shared?.includeNotes).isTrue()
    }

    @Test fun noNotesNoSwitchAndACookbookRecipeSaysPersonalUse() {
        compose.setContent {
            ForkbookTheme { ShareSheetContent(ShareState(ids = listOf("a"), titles = listOf("Pasta"), anyPersonal = true), ShareActions()) }
        }
        compose.onNodeWithText(context.getString(R.string.share_notes)).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.share_personal)).assertExists()
    }

    @Test fun theChecklistAddsWhatsTicked() {
        var added = 0
        compose.setContent {
            var state by remember {
                mutableStateOf(
                    RecipeFileState(
                        loaded = true,
                        recipes = listOf(FileRecipe("1", "Lentil soup", null, null), FileRecipe("2", "Focaccia", null, duplicateOf = "x")),
                        picked = setOf("1"),
                    ),
                )
            }
            ForkbookTheme {
                RecipeFileScreen(
                    state,
                    RecipeFileActions(
                        onToggle = { id -> state = state.copy(picked = if (id in state.picked) state.picked - id else state.picked + id) },
                        onSelectNone = { state = state.copy(picked = emptySet()) },
                        onAdd = { added = state.picked.size },
                    ),
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.recipe_file_already)).assertExists()
        compose.onNodeWithText(context.getString(R.string.recipe_file_select_none)).performClick()
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.recipe_file_add, 0, 0)).assertIsNotEnabled()
        compose.onNodeWithText("Focaccia").performClick()
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.recipe_file_add, 1, 1)).assertIsEnabled().performClick()
        assertThat(added).isEqualTo(1)
    }

    @Test fun bulkRowsSayWhatNeedsALook() {
        compose.setContent {
            ForkbookTheme {
                RecipeFileScreen(
                    RecipeFileState(
                        loaded = true,
                        json = true,
                        recipes = listOf(
                            FileRecipe("1", "Lentil soup", null, null),
                            FileRecipe("2", "Focaccia", null, null, needs = setOf(ReviewNeed.NO_SERVINGS, ReviewNeed.NO_AMOUNT), noAmount = 3),
                        ),
                        picked = setOf("1", "2"),
                    ),
                    RecipeFileActions(),
                )
            }
        }
        val res = context.resources
        compose.onNodeWithText(res.getQuantityString(R.plurals.bulk_intro, 2, 2)).assertExists()
        compose.onNodeWithText(context.getString(R.string.bulk_review_note)).assertExists()
        val reasons = res.getQuantityString(R.plurals.bulk_need_no_amount, 3, 3) + context.getString(R.string.list_separator) + context.getString(R.string.bulk_need_no_servings)
        compose.onNodeWithText(context.getString(R.string.bulk_needs, reasons)).assertExists()
        compose.onNodeWithText(res.getQuantityString(R.plurals.recipe_file_add, 2, 2)).assertIsEnabled()
    }

    @Test fun theSnackbarSaysWhatCameInAndWhatWaits() {
        val res = context.resources
        assertThat(addedMessage(res, AddedRecipes(listOf("a", "b"), emptyList()))).isEqualTo(res.getQuantityString(R.plurals.recipe_file_added, 2, 2))
        assertThat(addedMessage(res, AddedRecipes(List(24) { "r$it" }, listOf("x", "y", "z")))).isEqualTo("Added 24 recipes. 3 need review.")
        assertThat(addedMessage(res, AddedRecipes(emptyList(), listOf("x")))).isEqualTo("1 recipe needs review.")
        val added = AddedRecipes(listOf("a", "b"), listOf("c"))
        assertThat(AddedRecipes.decode(added.encode())).isEqualTo(added)
        assertThat(AddedRecipes.decode(null)).isNull()
        assertThat(AddedRecipes.decode("|")).isNull()
    }

    private val labels = PdfLabels("Ingredients", "Steps", "Nutrition per serving", "Notes", "Made with Forkbook")

    private fun page(steps: Int) = RecipePdfContent.from(
        SampleRecipes.curryMatched.copy(steps = List(steps) { i -> SampleRecipes.curry.steps[i % 4].copy(id = "s$i") }),
        SampleRecipes.curryResult,
        context.resources,
        Locale.US,
        EnergyUnit.KCAL,
        cover = null,
    )

    @Test fun everyRecipeIsOnePageAndALongOneShrinksToFit() {
        val pdf = RecipePdf(labels, PaperSize.A4, Locale.US)
        assertThat(pdf.scaleFor(page(4))).isEqualTo(1f)
        val long = pdf.scaleFor(page(40))
        assertThat(long).isLessThan(1f)
        assertThat(long).isAtLeast(0.5f)
        // The file itself needs Android's native PDF writer, which Robolectric lacks: checked on the emulator.
    }

    @Test fun thePageSaysWhatItIsAndShowsTheNumbersFromFoodDatabases() {
        val content = page(4)
        assertThat(content.origin).isEqualTo(context.getString(R.string.origin_web))
        assertThat(content.ingredients.first()).isEqualTo(PdfLine("Curry", heading = true))
        assertThat(content.facts.first()).isEqualTo(context.resources.getQuantityString(R.plurals.recipe_servings, 4, "4"))
        assertThat(content.nutrition.map { it.first }).containsExactly(
            context.getString(R.string.n_energy), context.getString(R.string.n_protein), context.getString(R.string.n_carbs), context.getString(R.string.n_fat),
        ).inOrder()
        assertThat(content.footer).isEqualTo("https://example.com/chicken-curry")
        // A cookbook's recipe says it's for personal use instead of a link.
        val book = RecipePdfContent.from(SampleRecipes.curry.copy(personalOnly = true), SampleRecipes.curryResult, context.resources, Locale.US, EnergyUnit.KCAL, null)
        assertThat(book.footer).isEqualTo(context.getString(R.string.share_pdf_personal))
    }

    @Test fun paperFollowsTheCountry() {
        assertThat(PaperSize.forCountry("US")).isEqualTo(PaperSize.LETTER)
        assertThat(PaperSize.forCountry("BR")).isEqualTo(PaperSize.A4)
        assertThat(PaperSize.forCountry("")).isEqualTo(PaperSize.A4)
    }
}
