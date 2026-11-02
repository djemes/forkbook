package app.forkbook.core.data.nutrition

import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.recipe.RecipeRepository
import javax.inject.Inject
import javax.inject.Singleton

/** One-off nutrition work that isn't a user's edit. */
@Singleton
class NutritionUpkeep @Inject constructor(
    db: ForkbookDatabase,
    private val recipes: RecipeRepository,
    private val nutrition: NutritionRepository,
) {
    private val dao = db.nutritionDao()

    /**
     * Calculates nutrition for recipes saved before it existed (database v1), once. Offline and local: it
     * matches against the bundled database only, and doesn't change the recipes' edit time.
     */
    suspend fun calculateMissing() {
        for (id in dao.uncalculated()) {
            val recipe = recipes.get(id) ?: continue
            recipes.restore(nutrition.resolve(recipe, previous = recipe).recipe)
        }
    }

    /**
     * Adds carbs and fat per serving to recipes calculated before v9 (Phase 6.1), from their own food snapshots only:
     * no matching and no edit (CLAUDE.md rule 12). A recipe whose foods have neither stays null and is looked at
     * again next time, which is cheap and local.
     */
    suspend fun fillCarbsAndFat() {
        for (id in dao.withoutCarbsAndFat()) {
            val recipe = recipes.get(id) ?: continue
            val summary = nutrition.summary(nutrition.calculate(recipe, nutrition.foodsFor(recipe)))
            dao.setCarbsAndFat(id, summary.carbsGPerServing, summary.fatGPerServing)
        }
    }
}
