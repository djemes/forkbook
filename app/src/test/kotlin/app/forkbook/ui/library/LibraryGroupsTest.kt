package app.forkbook.ui.library

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.domain.groups.GroupSignals
import app.forkbook.core.domain.groups.RecipeGrouper
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryQuery
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSummary
import app.forkbook.ui.detail.ChangeGroupDialog
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The Library's groups (LIB-12): Group by from its chip, and Change group on a recipe. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class LibraryGroupsTest {
    @get:Rule val compose = createComposeRule()

    private fun summary(id: String, title: String) = RecipeSummary(id, title, null, Origin.MANUAL, null, false, false, null, 1.0, null, 0L, null)

    private val recipes = listOf(summary("l", "Lasagna"), summary("t", "Tiramisu"), summary("c", "Chocolate cake"))
    private val groups = recipes.associate { it.id to RecipeGrouper.detect(GroupSignals(it.title)) }

    @Test fun groupByTypeShowsHeadedSectionsWithCounts() {
        compose.setContent {
            var grouping by remember { mutableStateOf(LibraryGrouping.NONE) }
            ForkbookTheme {
                LibraryScreen(
                    state = LibraryUiState(LibraryQuery(grouping = grouping), recipes, loaded = true, groups = groups),
                    actions = LibraryActions(onGrouping = { grouping = it }),
                    snackbar = remember { SnackbarHostState() },
                )
            }
        }
        compose.onNodeWithText("Not grouped").performClick()
        compose.onNodeWithText("By type").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("By type").assertIsSelected()
        compose.onNodeWithContentDescription("Mains, 1 recipe").assertIsDisplayed()
        compose.onNodeWithContentDescription("Desserts, 2 recipes").assertIsDisplayed()
    }

    /** 8.7: one row; filters in use come first as chips, and a tap on one takes it off. */
    @Test fun activeFiltersLeadTheRowAndComeOffWithATap() {
        compose.setContent {
            var filters by remember { mutableStateOf(LibraryFilters(favoritesOnly = true, maxTotalMin = 30)) }
            ForkbookTheme {
                LibraryScreen(
                    state = LibraryUiState(LibraryQuery(filters = filters), recipes, loaded = true, groups = groups),
                    actions = LibraryActions(onFilters = { filters = it }),
                    snackbar = remember { SnackbarHostState() },
                )
            }
        }
        compose.onNodeWithText("Filters (2)").assertIsSelected()
        val filtersLeft = compose.onNodeWithText("Filters (2)").fetchSemanticsNode().boundsInRoot.left
        val sortLeft = compose.onNodeWithText("Recently added").fetchSemanticsNode().boundsInRoot.left
        assertThat(filtersLeft).isLessThan(sortLeft)
        compose.onNodeWithContentDescription("Remove “Favorites”").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Filters (1)").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove “Favorites”").assertDoesNotExist()
    }

    @Test fun changeGroupOffersTheGuessAndSavesACorrection() {
        val lasagna = Recipe(id = "l", title = "Lasagna", ingredients = listOf(Ingredient("i", "lasagna noodles")))
        var saved: GroupCorrection? = null
        compose.setContent { ForkbookTheme { ChangeGroupDialog(lasagna, onDismiss = {}, onSave = { saved = it }) } }
        compose.onNodeWithText("Automatic (Italian)").assertIsSelected()
        compose.onNodeWithText("Automatic (Mains)").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Brazilian").performScrollTo().performClick()
        compose.onNodeWithText("Save").performClick()
        assertThat(saved).isEqualTo(GroupCorrection(cuisine = CuisineGroup.BRAZILIAN))
    }
}
