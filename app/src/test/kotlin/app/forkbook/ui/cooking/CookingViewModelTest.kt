package app.forkbook.ui.cooking

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.recipe.CookingRecord
import app.forkbook.core.data.notify.Notifier
import app.forkbook.core.data.timer.TimerAlarms
import app.forkbook.core.data.timer.TimerEngine
import app.forkbook.core.data.timer.TimerNotifications
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MeasureUnit
import app.forkbook.core.model.Rating
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.core.model.UnitSystem
import app.forkbook.testing.TestRepositories
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
class CookingViewModelTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var repos: TestRepositories
    private lateinit var timers: TimerEngine
    private var now = 1_000L

    private val recipe = Recipe(
        id = "r",
        title = "Lentil soup",
        servings = 4.0,
        notes = "Good with bread.",
        ingredients = listOf(Ingredient("flour", "2 cups flour"), Ingredient("egg", "3 eggs"), Ingredient("salt", "Salt, to taste")),
        steps = listOf(Step("s1", "Whisk the flour and eggs."), Step("s2", "Bake at 350°F for 25–30 minutes."), Step("s3", "Leave to cool for 10 minutes.")),
    )

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
        repos = TestRepositories(context, db)
        timers = TimerEngine(db, TimerAlarms(context), TimerNotifications(context, Notifier(context), repos.settings)) { now }
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
        db.close()
    }

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle(mapOf(CookingViewModel.ARG_RECIPE_ID to "r"))) =
        CookingViewModel(repos.recipes, repos.settings, CookingRecord(db) { now }, timers, TimerAlarms(context), saved)

    private suspend fun ReceiveTurbine<CookingUiState>.loaded(): CookingUiState {
        var state = awaitItem()
        while (state.recipe == null) state = awaitItem()
        return state
    }

    private suspend fun ReceiveTurbine<CookingUiState>.until(check: (CookingUiState) -> Boolean): CookingUiState {
        var state = awaitItem()
        while (!check(state)) state = awaitItem()
        return state
    }

    @Test fun `opens on Before you start, or at the timer's step from a notification`() = runTest {
        repos.recipes.save(recipe)
        viewModel().state.test {
            val state = loaded()
            assertThat(state.page).isEqualTo(0)
            assertThat(state.stepCount).isEqualTo(3)
            assertThat(state.lastPage).isEqualTo(4)
            cancelAndIgnoreRemainingEvents()
        }
        viewModel(SavedStateHandle(mapOf(CookingViewModel.ARG_RECIPE_ID to "r", CookingViewModel.ARG_STEP to 1))).state.test {
            assertThat(loaded().page).isEqualTo(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `each step knows its ingredients and timers, and the recipe lists them all`() = runTest {
        repos.recipes.save(recipe)
        viewModel().state.test {
            val state = loaded()
            assertThat(state.content.steps[0].ingredientIds).containsExactly("flour", "egg").inOrder()
            assertThat(state.content.steps[1].durations.single().span.highMs).isEqualTo(30 * 60_000L)
            assertThat(state.content.needed).containsExactly(NeededTimer(25 * 60_000L, "Bake"), NeededTimer(10 * 60_000L, "Cool")).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `opens at the recipe page's servings, else the saved default, else the recipe's own`() = runTest {
        repos.recipes.save(recipe)
        viewModel(SavedStateHandle(mapOf(CookingViewModel.ARG_RECIPE_ID to "r", CookingViewModel.ARG_SERVINGS to "2.0"))).state.test {
            val state = until { it.recipe != null && it.content.lines["egg"]?.amount != null }
            assertThat(state.servings).isEqualTo(2.0)
            assertThat(state.content.lines["egg"]!!.amount!!.number.value).isEqualTo(1.5)
            cancelAndIgnoreRemainingEvents()
        }
        viewModel().state.test {
            assertThat(loaded().servings).isEqualTo(4.0)
            cancelAndIgnoreRemainingEvents()
        }
        CookingRecord(db) { now }.setPreferredServings("r", 6.0)
        viewModel().state.test {
            assertThat(until { it.recipe?.preferredServings == 6.0 }.servings).isEqualTo(6.0)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `servings change every amount and say cook times may need adjusting`() = runTest {
        repos.recipes.save(recipe)
        val vm = viewModel()
        vm.state.test {
            loaded()
            vm.setServings(8.0)
            val state = until { it.servings == 8.0 && it.content.lines["egg"]?.amount != null }
            assertThat(state.scaled).isTrue()
            assertThat(state.content.lines["egg"]!!.amount!!.number.value).isEqualTo(6.0)
            assertThat(state.content.lines["salt"]!!.changed).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `the units chip is temporary and never changes Settings`() = runTest {
        repos.recipes.save(recipe)
        repos.settings.update { it.copy(units = UnitSystem.METRIC) }
        val vm = viewModel()
        vm.state.test {
            assertThat(until { it.recipe != null && it.defaultUnits == UnitSystem.METRIC }.units).isEqualTo(UnitSystem.METRIC)
            vm.setUnits(UnitSystem.US)
            assertThat(until { it.units == UnitSystem.US }.defaultUnits).isEqualTo(UnitSystem.METRIC)
            assertThat(repos.settings.settings.first().units).isEqualTo(UnitSystem.METRIC)
            vm.setUnits(null)
            until { it.units == UnitSystem.METRIC }
            cancelAndIgnoreRemainingEvents()
        }
        // Leaving the recipe drops the view model, so the next visit starts from the default.
        val away = viewModel()
        away.setUnits(UnitSystem.US)
        viewModel().state.test {
            assertThat(until { it.recipe != null && it.defaultUnits == UnitSystem.METRIC }.units).isEqualTo(UnitSystem.METRIC)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `metric shows temperatures in Celsius and cups through the line's weight`() = runTest {
        repos.recipes.save(recipe)
        repos.settings.update { it.copy(units = UnitSystem.METRIC) }
        viewModel().state.test {
            val state = until { it.recipe != null && it.units == UnitSystem.METRIC && it.content.lines.isNotEmpty() }
            val temperature = state.content.steps[1].parts.filterIsInstance<app.forkbook.core.domain.cooking.StepPart.Temperature>().single()
            assertThat(temperature.value).isEqualTo(180.0)
            assertThat(state.content.lines["flour"]!!.amount!!.unit).isEqualTo(MeasureUnit.GRAM)
            assertThat(state.content.lines["flour"]!!.amount!!.approximate).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `step, ticks, servings and units survive process death`() = runTest {
        repos.recipes.save(recipe)
        val saved = SavedStateHandle(mapOf(CookingViewModel.ARG_RECIPE_ID to "r"))
        val vm = viewModel(saved)
        vm.state.test {
            loaded()
            vm.setPage(2)
            vm.setChecked("flour", true)
            vm.setChecked("egg", true)
            vm.setChecked("egg", false)
            vm.setServings(2.0)
            vm.setUnits(UnitSystem.AS_WRITTEN)
            cancelAndIgnoreRemainingEvents()
        }
        viewModel(saved).state.test {
            val state = until { it.recipe != null && it.units == UnitSystem.AS_WRITTEN }
            assertThat(state.page).isEqualTo(2)
            assertThat(state.checked).containsExactly("flour")
            assertThat(state.servings).isEqualTo(2.0)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `a timer started here belongs to this recipe and step and shows in the tray`() = runTest {
        repos.recipes.save(recipe)
        val vm = viewModel()
        vm.state.test {
            loaded()
            vm.startTimer(TimerRequest("Bake", 1, 25 * 60_000L))
            val timer = until { it.timers.isNotEmpty() }.timers.single()
            assertThat(timer.label).isEqualTo("Bake")
            assertThat(timer.recipeId).isEqualTo("r")
            assertThat(timer.stepIndex).isEqualTo(1)
            vm.onTimer(timer.id, TimerEngine::pause)
            until { it.timers.single().remainingMs != null }
            vm.onTimer(timer.id, TimerEngine::remove)
            until { it.timers.isEmpty() }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `Done cooking records the date and the note, once`() = runTest {
        repos.recipes.save(recipe)
        val vm = viewModel()
        vm.state.test {
            loaded()
            vm.done("Oct 31: used less salt").join()
            vm.done("Again").join()
            assertThat(until { it.finished }.finished).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
        val stored = repos.recipes.get("r")!!
        assertThat(stored.timesCooked).isEqualTo(1)
        assertThat(stored.lastCookedAt).isEqualTo(now)
        assertThat(stored.notes).isEqualTo("Good with bread.\nOct 31: used less salt")
        // The rest of the recipe is as it was (CLAUDE.md rule 12).
        assertThat(stored.ingredients.map { it.originalText }).isEqualTo(recipe.ingredients.map { it.originalText })
    }

    @Test fun `a rating after Done cooking is kept, and the same one again takes it back`() = runTest {
        repos.recipes.save(recipe)
        val vm = viewModel()
        vm.done(null).join()
        vm.rate(Rating.LOVED).join()
        assertThat(repos.recipes.get("r")!!.rating).isEqualTo(Rating.LOVED)
        vm.rate(null).join()
        assertThat(repos.recipes.get("r")!!.rating).isNull()
    }

    @Test fun `Done cooking with no note keeps the notes`() = runTest {
        repos.recipes.save(recipe)
        viewModel().done(null).join()
        assertThat(repos.recipes.get("r")!!.notes).isEqualTo("Good with bread.")
    }

    @Test fun `Done cooking leaves a pin alone unless Unpin after cooking is on, and Undo puts it back`() = runTest {
        repos.recipes.save(recipe)
        repos.recipes.pin(listOf("r"))
        var undo: (suspend () -> Unit)? = null
        viewModel().done(null) { undo = it }.join()
        assertThat(repos.recipes.get("r")!!.pinOrder).isNotNull()
        assertThat(undo).isNull()

        repos.settings.update { it.copy(cooking = it.cooking.copy(unpinAfterCooking = true)) }
        val pinnedAt = repos.recipes.get("r")!!.pinOrder
        viewModel().done(null) { undo = it }.join()
        assertThat(repos.recipes.get("r")!!.pinOrder).isNull()
        assertThat(repos.recipes.get("r")!!.timesCooked).isEqualTo(2)
        undo!!()
        assertThat(repos.recipes.get("r")!!.pinOrder).isEqualTo(pinnedAt)
    }

    @Test fun `Unpin after cooking says nothing for a recipe that wasn't pinned`() = runTest {
        repos.recipes.save(recipe)
        repos.settings.update { it.copy(cooking = it.cooking.copy(unpinAfterCooking = true)) }
        var told = false
        viewModel().done(null) { told = true }.join()
        assertThat(told).isFalse()
    }
}
