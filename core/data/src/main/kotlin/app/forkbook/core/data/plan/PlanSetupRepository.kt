package app.forkbook.core.data.plan

import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealSlot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** The meals of the day and the fixed ones, as Settings keeps them. */
data class PlanSetup(val slots: List<MealSlot> = MealSlot.defaults(), val fixed: List<FixedMeal> = emptyList())

/** Settings › Meal planning's meals (PLAN-1, PLAN-2). The daily budget is in `AppSettings.planning`. */
@Singleton
class PlanSetupRepository @Inject constructor(
    private val db: ForkbookDatabase,
    private val upkeep: PlanUpkeep,
    private val clock: Clock,
) {
    private val dao = db.planDao()

    val setup: Flow<PlanSetup> = db.invalidationTracker.createFlow("meal_slot", "fixed_meal").conflate().map {
        val saved = dao.slots().associate { it.kind to it.toModel() }
        PlanSetup(MealKind.entries.map { saved[it] ?: MealSlot.default(it) }, dao.fixed().map { it.toModel() })
    }

    suspend fun saveSlot(slot: MealSlot) = dao.upsertSlots(listOf(slot.toEntity(clock.now())))

    /** The days that have passed keep the meal as it was. A blank ID is a new one. Returns its ID. */
    suspend fun saveFixed(meal: FixedMeal): String {
        upkeep.settle()
        val id = meal.id.ifEmpty { UUID.randomUUID().toString() }
        val now = clock.now()
        val createdAt = dao.fixed().firstOrNull { it.id == id }?.createdAt ?: now
        dao.upsertFixed(meal.copy(id = id).toEntity(createdAt, now))
        return id
    }

    suspend fun deleteFixed(id: String) {
        upkeep.settle()
        dao.deleteFixed(id)
    }
}
