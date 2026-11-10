package app.forkbook.core.data.recipe

import app.forkbook.core.data.db.IngredientEntity
import app.forkbook.core.data.db.RecipeEntity
import app.forkbook.core.data.db.RecipeFtsEntity
import app.forkbook.core.data.db.RecipeSummaryRow
import app.forkbook.core.data.db.StepEntity
import app.forkbook.core.data.db.TagEntity
import app.forkbook.core.data.nutrition.NutritionSummary
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.core.model.TypeGroup

internal fun Recipe.toEntity(summary: NutritionSummary? = null) = RecipeEntity(
    id = id,
    title = title,
    description = description,
    coverImagePath = coverImagePath,
    servings = servings,
    yieldText = yieldText,
    prepMin = prepMin,
    cookMin = cookMin,
    totalMin = totalMin,
    totalMinIsManual = totalMinIsManual,
    cookedWeightG = cookedWeightG,
    cuisine = cuisine,
    notes = notes,
    language = language,
    origin = origin,
    sourcePlatform = source.platform,
    sourceUrl = source.url,
    sourceName = source.name,
    sourceAuthor = source.author,
    cookbookTitle = source.cookbookTitle,
    cookbookPage = source.cookbookPage,
    parentRecipeId = parentRecipeId,
    personalOnly = personalOnly,
    statedNutritionJson = statedNutritionJson,
    isFavorite = isFavorite,
    isDraft = isDraft,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastCookedAt = lastCookedAt,
    timesCooked = timesCooked,
    kcalPerServing = summary?.kcalPerServing,
    proteinGPerServing = summary?.proteinGPerServing,
    carbsGPerServing = summary?.carbsGPerServing,
    fatGPerServing = summary?.fatGPerServing,
    nutritionStatus = summary?.status,
    servingsEstimated = servingsEstimated,
    preferredServings = preferredServings,
    groupCuisine = groupCorrection.cuisine?.id,
    groupType = groupCorrection.type?.id,
    pinOrder = pinOrder,
    videoUrl = videoUrl,
)

internal fun RecipeEntity.toModel(ingredients: List<IngredientEntity>, steps: List<StepEntity>, tags: List<TagEntity>) = Recipe(
    id = id,
    title = title,
    description = description,
    coverImagePath = coverImagePath,
    servings = servings,
    servingsEstimated = servingsEstimated,
    preferredServings = preferredServings,
    yieldText = yieldText,
    prepMin = prepMin,
    cookMin = cookMin,
    totalMin = totalMin,
    totalMinIsManual = totalMinIsManual,
    cookedWeightG = cookedWeightG,
    cuisine = cuisine,
    notes = notes,
    language = language,
    origin = origin,
    source = RecipeSource(sourcePlatform, sourceUrl, sourceName, sourceAuthor, cookbookTitle, cookbookPage),
    parentRecipeId = parentRecipeId,
    personalOnly = personalOnly,
    statedNutritionJson = statedNutritionJson,
    isFavorite = isFavorite,
    isDraft = isDraft,
    createdAt = createdAt,
    updatedAt = updatedAt,
    lastCookedAt = lastCookedAt,
    timesCooked = timesCooked,
    groupCorrection = GroupCorrection(CuisineGroup.fromId(groupCuisine), TypeGroup.fromId(groupType)),
    pinOrder = pinOrder,
    videoUrl = videoUrl,
    ingredients = ingredients.sortedBy { it.position }.map { it.toModel() },
    steps = steps.sortedBy { it.position }.map { Step(it.id, it.text, it.sectionLabel) },
    tags = tags.map { it.toModel() }.sortedBy { it.name.lowercase() },
)

internal fun Ingredient.toEntity(recipeId: String, position: Int) = IngredientEntity(
    id = id,
    recipeId = recipeId,
    position = position,
    groupLabel = groupLabel,
    originalText = originalText,
    quantity = quantity,
    quantityMax = quantityMax,
    unit = unit,
    unitRaw = unitRaw,
    name = name,
    preparation = preparation,
    isOptional = isOptional,
    notCounted = notCounted,
    grams = grams,
    gramsSource = gramsSource,
    foodId = foodId,
    matchStatus = matchStatus,
    matchConfidence = matchConfidence,
)

internal fun IngredientEntity.toModel() = Ingredient(
    id = id,
    originalText = originalText,
    groupLabel = groupLabel,
    name = name,
    quantity = quantity,
    quantityMax = quantityMax,
    unit = unit,
    unitRaw = unitRaw,
    preparation = preparation,
    isOptional = isOptional,
    notCounted = notCounted,
    grams = grams,
    gramsSource = gramsSource,
    foodId = foodId,
    matchStatus = matchStatus,
    matchConfidence = matchConfidence,
)

internal fun Step.toEntity(recipeId: String, position: Int) = StepEntity(id, recipeId, position, sectionLabel, text)

internal fun TagEntity.toModel() = Tag(id, name, kind)

internal fun RecipeSummaryRow.toModel() = RecipeSummary(
    id = id,
    title = title,
    coverImagePath = coverImagePath,
    origin = origin,
    sourcePlatform = sourcePlatform,
    isFavorite = isFavorite,
    personalOnly = personalOnly,
    totalMin = totalMin,
    servings = servings,
    cuisine = cuisine,
    createdAt = createdAt,
    lastCookedAt = lastCookedAt,
    kcalPerServing = kcalPerServing,
    proteinGPerServing = proteinGPerServing,
    carbsGPerServing = carbsGPerServing,
    fatGPerServing = fatGPerServing,
    nutritionStatus = nutritionStatus,
    parentRecipeId = parentRecipeId,
    pinOrder = pinOrder,
)

/** The searchable text of a recipe (LIB-4: title, description, ingredients, tags, cuisine, notes). */
internal fun Recipe.toFts() = RecipeFtsEntity(
    recipeId = id,
    title = title,
    description = description.orEmpty(),
    ingredients = ingredients.joinToString("\n") { it.originalText },
    tags = tags.joinToString("\n") { it.name },
    cuisine = cuisine.orEmpty(),
    notes = notes.orEmpty(),
)
