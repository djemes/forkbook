package app.forkbook.ui.editor

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.domain.EditorRow
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Recipe
import app.forkbook.testing.TestRepositories
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class RecipeEditorViewModelTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var repos: TestRepositories

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
        repos = TestRepositories(context, db)
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun viewModel(recipeId: String? = null) = RecipeEditorViewModel(
        SavedStateHandle(if (recipeId != null) mapOf(RecipeEditorViewModel.ARG_RECIPE_ID to recipeId) else emptyMap()),
        repos.recipes,
        CoverImageStore(context),
        repos.nutrition,
    )

    private suspend fun ReceiveTurbine<EditorUiState>.await(predicate: (EditorUiState) -> Boolean): EditorUiState {
        while (true) {
            val state = awaitItem()
            if (predicate(state)) return state
        }
    }

    private fun EditorForm.setFirstIngredient(text: String) = setRowText(ingredients.first { it is EditorRow.Item }.key, text)

    @Test fun `the preview follows the ingredients as they're typed`() = runTest {
        val vm = viewModel()
        vm.load(Locale.US)
        vm.state.test {
            assertThat(await { it.nutrition != null }.nutrition!!.status).isEqualTo(NutritionStatus.UNAVAILABLE)
            vm.edit { it.setFirstIngredient("200 g white rice") }
            val result = await { it.nutrition?.status == NutritionStatus.CALCULATED }.nutrition!!
            assertThat(result[NutrientKey.ENERGY_KCAL].amount).isGreaterThan(0.0)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `empty rows don't count as missing ingredients`() = runTest {
        val vm = viewModel()
        vm.load(Locale.US)
        vm.state.test {
            vm.edit { it.setFirstIngredient("200 g white rice").addIngredient("empty") }
            val result = await { it.nutrition?.status == NutritionStatus.CALCULATED }.nutrition!!
            assertThat(result.missingLines).isEqualTo(0)
            assertThat(result.countedLines).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `changing servings updates the numbers per serving`() = runTest {
        repos.recipes.save(Recipe(id = "r", title = "Rice", servings = 2.0, ingredients = listOf(Ingredient("a", "200 g white rice"))))
        val vm = viewModel("r")
        vm.load(Locale.US)
        vm.state.test {
            val two = await { it.nutrition?.status == NutritionStatus.CALCULATED }.nutrition!![NutrientKey.ENERGY_KCAL].amount!!
            vm.edit { it.copy(servings = "4") }
            val four = await { it.nutrition?.servings == 4.0 }.nutrition!![NutrientKey.ENERGY_KCAL].amount!!
            assertThat(four).isWithin(0.01).of(two / 2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `a cooked weight sets the numbers per 100 g`() = runTest {
        repos.recipes.save(Recipe(id = "r", title = "Rice", servings = 1.0, ingredients = listOf(Ingredient("a", "200 g white rice"))))
        val vm = viewModel("r")
        vm.load(Locale.US)
        vm.state.test {
            await { it.nutrition?.status == NutritionStatus.CALCULATED }
            vm.edit { it.copy(cookedWeight = "400") }
            val result = await { it.nutrition?.finalGrams == 400.0 }.nutrition!!
            val total = result.total.getValue(NutrientKey.ENERGY_KCAL).amount!!
            assertThat(result.per100g.getValue(NutrientKey.ENERGY_KCAL).amount).isWithin(0.01).of(total / 4)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `a food chosen earlier stays while its line is unchanged, and nothing is saved by the preview`() = runTest {
        repos.recipes.save(Recipe(id = "r", title = "Rice", servings = 1.0, ingredients = listOf(Ingredient("a", "200 g white rice"))))
        val lentils = repos.foods.searchLocal("lentils").first()
        val stored = repos.recipes.get("r")!!
        repos.recipes.save(repos.nutrition.choose(stored, "a", lentils))
        val chosen = repos.recipes.get("r")!!
        val expected = repos.nutrition.calculate(chosen, repos.nutrition.foodsFor(chosen))[NutrientKey.ENERGY_KCAL].amount!!

        val vm = viewModel("r")
        vm.load(Locale.US)
        vm.state.test {
            val preview = await { it.nutrition != null }.nutrition!!
            assertThat(preview[NutrientKey.ENERGY_KCAL].amount).isWithin(0.01).of(expected)
            vm.edit { it.setFirstIngredient("400 g white rice") }
            await { it.nutrition?.rawGrams == 400.0 }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(repos.recipes.get("r")).isEqualTo(chosen)
    }

    @Test fun `Save needs a title`() {
        assertThat(EditorUiState(loaded = true).canSave).isFalse()
        assertThat(EditorUiState(loaded = true, form = EditorForm(title = "Soup")).canSave).isTrue()
        assertThat(EditorUiState(loaded = true, saving = true, form = EditorForm(title = "Soup")).canSave).isFalse()
    }

    @Test fun `Delete hands the recipe to the Library, which offers Undo`() = runTest {
        val vm = viewModel("r1")
        vm.events.test {
            vm.delete()
            assertThat(awaitItem()).isEqualTo(EditorEvent.Deleted("r1"))
        }
    }
}
