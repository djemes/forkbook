package app.forkbook.screens

import app.forkbook.core.data.recipe.GroupChoices
import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.domain.groups.GroupSignals
import app.forkbook.core.domain.groups.RecipeGrouper
import app.forkbook.core.domain.nutrition.NutritionCalculator
import app.forkbook.core.model.Food
import app.forkbook.core.model.FoodSource
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.Nutrients
import app.forkbook.core.model.NutritionStatus
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeGroups
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag
import app.forkbook.ui.nutrition.NutritionView
import app.forkbook.ui.nutrition.OnlineProblem
import app.forkbook.ui.nutrition.PickerState

/** Fixed sample data for screenshots: no dates from the clock, no random IDs. */
object SampleRecipes {

    val curry = Recipe(
        id = "curry",
        title = "Weeknight chicken curry",
        description = "Creamy, mild and ready in half an hour. Good with rice or flatbread.",
        servings = 4.0,
        prepMin = 10,
        cookMin = 25,
        totalMin = 35,
        cuisine = "Indian",
        origin = Origin.IMPORTED_WEB,
        source = RecipeSource(SourcePlatform.WEB, url = "https://example.com/chicken-curry", name = "Example Kitchen"),
        isFavorite = true,
        tags = listOf(Tag("t1", "Weeknight"), Tag("t2", "Spicy")),
        ingredients = listOf(
            Ingredient("i1", "600 g chicken thighs, in chunks", groupLabel = "Curry"),
            Ingredient("i2", "1 onion, finely chopped", groupLabel = "Curry"),
            Ingredient("i3", "3 cloves garlic, grated", groupLabel = "Curry"),
            Ingredient("i4", "2 tbsp curry paste", groupLabel = "Curry"),
            Ingredient("i5", "400 ml coconut milk", groupLabel = "Curry"),
            Ingredient("i6", "1 cup basmati rice", groupLabel = "To serve"),
            Ingredient("i7", "Fresh coriander", groupLabel = "To serve"),
        ),
        steps = listOf(
            Step("s1", "Fry the onion in a little oil over medium heat until soft, about 8 minutes."),
            Step("s2", "Add the garlic and curry paste and stir for 1 minute."),
            Step("s3", "Add the chicken and coconut milk. Simmer for 15 minutes, until the chicken is cooked through."),
            Step("s4", "Meanwhile, cook the rice. Serve the curry over it with coriander."),
        ),
        notes = "Thighs stay juicier than breast. Freezes well for a month.",
    )

    private fun nutrients(kcal: Double, protein: Double, carbs: Double, fat: Double): Nutrients = mapOf(
        NutrientKey.ENERGY_KCAL to kcal,
        NutrientKey.PROTEIN_G to protein,
        NutrientKey.CARBS_G to carbs,
        NutrientKey.FAT_G to fat,
        NutrientKey.SODIUM_MG to kcal / 2,
    )

    private fun bundled(id: String, name: String, nutrients: Nutrients) = Food(FoodSource.USDA_BUNDLED, id, name, nutrientsPer100g = nutrients)

    private val chicken = bundled("1", "Chicken, thigh, meat only, raw", nutrients(121.0, 19.7, 0.0, 4.1))
    private val onion = bundled("2", "Onions, raw", nutrients(40.0, 1.1, 9.3, 0.1))
    private val coconutMilk = bundled("3", "Coconut milk, canned", nutrients(197.0, 2.0, 2.8, 21.3))
    private val foods = listOf(chicken, onion, coconutMilk).associateBy { it.id }

    private fun Ingredient.counted(food: Food, grams: Double, source: GramsSource = GramsSource.STATED) =
        copy(foodId = food.id, grams = grams, gramsSource = source, matchStatus = MatchStatus.MATCHED)

    /** The curry part-way through: matched lines, a typed weight, one that needs a weight, one left out, one with no food. */
    val curryMatched = curry.copy(
        ingredients = curry.ingredients.map { ingredient ->
            when (ingredient.id) {
                "i1" -> ingredient.counted(chicken, 600.0)
                "i2" -> ingredient.counted(onion, 110.0, GramsSource.USDA_PORTION)
                "i5" -> ingredient.counted(coconutMilk, 410.0, GramsSource.USER)
                "i4" -> ingredient.copy(foodId = onion.id, matchStatus = MatchStatus.UNMATCHED)
                "i7" -> ingredient.copy(notCounted = true, matchStatus = MatchStatus.NOT_COUNTED)
                else -> ingredient
            }
        },
        statedNutritionJson = """{"ENERGY_KCAL": 548, "PROTEIN_G": 42}""",
    )

    val curryResult: NutritionCalculator.Result = NutritionCalculator.calculate(
        curryMatched.ingredients.map { NutritionCalculator.Line(it.grams, it.foodId?.let { id -> foods[id]?.nutrientsPer100g }, it.notCounted) },
        servings = curryMatched.servings,
    )

    val curryNutrition: NutritionView = NutritionView.build(curryMatched, foods, curryResult)

    val picker = PickerState(
        ingredientId = "i1",
        line = "600 g chicken thighs, in chunks",
        query = "chicken thighs",
        current = chicken,
        grams = 600.0,
        local = listOf(
            chicken,
            bundled("4", "Chicken, thigh, meat and skin, roasted", nutrients(232.0, 23.3, 0.0, 14.7)),
            bundled("5", "Chicken, thigh, boneless, skinless, grilled", nutrients(179.0, 24.8, 0.0, 8.0)),
        ),
        online = listOf(
            Food(FoodSource.OFF, "6", "Chicken thigh fillets", brand = "Example Farm", nutrientsPer100g = nutrients(145.0, 19.0, 0.5, 7.2)),
        ),
        onlineSearched = true,
        problems = mapOf(FoodSource.USDA to OnlineProblem.RATE_LIMITED),
    )

    /** Per-serving numbers for the Library's rows: kcal, protein, status. */
    private val rowNumbers = mapOf(
        "curry" to Triple(548.0, 42.0, NutritionStatus.CALCULATED),
        "bread" to Triple(180.0, 6.0, NutritionStatus.CALCULATED),
        "salad" to Triple(310.0, 9.0, NutritionStatus.PARTIAL),
        "pasta" to Triple(560.0, 41.0, NutritionStatus.CALCULATED),
        "tacos" to Triple(820.0, 38.0, NutritionStatus.CALCULATED),
    )

    private fun summary(recipe: Recipe) = RecipeSummary(
        id = recipe.id,
        title = recipe.title,
        coverImagePath = null,
        origin = recipe.origin,
        sourcePlatform = recipe.source.platform,
        isFavorite = recipe.isFavorite,
        personalOnly = recipe.personalOnly,
        totalMin = RecipeRules.totalMinutes(recipe.prepMin, recipe.cookMin, recipe.totalMin, recipe.totalMinIsManual),
        servings = recipe.servings,
        cuisine = recipe.cuisine,
        createdAt = 0,
        lastCookedAt = null,
        kcalPerServing = rowNumbers[recipe.id]?.first,
        proteinGPerServing = rowNumbers[recipe.id]?.second,
        nutritionStatus = rowNumbers[recipe.id]?.third,
        parentRecipeId = recipe.parentRecipeId,
    )

    val library: List<RecipeSummary> = listOf(
        curry,
        Recipe(id = "bread", title = "No-knead country bread", prepMin = 15, cookMin = 45, origin = Origin.IMPORTED_COOKBOOK, personalOnly = true),
        Recipe(id = "salad", title = "Greek salad", prepMin = 10, origin = Origin.MANUAL),
        Recipe(id = "pasta", title = "Lighter lasagna", prepMin = 30, cookMin = 40, origin = Origin.AI_ADAPTED),
        Recipe(id = "tacos", title = "Fish tacos with lime slaw", prepMin = 20, cookMin = 10, origin = Origin.IMPORTED_SOCIAL, source = RecipeSource(SourcePlatform.TIKTOK)),
        Recipe(id = "soup", title = "Roasted tomato soup", cookMin = 50, origin = Origin.AI_GENERATED, isFavorite = true),
    ).map(::summary)

    /** The Library with two recipes pinned to the top (LIB-13): the soup, then the tacos. */
    val pinnedLibrary: List<RecipeSummary> = library.map {
        when (it.id) {
            "soup" -> it.copy(pinOrder = 0)
            "tacos" -> it.copy(pinOrder = 1)
            else -> it
        }
    }

    /** The Library's groups (LIB-12), worked out by the app's own rules from the titles. */
    val libraryGroups: Map<String, RecipeGroups> = library.associate { it.id to RecipeGrouper.detect(GroupSignals(it.title, cuisine = it.cuisine)) }
    val libraryGroupChoices = GroupChoices(libraryGroups.values.mapTo(HashSet()) { it.cuisine }, libraryGroups.values.mapTo(HashSet()) { it.type })
}
