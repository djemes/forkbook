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
}
