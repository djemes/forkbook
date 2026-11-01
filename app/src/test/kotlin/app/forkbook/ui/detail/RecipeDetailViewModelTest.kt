package app.forkbook.ui.detail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.recipe.CookingRecord
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Recipe
import app.forkbook.testing.TestRepositories
import app.forkbook.ui.nutrition.LineState
import app.forkbook.ui.nutrition.NutritionBasis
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class RecipeDetailViewModelTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var repos: TestRepositories

    private val recipe = Recipe(
        id = "r",
        title = "Rice and something",
        servings = 2.0,
        ingredients = listOf(Ingredient("rice", "200 g white rice"), Ingredient("mystery", "1 zzzqq")),
    )

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
        repos = TestRepositories(context, db)
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) =
        RecipeDetailViewModel("r", repos.recipes, repos.nutrition, repos.foods, repos.settings, record, saved)

    private val record by lazy { CookingRecord(db) { 0L } }

    private suspend fun ReceiveTurbine<DetailUiState>.await(predicate: (DetailUiState) -> Boolean): DetailUiState {
        while (true) {
            val state = awaitItem()
            if (state.loaded && predicate(state)) return state
        }
    }

    @Test fun `a saved recipe shows its nutrition, partial while a line has no food`() = runTest {
        repos.recipes.save(recipe)
        viewModel().state.test {
            val view = await { it.nutrition != null }.nutrition!!
            assertThat(view.result.status).isEqualTo(NutritionStatus.PARTIAL)
            assertThat(view.result.missingLines).isEqualTo(1)
            assertThat(view.lines.getValue("rice").state).isEqualTo(LineState.MATCHED)
            assertThat(view.lines.getValue("mystery").state).isEqualTo(LineState.NEEDS_FOOD)
            assertThat(view.firstMissing).isEqualTo("mystery")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `the basis only changes what's asked for`() = runTest {
        repos.recipes.save(recipe)
        val vm = viewModel()
        vm.state.test {
            await { it.nutrition != null }
            vm.setBasis(NutritionBasis.RECIPE)
            assertThat(await { it.basis == NutritionBasis.RECIPE }.nutrition).isNotNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `the picker starts from the parsed name with bundled results`() = runTest {
        repos.recipes.save(recipe)
        val vm = viewModel()
        vm.state.test {
            await { it.nutrition != null }
            vm.openPicker("rice").join()
            val picker = await { it.picker?.local?.isNotEmpty() == true }.picker!!
            assertThat(picker.line).isEqualTo("200 g white rice")
            assertThat(picker.query).isEqualTo("white rice")
            assertThat(picker.current).isNotNull()
            assertThat(picker.grams).isEqualTo(200.0)
            assertThat(picker.userGrams).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `choosing a food counts the line, closes the picker and is remembered`() = runTest {
        repos.recipes.save(recipe)
        val rice = repos.foods.searchLocal("white rice").first()
        val vm = viewModel()
        vm.state.test {
            await { it.nutrition != null }
            vm.openPicker("mystery").join()
            await { it.picker != null }
            vm.choose(rice).join()
            val state = await { it.nutrition?.lines?.get("mystery")?.foodName == rice.name && it.picker == null }
            assertThat(state.recipe!!.ingredients.first { it.id == "mystery" }.foodId).isEqualTo(rice.id)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(repos.foods.match("zzzqq")?.food?.id).isEqualTo(rice.id)
    }

    @Test fun `a typed weight updates the numbers and clearing it goes back to the calculated one`() = runTest {
        repos.recipes.save(recipe)
        val vm = viewModel()
        vm.state.test {
            val before = await { it.nutrition != null }.nutrition!!.result.total.getValue(NutrientKey.ENERGY_KCAL).amount!!
            vm.openPicker("rice").join()
            await { it.picker != null }

            vm.setGrams(400.0).join()
            val doubled = await { it.nutrition?.lines?.get("rice")?.grams == 400.0 }
            assertThat(doubled.nutrition!!.lines.getValue("rice").gramsSource).isEqualTo(GramsSource.USER)
            assertThat(doubled.nutrition!!.result.total.getValue(NutrientKey.ENERGY_KCAL).amount).isWithin(0.01).of(before * 2)

            vm.setGrams(null).join()
            val back = await { it.nutrition?.lines?.get("rice")?.grams == 200.0 }
            assertThat(back.nutrition!!.lines.getValue("rice").gramsSource).isEqualTo(GramsSource.STATED)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `online search is offered as off when both sources are switched off`() = runTest {
        repos.recipes.save(recipe)
        repos.settings.update { it.copy(foodDatabases = it.foodDatabases.copy(usdaOnline = false, openFoodFacts = false)) }
        val vm = viewModel()
        vm.state.test {
            await { it.nutrition != null }
            vm.openPicker("rice").join()
            assertThat(await { it.picker != null }.picker!!.onlineEnabled).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    // ---- Servings on the recipe page (Phase 4.6)

    @Test fun `the slider scales the lines and the whole recipe, never a serving`() = runTest {
        repos.recipes.save(recipe)
        val vm = viewModel()
        vm.state.test {
            val before = await { it.nutrition != null }
            assertThat(before.servings).isEqualTo(2.0)
            assertThat(before.scaled).isFalse()
            assertThat(before.lines.getValue("rice").changed).isFalse()
            val total = before.nutrition!!.result.total.getValue(NutrientKey.ENERGY_KCAL).amount!!
            val serving = before.nutrition!!.result[NutrientKey.ENERGY_KCAL].amount!!

            vm.servings.set(4.0)
            val after = await { it.servings == 4.0 && it.nutrition != null }
            assertThat(after.scaled).isTrue()
            assertThat(after.canSaveDefault).isTrue()
            assertThat(after.lines.getValue("rice").amount!!.number.value).isEqualTo(400.0)
            assertThat(after.nutrition!!.lines.getValue("rice").grams).isEqualTo(400.0)
            assertThat(after.nutrition!!.result.total.getValue(NutrientKey.ENERGY_KCAL).amount).isWithin(0.01).of(total * 2)
            assertThat(after.nutrition!!.result[NutrientKey.ENERGY_KCAL].amount).isWithin(0.01).of(serving)
            cancelAndIgnoreRemainingEvents()
        }
        // The recipe itself is untouched (rule 13).
        assertThat(repos.recipes.get("r")!!.ingredients.first { it.id == "rice" }.originalText).isEqualTo("200 g white rice")
    }

    @Test fun `saving a default makes the page open there, and the recipe's own number clears it`() = runTest {
        repos.recipes.save(recipe)
        val vm = viewModel()
        vm.state.test {
            await { it.nutrition != null }
            vm.servings.set(6.0)
            await { it.servings == 6.0 }
            vm.servings.saveDefault().join()
            val saved = await { it.recipe?.preferredServings == 6.0 }
            assertThat(saved.canSaveDefault).isFalse()
            assertThat(saved.recipe!!.servings).isEqualTo(2.0)
            cancelAndIgnoreRemainingEvents()
        }
        viewModel().state.test {
            assertThat(await { it.recipe != null }.servings).isEqualTo(6.0)
            cancelAndIgnoreRemainingEvents()
        }
        val back = viewModel()
        back.state.test {
            await { it.recipe != null }
            back.servings.set(2.0)
            assertThat(await { it.servings == 2.0 }.canSaveDefault).isTrue()
            back.servings.saveDefault().join()
            assertThat(await { it.recipe?.preferredServings == null }.canSaveDefault).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `the chosen servings survive in saved state`() = runTest {
        repos.recipes.save(recipe)
        val saved = SavedStateHandle()
        viewModel(saved).servings.set(3.0)
        viewModel(saved).state.test {
            assertThat(await { it.recipe != null }.servings).isEqualTo(3.0)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
