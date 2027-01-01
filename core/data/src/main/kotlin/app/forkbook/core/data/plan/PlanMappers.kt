package app.forkbook.core.data.plan

import app.forkbook.core.data.db.FixedMealEntity
import app.forkbook.core.data.db.MealSlotEntity
import app.forkbook.core.data.db.PlanCookEntity
import app.forkbook.core.data.db.PlanEntryEntity
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.MealNumbers
import app.forkbook.core.model.MealSlot
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.WeekDays
import java.time.LocalDate

internal fun MealSlotEntity.toModel() = MealSlot(kind, WeekDays(plannedDays), weight)

internal fun MealSlot.toEntity(now: Long) = MealSlotEntity(kind, plannedDays.bits, weight, now)

internal fun FixedMealEntity.toModel() = FixedMeal(id, name, meal, WeekDays(days), kcal, proteinG, carbsG, fatG)

internal fun FixedMeal.toEntity(createdAt: Long, now: Long) =
    FixedMealEntity(id, name, meal, days.bits, kcal, proteinG, carbsG, fatG, createdAt, now)

/** Kept numbers win; without them the cook still follows its recipe. */
internal fun PlanCookEntity.toModel(recipe: RecipeSummary?, estimated: Boolean) = PlannedCook(
    id = id,
    recipeId = recipeId,
    title = recipe?.title ?: recipeTitle,
    date = LocalDate.parse(date),
    servings = servings,
    goneServings = goneServings,
    state = state,
    numbers = nutritionJson?.let(CookNutrition::decode)?.numbers(nutritionStatus) ?: recipe?.numbers(estimated) ?: MealNumbers.Unknown,
    recipe = recipe,
)

/** A recipe's numbers per serving, as a plan shows them. */
fun RecipeSummary.numbers(estimated: Boolean = false) =
    MealNumbers(kcalPerServing, proteinGPerServing, carbsGPerServing, fatGPerServing, nutritionStatus ?: NutritionStatus.UNAVAILABLE, estimated)

internal fun PlanEntryEntity.toModel(cook: PlannedCook?) = PlannedMeal(
    id = id,
    date = LocalDate.parse(date),
    meal = meal,
    kind = kind,
    title = cook?.title ?: title,
    servings = servings,
    state = state,
    cook = cook,
    fixedMealId = fixedMealId,
    // Typed by the user, so always "≈".
    typed = if (kind == PlanEntryKind.COOK) null else MealNumbers(kcal, proteinG, carbsG, fatG, estimated = true),
    position = position,
    storage = storage,
)

internal fun PlannedMeal.toEntity(position: Long, now: Long) = PlanEntryEntity(
    id = id,
    date = date.toString(),
    meal = meal,
    position = position,
    kind = kind,
    cookId = cook?.id,
    fixedMealId = fixedMealId,
    title = title,
    servings = servings,
    kcal = typed?.kcal,
    proteinG = typed?.proteinG,
    carbsG = typed?.carbsG,
    fatG = typed?.fatG,
    storage = storage,
    state = state,
    createdAt = now,
    updatedAt = now,
)

internal fun PlannedCook.toEntity(now: Long) = PlanCookEntity(
    id = id,
    recipeId = checkNotNull(recipeId),
    recipeTitle = title,
    date = date.toString(),
    servings = servings,
    goneServings = goneServings,
    state = state,
    cookedAt = null,
    nutritionJson = null,
    nutritionStatus = null,
    shoppedServings = null,
    createdAt = now,
    updatedAt = now,
)
