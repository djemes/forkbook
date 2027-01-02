package app.forkbook.ui.plan

import android.content.Context
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.recipe.LibraryRepository
import app.forkbook.core.data.recipe.RecipeGroupsRepository
import app.forkbook.core.domain.plan.SwapWhy
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.core.model.SwapReason
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteState
import app.forkbook.core.model.TasteSubject
import app.forkbook.core.model.WeekDays
import app.forkbook.testing.TestRepositories
import app.forkbook.ui.theme.ForkbookTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.ZoneId

/** PLAN-1 to PLAN-7 on the real database: set up, plan a dinner, change it, take it off, shop for it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-port-xxhdpi")
class PlanScreenTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: ForkbookDatabase
    private lateinit var repos: TestRepositories
    private lateinit var plan: PlanViewModel
    private lateinit var planning: MealPlanningViewModel
    private lateinit var suggest: SuggestViewModel
    private val now = PlanSamples.today.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val chili = Recipe(
        id = "chili", title = "Turkey chili", servings = 4.0,
        ingredients = listOf(Ingredient("beans", "400 g black beans")), steps = listOf(Step("s", "Simmer for 30 minutes.")),
    )

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, ForkbookDatabase::class.java).build()
        repos = TestRepositories(context, db) { now }
        repos.recipes.save(chili)
        plan = PlanViewModel(
            repos.plan, repos.planUpkeep, repos.planShopping, repos.settings, LibraryRepository(db, RecipeGroupsRepository(db)), { now }, SavedStateHandle(),
        )
        planning = MealPlanningViewModel(repos.planSetup, repos.settings) { now }
        suggest = SuggestViewModel(repos.suggester, repos.taste, repos.plan, repos.settings)
    }

    @After fun tearDown() {
        listOf(plan, planning, suggest).forEach { it.viewModelScope.cancel() }
        db.close()
    }

    private fun show() = compose.setContent { ForkbookTheme { PlanRoute(PlanNav(), plan, planning, suggest) } }

    private fun until(check: () -> Boolean) = compose.waitUntil(TIMEOUT_MS) { check() }

    private fun exists(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(text: String) = until { exists(hasText(text, substring = true)) }

    private fun tap(text: String) {
        waitFor(text)
        compose.onAllNodes(hasText(text)).onFirst().performClick()
    }

    private fun read() = runBlocking { repos.plan.read(PlanSamples.today.minusDays(7)) }

    private fun finishSetup() = runBlocking { repos.settings.update { it.copy(planning = it.planning.copy(setUp = true)) } }

    // Robolectric never settles with a field focused in a dialog at some other window sizes (Meal targets' too).
    @Config(qualifiers = "w320dp-h470dp-mdpi")
    @Test fun theFirstTimeAsksThreeThingsAndOpensThePlan() {
        show()
        tap("Continue")
        tap("Add a fixed meal")
        waitFor("Needs a name")
        compose.onNodeWithText("Name").performTextInput("Work lunch")
        compose.onNodeWithText("About how much energy").performTextInput("700")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        waitFor("Lunch · Monday to Friday")
        tap("Continue")
        tap("Daily budget")
        compose.onNodeWithText("Amount").performTextInput("1400")
        waitFor("Talk to a doctor or dietitian")
        compose.onNodeWithText("Amount").performTextReplacement("2000")
        tap("Save")
        waitFor("2,000")
        tap("Continue")
        waitFor("Today, Jan 6")
        assertThat(runBlocking { repos.settings.settings.first().planning.budgetKcal }).isEqualTo(2_000.0)
        assertThat(runBlocking { repos.planSetup.setup.first().fixed.single().days }).isEqualTo(WeekDays.WORKDAYS)
        waitFor("of 2,000")
        waitFor("Breakfast, dinner, and snacks not included")
    }

    @Test fun planADinnerChangeItAndTakeItOffWithUndo() {
        finishSetup()
        show()
        tap("Choose a meal")
        tap("Choose a recipe")
        tap("Turkey chili")
        waitFor("Added Turkey chili, with 3 servings left over")
        waitFor("Makes 4 servings")
        assertThat(read().meals.single().date).isEqualTo(PlanSamples.today)

        compose.onAllNodes(hasText("Makes 4 servings", substring = true)).onFirst().performClick()
        until { exists(hasContentDescription("More: Servings to cook")) }
        compose.onNodeWithContentDescription("More: Servings to cook").performClick()
        compose.onNodeWithContentDescription("More: Your servings").performClick()
        compose.onNodeWithContentDescription("More: Your servings").performClick()
        until { read().meals.single().servings == 1.5 }
        assertThat(read().cooks.single().servings).isEqualTo(5.0)

        compose.onNodeWithText("Remove from plan").performScrollTo().performClick()
        waitFor("Removed Turkey chili")
        assertThat(read().cooks).isEmpty()
        compose.onNodeWithText("Undo").performClick()
        until { read().meals.singleOrNull()?.servings == 1.5 }
    }

    @Test fun leftoversGoOnAnotherDayAndTheWeekIsBoughtOnce() {
        finishSetup()
        runBlocking { repos.plan.addRecipe("chili", PlanSamples.today, MealKind.DINNER) }
        show()
        tap("Turkey chili · 3 servings")
        tap("Plan the leftovers")
        tap("Add to plan")
        until { read().meals.size == 2 }
        assertThat(read().meals.map { it.date }).containsExactly(PlanSamples.today, PlanSamples.today.plusDays(1))

        compose.onNodeWithContentDescription("Add the week to shopping list").performClick()
        tap("Add 1 recipe")
        waitFor("Added to shopping list")
        assertThat(runBlocking { repos.shopping.items.first() }.single().recipeTitle).isEqualTo("Turkey chili")
        compose.onNodeWithContentDescription("Add the week to shopping list").performClick()
        waitFor("Already on the list")
        compose.onNodeWithText("Add 0 recipes").assertIsNotEnabled()
    }

    /** PLAN-12 and PLAN-13: a prep day asks for a recipe, its servings get days, and one of them waits elsewhere. */
    @Test fun aPrepDayIsCookedAheadForTheDaysAfterIt() {
        finishSetup()
        runBlocking { repos.settings.update { it.copy(planning = it.planning.copy(prepDays = WeekDays.ALL.bits)) } }
        show()
        tap("Choose what to cook ahead")
        tap("Turkey chili")
        // Dinner is open every day, so its four servings start on the next four.
        waitFor("Every serving has a day.")
        waitFor("Fridge: 3 servings · Freezer: 1 serving")
        compose.onNodeWithContentDescription("More: Servings to cook").performClick()
        waitFor("Freezer: 2 servings")
        compose.onNodeWithText("Add to plan").performScrollTo().performClick()
        waitFor("Added Turkey chili on 5 days")
        assertThat(read().cooks.single().servings).isEqualTo(5.0)
        assertThat(read().meals.map { it.date }).containsExactlyElementsIn((1L..5L).map { PlanSamples.today.plusDays(it) }).inOrder()
        waitFor("Makes 5 servings")

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Leftovers from Wednesday, Jan 6"))
        compose.onAllNodes(hasText("Leftovers from Wednesday, Jan 6")).onFirst().performClick()
        waitFor("Keep it in")
        compose.onNodeWithText("Freezer").performScrollTo().performClick()
        waitFor("Move it to the fridge the evening before.")
        until { read().meals.first().storage == MealStorage.FREEZER }
    }

    @Test fun aBatchMovesAndChangesItsServings() {
        finishSetup()
        runBlocking { repos.plan.addAhead("chili", PlanSamples.today, 4.0, listOf(PlanSamples.today.plusDays(1), PlanSamples.today.plusDays(3)), MealKind.DINNER) }
        show()
        tap("Makes 4 servings")
        compose.onNodeWithContentDescription("Less: Servings to cook").performClick()
        until { read().cooks.single().servings == 3.0 }
        compose.onNodeWithText("Move").performScrollTo().performClick()
        until { exists(hasContentDescription("Friday, Jan 8")) }
        compose.onNodeWithContentDescription("Friday, Jan 8").performClick()
        waitFor("1 meal")
        compose.onAllNodes(hasText("Move")).onFirst().performClick()
        waitFor("Moved Turkey chili")
        assertThat(read().cooks.single().date).isEqualTo(PlanSamples.today.plusDays(2))
        assertThat(read().meals.single().date).isEqualTo(PlanSamples.today.plusDays(3))
    }

    @Test fun aFixedMealComesOffOneDayAndGoesBack() {
        finishSetup()
        runBlocking { repos.planSetup.saveFixed(FixedMeal("", "Work lunch", MealKind.LUNCH, WeekDays.WORKDAYS, 700.0)) }
        show()
        tap("Work lunch")
        tap("Not on this day")
        waitFor("Work lunch isn’t on this day")
        until { read().meals.singleOrNull()?.date == PlanSamples.today }
        compose.onNodeWithText("Undo").performClick()
        until { read().meals.isEmpty() }
    }

    private suspend fun add(id: String, title: String, vararg lines: String) =
        repos.recipes.save(Recipe(id, title, servings = 1.0, ingredients = lines.mapIndexed { i, l -> Ingredient("$id-$i", l) }, steps = listOf(Step("$id-s", "Cook."))))

    /** PLAN-18: a week is shown first, and only Use this plan puts it on the plan. */
    @Test fun fillMyWeekShowsAWeekAndAddsItOnlyWhenUsed() {
        finishSetup()
        runBlocking { add("salmon", "Salmon with rice", "500 g salmon", "200 g rice") }
        show()
        tap("Fill my week")
        waitFor("Use this plan")
        waitFor("Cook once, eat twice")
        // Chili twice and salmon once, for the four dinners left: the fourth is named.
        waitFor("Nothing else in your Library fits")
        assertThat(read().meals).isEmpty()
        tap("Use this plan")
        waitFor("Week added to the plan")
        assertThat(read().cooks.map { it.title }.toSet()).containsExactly("Turkey chili", "Salmon with rice")
        compose.onNodeWithText("Undo").performClick()
        until { read().meals.isEmpty() }
    }

    @Test fun aVeryLowBudgetIsPlannedByHand() {
        finishSetup()
        runBlocking { repos.settings.update { it.copy(planning = it.planning.copy(budgetKcal = 1_100.0)) } }
        show()
        tap("Fill my week")
        waitFor("Talk to a doctor or dietitian")
        assertThat(exists(hasText("Use this plan"))).isFalse()
    }

    /** PLAN-17 and PLAN-19: a swap with its reason, and the question the third one brings up. */
    @Test fun aSwapSaysWhyAndTheThirdAsksAboutTheFood() {
        finishSetup()
        runBlocking {
            add("salmon", "Salmon with rice", "500 g salmon", "200 g rice")
            add("curry", "Chicken curry", "500 g chicken thighs")
            val why = SwapWhy(SwapReason.INGREDIENT, "salmon")
            repeat(2) { day ->
                repos.plan.addRecipe("salmon", PlanSamples.today.plusDays(day + 2L), MealKind.DINNER)
                repos.plan.swap(repos.plan.read(PlanSamples.today).meals.last().id, "curry", why = why)
            }
            repos.plan.addRecipe("salmon", PlanSamples.today, MealKind.DINNER)
        }
        show()
        tap("Salmon with rice")
        tap("Swap")
        tap("Don’t like an ingredient")
        tap("salmon")
        // Only the sheet has the chili: the other days have curry.
        waitFor("Turkey chili")
        compose.onNode(hasText("Turkey chili") and hasClickAction()).performScrollTo().performClick()
        waitFor("Swapped for Turkey chili")
        waitFor("You swapped out fish 3 times. Suggest it less?")
        tap("Yes")
        waitFor("Added to what you don’t like")
        assertThat(runBlocking { repos.taste.rules.first() }.single().state).isEqualTo(TasteState.ACTIVE)
    }

    /** PLAN-16: what's never used is named on the plan and in the picker, and still the user's to choose. */
    @Test fun aNeverUseFoodIsNamedAndNeverBlocks() {
        finishSetup()
        runBlocking { repos.taste.set(TasteRule(TasteKind.NEVER, TasteSubject.FOOD, "beans")) }
        show()
        tap("Choose a meal")
        tap("Choose a recipe")
        waitFor("Has beans: black beans")
        tap("Turkey chili")
        waitFor("Added Turkey chili")
        waitFor("Has beans: black beans")
    }

    @Test fun aTotalSaysWhatItIsMadeOf() {
        compose.setContent { ForkbookTheme { PlanScreen(PlanSamples.state(), PlanPageActions()) } }
        compose.onNodeWithText("≈ 1,260 of 2,000", substring = true).assertExists()
        // The lasagna's Friday: lunch 700 + 1½ × 780 + ice cream 300 = 2,170.
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("over the daily budget", substring = true))
        compose.onNode(hasText("170", substring = true) and hasText("over the daily budget", substring = true)).assertExists()
        // A past day can't be added to.
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Earlier this week"))
        compose.onNodeWithText("Earlier this week").performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Monday, Jan 4"))
        assertThat(exists(hasContentDescription("Add a meal to Monday, Jan 4"))).isFalse()
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
