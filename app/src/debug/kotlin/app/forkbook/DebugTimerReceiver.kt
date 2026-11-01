package app.forkbook

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.timer.TimerEngine
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Debug builds only: timers and a recipe from adb, for the test matrix in planning/ARCHITECTURE.md §8.
 * `adb -s emulator-5554 shell am broadcast -n app.forkbook/.DebugTimerReceiver --el seconds 10 --es label Bake` starts
 * a timer; `--es stop Bake` stops it, as the notification's Stop does; `--ez seed true` adds a short recipe to cook.
 */
@AndroidEntryPoint
class DebugTimerReceiver : BroadcastReceiver() {
    @Inject lateinit var engine: TimerEngine

    @Inject lateinit var recipes: RecipeRepository

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val stop = intent.getStringExtra("stop")
                when {
                    intent.getBooleanExtra("seed", false) -> recipes.save(SAMPLE)
                    stop != null -> engine.timers.first().firstOrNull { it.label == stop }?.let { engine.remove(it.id) }
                    else -> engine.start(intent.getStringExtra("label") ?: "Test", null, null, intent.getLongExtra("seconds", 10L) * 1000L)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        // Test data for adb, never shown in a release build.
        @SuppressLint("ForkbookHardcodedText")
        val SAMPLE = Recipe(
            id = "debug-sample",
            title = "Quick test bread",
            servings = 4.0,
            ingredients = listOf(
                Ingredient("d1", "2 cups all-purpose flour"),
                Ingredient("d2", "2 large eggs"),
                Ingredient("d3", "1 cup whole milk"),
                Ingredient("d4", "1 tsp salt"),
            ),
            steps = listOf(
                Step("d5", "Whisk the flour and salt, then stir in the eggs and milk."),
                Step("d6", "Let the dough rest for 12 seconds."),
                Step("d7", "Bake at 350°F for 20 to 30 seconds, then cool for 15 seconds."),
            ),
        )
    }
}
