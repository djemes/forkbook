package app.forkbook.core.domain.shopping

import app.forkbook.core.domain.ask.AskWords
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.MatchStatus
import app.forkbook.core.model.MeasureUnit

/** The shopping list's rules for adding from a recipe (SHOP-1): what starts ticked, and the scale. Pure, no Android. */
object Shopping {

    private val WATER = Regex("^(?:cold |hot |warm |boiling |ice |iced )?(?:water|agua|ice|gelo)(?: .*)?$")
    private val SMALL = setOf(MeasureUnit.PINCH, MeasureUnit.DASH, MeasureUnit.DROP)

    /**
     * "Salt, to taste", "a pinch of", "oil for frying", optional lines, plain water and the pantry staples set to Hide
     * ([hidden]) start unticked: most kitchens have them.
     */
    fun startsTicked(ingredient: Ingredient, hidden: Collection<String> = emptyList()): Boolean {
        val name = ingredient.canonicalName ?: Aisles.foodName(ingredient.originalText)
        val unit = ingredient.unit?.let { u -> MeasureUnit.entries.firstOrNull { it.name == u } }
        return !ingredient.notCounted && !ingredient.isOptional && !ingredient.toTaste && unit !in SMALL &&
            ingredient.matchStatus != MatchStatus.NOT_COUNTED && !WATER.matches(AskWords.fold(name)) &&
            !PantryStaples.matches(hidden, name)
    }

    /** How much a recipe's lines grow or shrink at [servings]; 1 when the recipe's own number is unknown or zero. */
    fun scale(servings: Double, recipeServings: Double): Double =
        if (recipeServings > 0 && servings > 0) servings / recipeServings else 1.0
}
