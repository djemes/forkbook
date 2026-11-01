package app.forkbook.screens

import app.forkbook.core.domain.RecipeRules
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSource
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.SourcePlatform
import app.forkbook.core.model.Step
import app.forkbook.core.model.Tag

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
    )

    val library: List<RecipeSummary> = listOf(
        curry,
        Recipe(id = "bread", title = "No-knead country bread", prepMin = 15, cookMin = 45, origin = Origin.IMPORTED_COOKBOOK, personalOnly = true),
        Recipe(id = "salad", title = "Greek salad", prepMin = 10, origin = Origin.MANUAL),
        Recipe(id = "pasta", title = "Lighter lasagna", prepMin = 30, cookMin = 40, origin = Origin.AI_ADAPTED),
        Recipe(id = "tacos", title = "Fish tacos with lime slaw", prepMin = 20, cookMin = 10, origin = Origin.IMPORTED_SOCIAL, source = RecipeSource(SourcePlatform.TIKTOK)),
        Recipe(id = "soup", title = "Roasted tomato soup", cookMin = 50, origin = Origin.AI_GENERATED, isFavorite = true),
    ).map(::summary)
}
