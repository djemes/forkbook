package app.forkbook.core.data.plan

import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.dayOf
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.PlanCookEntity
import app.forkbook.core.data.nutrition.NutritionRepository
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.today
import app.forkbook.core.domain.plan.on
import app.forkbook.core.model.CookState
import app.forkbook.core.model.NutritionStatus
import javax.inject.Inject
import javax.inject.Singleton

/** What a day leaves behind when it passes: a plan's past never changes with a recipe or a setting (PLAN-5). */
@Singleton
class PlanUpkeep @Inject constructor(
    private val db: ForkbookDatabase,
    private val recipes: RecipeRepository,
    private val nutrition: NutritionRepository,
    private val clock: Clock,
) {
    private val dao = db.planDao()

    /**
     * Keeps the numbers of cooks whose day has passed, and stores the fixed meals of the days since each was last
     * changed. Run when the app starts, when a plan opens, and before a fixed meal changes. Doing it twice changes nothing.
     */
    suspend fun settle() = db.withTransaction {
        val today = clock.today()
        dao.upsertCooks(dao.unsettled(today.toString()).map { frozen(it) })
        val fixed = dao.fixed()
        if (fixed.isEmpty()) return@withTransaction
        val known = dao.entries().mapNotNull { e -> e.fixedMealId?.let { it to e.date } }.toSet()
        val now = clock.now()
        var position = dao.lastPosition()
        val missing = fixed.flatMap { row ->
            val meal = row.toModel()
            val first = maxOf(dayOf(row.updatedAt), today.minusDays(LOOK_BACK_DAYS))
            generateSequence(first) { it.plusDays(1) }.takeWhile { it < today }
                .filter { it.dayOfWeek in meal.days && (row.id to it.toString()) !in known }
                .map { meal.on(it).toEntity(++position, now) }.toList()
        }
        dao.upsertEntries(missing)
    }

    /** [cook] with its recipe's numbers as they are now. A recipe that's gone leaves it without any. */
    internal suspend fun frozen(cook: PlanCookEntity): PlanCookEntity {
        val recipe = recipes.get(cook.recipeId)
        val result = recipe?.let { nutrition.calculate(it, nutrition.foodsFor(it)) }
        return cook.copy(
            recipeTitle = recipe?.title ?: cook.recipeTitle,
            nutritionJson = (if (recipe != null && result != null) CookNutrition.of(recipe, result) else CookNutrition()).encode(),
            nutritionStatus = result?.status ?: NutritionStatus.UNAVAILABLE,
        )
    }

    /** "Done cooking": the recipe's cook planned for today, if there is one, is cooked and keeps its numbers. */
    internal suspend fun cookedToday(recipeId: String) {
        dao.plannedOn(recipeId, clock.today().toString())?.let { dao.upsertCooks(listOf(cooked(it))) }
    }

    internal suspend fun cooked(cook: PlanCookEntity): PlanCookEntity {
        val now = clock.now()
        return frozen(cook).copy(state = CookState.COOKED, cookedAt = now, updatedAt = now)
    }

    private companion object {
        /** A phone that wasn't used for longer than this has no fixed meals for the days before. */
        const val LOOK_BACK_DAYS = 60L
    }
}
