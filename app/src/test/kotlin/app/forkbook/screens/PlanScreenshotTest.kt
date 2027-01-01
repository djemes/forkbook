package app.forkbook.screens

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import app.forkbook.core.data.plan.PlanData
import app.forkbook.core.domain.plan.CookOnList
import app.forkbook.core.domain.plan.DayBudget
import app.forkbook.core.domain.plan.PlanFit
import app.forkbook.core.domain.plan.PlanShoppingChanges
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.WeekDays
import app.forkbook.ui.plan.AddMealContent
import app.forkbook.ui.plan.CookAheadContent
import app.forkbook.ui.plan.CookContent
import app.forkbook.ui.plan.FixedMealContent
import app.forkbook.ui.plan.MealContent
import app.forkbook.ui.plan.MealPlanningScreen
import app.forkbook.ui.plan.MealSheetActions
import app.forkbook.ui.plan.MoveContent
import app.forkbook.ui.plan.PlanPageActions
import app.forkbook.ui.plan.PlanSamples
import app.forkbook.ui.plan.PlanScreen
import app.forkbook.ui.plan.PlanSetupScreen
import app.forkbook.ui.plan.PlanSheet
import app.forkbook.ui.plan.PlanningActions
import app.forkbook.ui.plan.RecipePickerContent
import app.forkbook.ui.plan.ShopChoice
import app.forkbook.ui.plan.ShopWeekContent
import app.forkbook.ui.plan.TodayPlan
import app.forkbook.ui.plan.TodayPlanCard
import app.forkbook.ui.shopping.PlanNotice
import app.forkbook.ui.theme.ForkbookTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Phases 10.2 and 10.3: the week, a meal's sheet, choosing what to cook, the first-use steps and Settings › Meal planning. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PlanScreenshotTest(private val size: ScreensScreenshotTest.ScreenSize, private val night: Boolean) {

    @get:Rule val compose = createEmptyComposeRule()

    private val name get() = "${size.name.lowercase()}_${if (night) "dark" else "light"}"
    private val phone get() = size == ScreensScreenshotTest.ScreenSize.PHONE

    private fun capture(file: String, fontScale: Float = 1f, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("${size.window}-${if (night) "night" else "notnight"}-${size.density}")
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(fontScale)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { ForkbookTheme(darkTheme = night) { content() } } }
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("src/test/screenshots/screens/$file.png")
        }
        if (fontScale != 1f) RuntimeEnvironment.setFontScale(1f)
    }

    private val state = PlanSamples.state()
    private val salmon = state.data.meals.first { it.cook?.recipeId == "salmon" }

    @Composable
    private fun Sheet(content: @Composable () -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { content() }

    @Composable
    private fun Meal() = Sheet { MealContent(salmon, state, MealSheetActions()) }

    @Composable
    private fun Picker() = Sheet {
        val room = state.room(PlanSamples.today.plusDays(3), MealKind.DINNER)
        RecipePickerContent("Dinner · Saturday, Jan 9", room, PlanFit.choices(PlanSamples.recipes, room), searching = false, onSearch = {}, onPick = {})
    }

    @Test fun week() = capture("${name}_plan_week") { PlanScreen(state, PlanPageActions()) }

    @Test fun meal() = capture("${name}_plan_meal") { Meal() }

    @Test fun picker() = capture("${name}_plan_picker") { Picker() }

    @Test fun settings() = capture("${name}_planning_settings") {
        MealPlanningScreen(PlanSamples.planning.copy(budget = DayBudget(1_400.0, 120.0)), PlanningActions(), onBack = {})
    }

    @Test fun setup() = capture("${name}_plan_setup") { PlanSetupScreen(PlanSamples.planning, PlanningActions(), onFinish = {}, onClose = {}) }

    @Test fun sheets() {
        if (!phone) return
        capture("${name}_plan_empty") { PlanScreen(PlanSamples.state(PlanData(), DayBudget()), PlanPageActions()) }
        capture("${name}_plan_add") { Sheet { AddMealContent(PlanSamples.today, MealKind.DINNER, state, {}, { _, _ -> }, {}) } }
        capture("${name}_plan_move") { Sheet { MoveContent(salmon, state) { _, _ -> } } }
        capture("${name}_plan_fixed") { Sheet { FixedMealContent(PlanSamples.lunch) } }
        capture("${name}_plan_shop") {
            val cooks = state.data.cooks.drop(1)
            val choices = listOf(
                ShopChoice(cooks[0], onList = true, ticked = false),
                ShopChoice(cooks[1], onList = false, ticked = true),
                ShopChoice(cooks[1].copy(id = "again"), onList = false, ticked = false, recipeOnList = true),
            )
            Sheet { ShopWeekContent(choices, PlanSamples.today) {} }
        }
        capture("${name}_plan_cards") {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TodayPlanCard(TodayPlan(listOf(salmon), salmon.cook), {}, {})
                    TodayPlanCard(TodayPlan(open = MealKind.DINNER), {}, {})
                    PlanNotice(PlanShoppingChanges(listOf(state.data.cooks[2]), listOf(state.data.cooks[1]), listOf(CookOnList("x", "Fish tacos", true))), {}, {})
                }
            }
        }
    }

    private val chili = PlanSamples.prep.cooks.single()
    private val prepared = PlanSamples.state(PlanSamples.prep).copy(prepDays = WeekDays.ALL)

    @Composable
    private fun Ahead() = Sheet {
        CookAheadContent(PlanSheet.Ahead(PlanSamples.today, MealKind.DINNER, "chili", "Turkey and black bean chili", 6.0), PlanSamples.state(PlanData())) { _, _, _ -> }
    }

    /** Phase 10.3: cooking ahead, where a serving waits, and the batch's sheet. */
    @Test fun prep() {
        capture("${name}_plan_ahead") { Ahead() }
        if (!phone) return
        capture("${name}_plan_prep_week") { PlanScreen(prepared, PlanPageActions()) }
        capture("${name}_plan_freezer") { Sheet { MealContent(prepared.data.meals.last(), prepared, MealSheetActions()) } }
        capture("${name}_plan_batch") { Sheet { CookContent(chili, prepared, MealSheetActions()) } }
        capture("${name}_plan_ahead_font200", fontScale = 2f) { Ahead() }
    }

    @Test fun largeText() {
        if (!phone) return
        capture("${name}_plan_week_font200", fontScale = 2f) { PlanScreen(state, PlanPageActions()) }
        capture("${name}_plan_meal_font200", fontScale = 2f) { Meal() }
        capture("${name}_plan_picker_font200", fontScale = 2f) { Picker() }
        capture("${name}_plan_setup_font200", fontScale = 2f) { PlanSetupScreen(PlanSamples.planning, PlanningActions(), onFinish = {}, onClose = {}) }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} night={1}")
        fun params(): List<Array<Any>> = ScreensScreenshotTest.params()
    }
}
