package app.forkbook.core.data.plan

import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.PlanCookEntity
import app.forkbook.core.data.db.PlanEntryEntity
import app.forkbook.core.data.db.TasteSignalEntity
import app.forkbook.core.data.recipe.CookingRecord
import app.forkbook.core.data.recipe.toModel
import app.forkbook.core.data.taste.TasteRepository
import app.forkbook.core.data.today
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.MealPrep
import app.forkbook.core.domain.plan.PlanCopy
import app.forkbook.core.domain.plan.PlanMath
import app.forkbook.core.domain.plan.ShoppedCook
import app.forkbook.core.domain.plan.SwapWhy
import app.forkbook.core.domain.plan.WeekFill
import app.forkbook.core.model.CookState
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealNumbers
import app.forkbook.core.model.MealSlot
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** A plan as it's stored, read in one go: a meal always comes with its cook, and a cook with all its meals. */
data class PlanData(
    /** Every meal of the day, in order; one never changed is as it starts. */
    val slots: List<MealSlot> = MealSlot.defaults(),
    val fixed: List<FixedMeal> = emptyList(),
    val cooks: List<PlannedCook> = emptyList(),
    val meals: List<PlannedMeal> = emptyList(),
    /** What the shopping list was last told about each cook, by its ID. */
    val shopped: Map<String, Double> = emptyMap(),
) {
    val shoppedCooks: List<ShoppedCook> get() = cooks.map { ShoppedCook(it, shopped[it.id]) }

    /** The days from [start]. */
    fun days(start: LocalDate, count: Int, today: LocalDate) = PlanMath.days(start, count, today, slots, fixed, meals, cooks)
}

/** How a plan was before an edit, for its Undo. */
class PlanUndo internal constructor(
    internal val cooks: List<PlanCookEntity>,
    internal val entries: List<PlanEntryEntity>,
    internal val addedCooks: List<String>,
    internal val addedEntries: List<String>,
    internal val cooked: CookingRecord.Before? = null,
    /** What the plan said about taste before, and what the edit added to it. */
    internal val signals: List<TasteSignalEntity> = emptyList(),
    internal val addedSignals: List<String> = emptyList(),
)

/**
 * The meal plan (PLAN-3 to PLAN-6). Every edit answers with its Undo, or null when it changed nothing. What a day comes
 * to is never stored: [PlanMath] works it out from the recipes.
 */
@Singleton
@Suppress("TooManyFunctions") // One function per thing the user does to a plan.
class PlanRepository @Inject constructor(
    private val db: ForkbookDatabase,
    private val upkeep: PlanUpkeep,
    private val cooking: CookingRecord,
    private val taste: TasteRepository,
    private val clock: Clock,
) {
    private val dao = db.planDao()
    private val tasteDao = db.tasteDao()
    private val recipeDao = db.recipeDao()

    /** The plan from [from] on, with the cooks it still eats from. Read whole whenever one of its tables changes. */
    fun observe(from: LocalDate): Flow<PlanData> =
        db.invalidationTracker.createFlow("meal_slot", "fixed_meal", "plan_cook", "plan_entry", "recipe", "recipe_ingredient")
            .conflate().map { read(from) }.distinctUntilChanged()

    suspend fun read(from: LocalDate): PlanData = db.withTransaction {
        val saved = dao.slots().associate { it.kind to it.toModel() }
        val recipes = dao.recipes().associate { it.id to it.toModel() }
        val estimated = dao.estimatedRecipes().toSet()
        val rows = dao.cooksFrom(from.toString())
        val cooks = rows.associate { it.id to it.toModel(recipes[it.recipeId], it.recipeId in estimated) }
        PlanData(
            slots = MealKind.entries.map { saved[it] ?: MealSlot.default(it) },
            fixed = dao.fixed().map { it.toModel() },
            cooks = cooks.values.toList(),
            meals = dao.entriesFrom(from.toString()).map { it.toModel(cooks[it.cookId]) },
            shopped = rows.mapNotNull { row -> row.shoppedServings?.let { row.id to it } }.toMap(),
        )
    }

    /** Cooks [recipeId] for a meal: [servings] made, [mine] of them for this meal and the rest leftovers. */
    suspend fun addRecipe(recipeId: String, date: LocalDate, meal: MealKind, servings: Double? = null, mine: Double = 1.0): PlanUndo? = edit {
        val recipe = recipeDao.recipe(recipeId)?.takeIf { !it.isDraft } ?: return@edit
        val now = clock.now()
        val made = (servings ?: recipe.preferredServings ?: recipe.servings).coerceIn(Leftovers.SMALLEST, MAX_SERVINGS)
        val cook = PlannedCook(newId(), recipeId, recipe.title, date, maxOf(made, mine)).toEntity(now)
        dao.upsertCooks(listOf(cook))
        dao.upsertEntries(listOf(entry(date, meal, PlanEntryKind.COOK, recipe.title, mine).copy(cookId = cook.id)))
    }

    /** Plans what's left of [cookId] for a meal: [servings], or what there is. Not before it's cooked. */
    suspend fun addLeftover(cookId: String, date: LocalDate, meal: MealKind, servings: Double = 1.0): PlanUndo? = edit {
        val cook = dao.cook(cookId)?.takeIf { it.state != CookState.SKIPPED && it.date <= date.toString() } ?: return@edit
        val mine = minOf(servings, left(cook))
        if (mine < Leftovers.SMALLEST) return@edit
        dao.upsertEntries(listOf(entry(date, meal, PlanEntryKind.COOK, cook.recipeTitle, mine).copy(cookId = cookId)))
    }

    /** One serving of what's left of [cookId] on each of [dates], as far as it goes; the first days first. */
    suspend fun addLeftovers(cookId: String, dates: Collection<LocalDate>, meal: MealKind): PlanUndo? = edit {
        val cook = dao.cook(cookId)?.takeIf { it.state != CookState.SKIPPED } ?: return@edit
        addServings(cook, dates.filter { it.toString() >= cook.date }.sorted().take(MealPrep.daysFor(left(cook))), meal)
    }

    /**
     * "Cook ahead": [servings] of [recipeId] made on [date], and one of them for [meal] on each of [days]. With none, the
     * whole cook is left over until the user plans it.
     */
    suspend fun addAhead(recipeId: String, date: LocalDate, servings: Double, days: Collection<LocalDate>, meal: MealKind): PlanUndo? = edit {
        val recipe = recipeDao.recipe(recipeId)?.takeIf { !it.isDraft } ?: return@edit
        val cook = PlannedCook(newId(), recipeId, recipe.title, date, servings.coerceIn(1.0, MAX_SERVINGS)).toEntity(clock.now())
        dao.upsertCooks(listOf(cook))
        addServings(cook, days.filter { it >= date }.sorted().take(MealPrep.daysFor(cook.servings)), meal)
    }

    private suspend fun addServings(cook: PlanCookEntity, dates: List<LocalDate>, meal: MealKind) =
        dates.forEach { dao.upsertEntries(listOf(entry(it, meal, PlanEntryKind.COOK, cook.recipeTitle, 1.0).copy(cookId = cook.id))) }

    /** "Keep it in": the fridge or the freezer. What the days say anyway isn't stored, so it follows them. */
    suspend fun setStorage(entryId: String, storage: MealStorage): PlanUndo? = edit {
        val row = dao.entry(entryId) ?: return@edit
        val cook = row.cookId?.let { dao.cook(it) } ?: return@edit
        val chosen = storage.takeIf { it != MealPrep.automatic(LocalDate.parse(cook.date), LocalDate.parse(row.date)) }
        if (chosen != row.storage) dao.upsertEntries(listOf(row.copy(storage = chosen, updatedAt = clock.now())))
    }

    /** "Eating out", with a number only if the user typed one. */
    suspend fun addOut(date: LocalDate, meal: MealKind, title: String, kcal: Double?): PlanUndo? = edit {
        dao.upsertEntries(listOf(entry(date, meal, PlanEntryKind.OUT, title, 1.0).copy(kcal = kcal)))
    }

    /** Eating out's name and number, changed. */
    suspend fun changeOut(entryId: String, title: String, kcal: Double?): PlanUndo? = edit {
        val row = dao.entry(entryId)?.takeIf { it.kind == PlanEntryKind.OUT } ?: return@edit
        dao.upsertEntries(listOf(row.copy(title = title, kcal = kcal, updatedAt = clock.now())))
    }

    /** How much is made ([cooked], never less than what's planned and gone) and how much of it this meal takes. */
    suspend fun setServings(entryId: String, cooked: Double, mine: Double): PlanUndo? = edit {
        val row = dao.entry(entryId) ?: return@edit
        val cook = row.cookId?.let { dao.cook(it) } ?: return@edit
        val now = clock.now()
        val taken = mine.coerceIn(Leftovers.SMALLEST, MAX_SERVINGS)
        val others = dao.entriesOf(cook.id).filter { it.id != entryId && it.state == PlanEntryState.PLANNED }.sumOf { it.servings }
        dao.upsertEntries(listOf(row.copy(servings = taken, updatedAt = now)))
        dao.upsertCooks(listOf(cook.copy(servings = cooked.coerceIn(Leftovers.SMALLEST, MAX_SERVINGS).coerceAtLeast(taken + others + cook.goneServings), updatedAt = now)))
    }

    /**
     * To another day or meal. Moving the meal a cook was planned with moves the cook; the meals that would then come
     * before it are taken off, which the page asks about first ([Leftovers.before]). Leftovers can't go before their cook.
     */
    suspend fun move(entryId: String, date: LocalDate, meal: MealKind): PlanUndo? = edit {
        val row = dao.entry(entryId)?.takeIf { it.kind != PlanEntryKind.FIXED } ?: return@edit
        val now = clock.now()
        // On another day, where it waits is worked out again.
        val storage = row.storage.takeIf { row.date == date.toString() }
        val moved = row.copy(date = date.toString(), meal = meal, position = dao.lastPosition() + 1, storage = storage, updatedAt = now)
        val cook = row.cookId?.let { dao.cook(it) }
        if (cook != null && cook.state != CookState.COOKED && isFirst(row, cook)) {
            dao.upsertCooks(listOf(cook.copy(date = date.toString(), updatedAt = now)))
            dao.deleteEntries(dao.entriesOf(cook.id).filter { it.id != entryId && it.date < date.toString() }.map { it.id })
        } else if (cook != null && date.toString() < cook.date) {
            return@edit
        }
        dao.upsertEntries(listOf(moved))
    }

    /**
     * Takes a meal off. Its cook goes too when nothing else eats from it, or [withRest] with everything that does;
     * otherwise what it took is left over. A fixed meal is only taken off this day.
     */
    suspend fun remove(entryId: String, withRest: Boolean = false): PlanUndo? = edit {
        val row = dao.entry(entryId) ?: return@edit
        if (row.kind == PlanEntryKind.FIXED) {
            dao.upsertEntries(listOf(row.copy(state = PlanEntryState.SKIPPED, updatedAt = clock.now())))
            return@edit
        }
        val cook = row.cookId?.let { dao.cook(it) }
        val rest = cook?.let { c -> dao.entriesOf(c.id).filter { it.id != entryId } }.orEmpty()
        dao.deleteEntries(listOf(entryId) + if (withRest) rest.map { it.id } else emptyList())
        // Something cooked and not eaten is left over, even with no meal on the plan.
        val unused = rest.isEmpty() && cook?.state != CookState.COOKED
        if (cook != null && (withRest || unused)) dao.deleteCooks(listOf(cook.id))
    }

    /** How much of a cook made ahead is made: never less than what's planned and gone. */
    suspend fun setCooked(cookId: String, servings: Double): PlanUndo? = edit {
        val cook = dao.cook(cookId)?.takeIf { it.state != CookState.COOKED } ?: return@edit
        val needed = maxOf(1.0, cook.servings - left(cook))
        dao.upsertCooks(listOf(cook.copy(servings = servings.coerceIn(needed, maxOf(needed, MAX_SERVINGS)), updatedAt = clock.now())))
    }

    /** A cook made ahead, to another day. Meals that would then come before it are taken off, as in [move]. */
    suspend fun moveCook(cookId: String, date: LocalDate): PlanUndo? = edit {
        val cook = dao.cook(cookId)?.takeIf { it.state != CookState.COOKED } ?: return@edit
        dao.upsertCooks(listOf(cook.copy(date = date.toString(), updatedAt = clock.now())))
        dao.deleteEntries(dao.entriesOf(cookId).filter { it.date < date.toString() }.map { it.id })
    }

    /** A cook and every meal eaten from it. */
    suspend fun removeCook(cookId: String): PlanUndo? = edit {
        dao.deleteEntries(dao.entriesOf(cookId).map { it.id })
        dao.deleteCooks(listOf(cookId))
    }

    /** "Skipped", and back. A cook nothing else eats from is skipped with its meal. */
    suspend fun setSkipped(entryId: String, skipped: Boolean): PlanUndo? = edit {
        val row = dao.entry(entryId) ?: return@edit
        val now = clock.now()
        dao.upsertEntries(listOf(row.copy(state = if (skipped) PlanEntryState.SKIPPED else PlanEntryState.PLANNED, updatedAt = now)))
        row.cookId?.let { dao.cook(it) }?.let { taste.skipped(entryId, it.recipeId, it.recipeTitle, skipped) }
        val cook = row.cookId?.let { dao.cook(it) }?.takeIf { it.state != CookState.COOKED } ?: return@edit
        val wanted = if (dao.entriesOf(cook.id).all { it.state == PlanEntryState.SKIPPED }) CookState.SKIPPED else CookState.PLANNED
        if (cook.state != wanted) dao.upsertCooks(listOf(cook.copy(state = wanted, updatedAt = now)))
    }

    /** A fixed meal that isn't on this one day, or is again. */
    suspend fun setFixedOff(meal: PlannedMeal, off: Boolean): PlanUndo? = edit {
        val state = if (off) PlanEntryState.SKIPPED else PlanEntryState.PLANNED
        val now = clock.now()
        val row = dao.entry(meal.id)?.copy(state = state, updatedAt = now) ?: meal.copy(state = state).toEntity(dao.lastPosition() + 1, now)
        dao.upsertEntries(listOf(row))
    }

    /** "Mark as cooked": what Done cooking does, for a cook made without cooking mode. */
    suspend fun markCooked(cookId: String): PlanUndo? {
        val recipeId = dao.cook(cookId)?.takeIf { it.state != CookState.COOKED }?.recipeId ?: return null
        val before = cooking.before(recipeId)
        val undo = edit {
            dao.cook(cookId)?.let { dao.upsertCooks(listOf(upkeep.cooked(it))) }
            cooking.markCooked(recipeId, null, planned = false)
        } ?: return null
        return PlanUndo(undo.cooks, undo.entries, undo.addedCooks, undo.addedEntries, before, undo.signals, undo.addedSignals)
    }

    /** Servings shared or thrown away: no longer left over. */
    suspend fun markGone(cookId: String, servings: Double): PlanUndo? = edit {
        val cook = dao.cook(cookId) ?: return@edit
        val gone = minOf(servings, left(cook))
        if (gone > 0) dao.upsertCooks(listOf(cook.copy(goneServings = cook.goneServings + gone, updatedAt = clock.now())))
    }

    /** "Copy last week": [PlanCopy.week] into the week starting [start]. */
    suspend fun copyLastWeek(start: LocalDate): PlanUndo? = edit {
        val from = start.minusDays(PlanMath.DAYS_IN_WEEK)
        val data = read(from)
        val today = clock.today()
        val taken = data.days(start, PlanMath.DAYS_IN_WEEK.toInt(), today).flatMap { it.meals }
        val copy = PlanCopy.week(from, today, data.cooks, data.meals, taken, ::newId)
        val now = clock.now()
        var position = dao.lastPosition()
        dao.upsertCooks(copy.cooks.map { it.toEntity(now) })
        dao.upsertEntries(copy.meals.map { it.toEntity(++position, now) })
    }

    /**
     * "Swap": another recipe for a planned meal, [mine] servings of it. Swapping the meal a cook was planned with swaps the
     * cook, and the meals that eat its leftovers eat the new one's; a leftover on its own gets a cook of its own. The new
     * cook is another one to the shopping list, which offers to follow. What was swapped and [why] is remembered.
     */
    suspend fun swap(entryId: String, recipeId: String, mine: Double = 1.0, why: SwapWhy = SwapWhy()): PlanUndo? = edit {
        val row = dao.entry(entryId)?.takeIf { it.kind == PlanEntryKind.COOK } ?: return@edit
        val old = row.cookId?.let { dao.cook(it) } ?: return@edit
        val recipe = recipeDao.recipe(recipeId)?.takeIf { !it.isDraft && it.id != old.recipeId } ?: return@edit
        val now = clock.now()
        val whole = old.state != CookState.COOKED && isFirst(row, old)
        val rest = if (whole) dao.entriesOf(old.id).filter { it.id != entryId } else emptyList()
        val needed = mine + rest.filter { it.state == PlanEntryState.PLANNED }.sumOf { it.servings }
        val made = maxOf(recipe.preferredServings ?: recipe.servings, needed).coerceIn(Leftovers.SMALLEST, MAX_SERVINGS)
        val cook = PlannedCook(newId(), recipeId, recipe.title, LocalDate.parse(row.date), made).toEntity(now)
        dao.upsertCooks(listOf(cook))
        val swapped = row.copy(servings = mine, state = PlanEntryState.PLANNED, storage = null)
        dao.upsertEntries((rest + swapped).map { it.copy(cookId = cook.id, title = recipe.title, updatedAt = now) })
        if (old.state != CookState.COOKED && dao.entriesOf(old.id).isEmpty()) dao.deleteCooks(listOf(old.id))
        taste.swapped(old.recipeId, old.recipeTitle, why)
        taste.chosen(recipeId, recipe.title)
    }

    /** "Use this plan": a suggested week, on the meals that are still open and with the recipes that are still there. */
    suspend fun use(fill: WeekFill): PlanUndo? = edit {
        val now = clock.now()
        val taken = dao.entries().map { it.date to it.meal }.toSet()
        val known = (dao.cooks().map { it.id } + fill.cooks.filter { recipeDao.recipe(checkNotNull(it.recipeId)) != null }.map { it.id }).toSet()
        val meals = fill.meals.filter { (it.date.toString() to it.meal) !in taken && it.cook?.id in known }
        val eaten = meals.mapNotNull { it.cook?.id }.toSet()
        var position = dao.lastPosition()
        dao.upsertCooks(fill.cooks.filter { it.id in eaten }.map { it.toEntity(now) })
        dao.upsertEntries(meals.map { it.toEntity(++position, now) })
    }

    /** Takes off what's planned from today to the end of the week starting [start]. What's cooked and fixed meals stay. */
    suspend fun clearWeek(start: LocalDate): PlanUndo? = edit {
        val days = maxOf(start, clock.today()).toString()..start.plusDays(PlanMath.DAYS_IN_WEEK - 1).toString()
        val cooks = dao.cooks().filter { it.date in days && it.state != CookState.COOKED }.map { it.id }.toSet()
        val gone = dao.entries().filter { it.cookId in cooks || it.date in days && it.kind != PlanEntryKind.FIXED }
        dao.deleteEntries(gone.map { it.id })
        dao.deleteCooks(cooks.toList())
    }

    /** Puts an edit back. */
    suspend fun undo(undo: PlanUndo) = db.withTransaction {
        dao.deleteEntries(undo.addedEntries)
        dao.deleteCooks(undo.addedCooks)
        dao.upsertCooks(undo.cooks)
        dao.upsertEntries(undo.entries)
        undo.cooked?.let { cooking.restore(it) }
        if (undo.addedSignals.isNotEmpty() || undo.signals.isNotEmpty()) {
            tasteDao.deleteSignals(undo.addedSignals)
            tasteDao.upsertSignals(undo.signals)
            taste.learn()
        }
    }

    /** Runs [change] and compares the plan before and after it. */
    private suspend fun edit(change: suspend () -> Unit): PlanUndo? = db.withTransaction {
        val cooks = dao.cooks()
        val entries = dao.entries()
        val signals = tasteDao.planSignals()
        change()
        val cooksAfter = dao.cooks().associateBy { it.id }
        val entriesAfter = dao.entries().associateBy { it.id }
        val signalsAfter = tasteDao.planSignals().associateBy { it.id }
        val undo = PlanUndo(
            cooks = cooks.filter { cooksAfter[it.id] != it },
            entries = entries.filter { entriesAfter[it.id] != it },
            addedCooks = (cooksAfter.keys - cooks.map { it.id }.toSet()).toList(),
            addedEntries = (entriesAfter.keys - entries.map { it.id }.toSet()).toList(),
            signals = signals.filter { signalsAfter[it.id] != it },
            addedSignals = (signalsAfter.keys - signals.map { it.id }.toSet()).toList(),
        )
        undo.takeIf { it.cooks.isNotEmpty() || it.entries.isNotEmpty() || it.addedCooks.isNotEmpty() || it.addedEntries.isNotEmpty() }
    }

    private suspend fun left(cook: PlanCookEntity): Double =
        cook.servings - cook.goneServings - dao.entriesOf(cook.id).filter { it.state == PlanEntryState.PLANNED }.sumOf { it.servings }

    private suspend fun isFirst(row: PlanEntryEntity, cook: PlanCookEntity): Boolean =
        row.date == cook.date && dao.entriesOf(cook.id).filter { it.date == cook.date }.minWithOrNull(compareBy({ it.meal.ordinal }, { it.position }, { it.id }))?.id == row.id

    private suspend fun entry(date: LocalDate, meal: MealKind, kind: PlanEntryKind, title: String, servings: Double): PlanEntryEntity =
        PlannedMeal(newId(), date, meal, kind, title, servings, typed = MealNumbers(null)).toEntity(dao.lastPosition() + 1, clock.now())

    private fun newId() = UUID.randomUUID().toString()

    companion object {
        /** Servings of one cook: as far as the steppers go. */
        const val MAX_SERVINGS = 50.0
    }
}
