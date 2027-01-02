package app.forkbook.core.model

/**
 * Kinds of food an ingredient can be (PLAN-15, PLAN-16): the nine major allergens the FDA names first, then what diet
 * styles and variety need. Stored by enum name, so never rename an entry; add new ones at the end.
 */
enum class FoodGroup {
    MILK,
    EGGS,
    FISH,

    /** Crustaceans, and also clams, squid and the like. */
    SHELLFISH,
    TREE_NUTS,
    PEANUTS,
    WHEAT,
    SOY,
    SESAME,
    POULTRY,
    BEEF,
    PORK,
    LAMB,

    /** Meat that doesn't say of what, and the rarer ones. */
    OTHER_MEAT,
    GELATIN,
    HONEY,
    BEANS,
    ;

    companion object {
        /** The quick picks of "Leave out". */
        val ALLERGENS = listOf(MILK, EGGS, FISH, SHELLFISH, TREE_NUTS, PEANUTS, WHEAT, SOY, SESAME)
    }
}

/** A diet style that filters: a recipe with something it leaves out is never suggested. Stored by enum name. */
enum class DietRule { VEGETARIAN, VEGAN, PESCATARIAN }

/** A diet style that only ranks: nothing is left out for it. Stored by enum name. */
enum class DietFocus { HIGH_PROTEIN, MEDITERRANEAN, LOWER_CARB, HIGH_FIBER }

/** What a recipe may need to be cooked. Stored by enum name. */
enum class Equipment { OVEN, AIR_FRYER, SLOW_COOKER, PRESSURE_COOKER, MICROWAVE, GRILL, BLENDER }

/** How a taste counts: [LIKE] ranks up, [DISLIKE] far down, [NEVER] is never suggested. Stored by enum name. */
enum class TasteKind { LIKE, DISLIKE, NEVER }

enum class TasteSubject { FOOD, CUISINE, TYPE }

/** Whether the user said it, or said yes to what Forkbook noticed. */
enum class TasteOrigin { USER, LEARNED }

/** [SUGGESTED] waits for an answer and counts for nothing; [DISMISSED] was answered No, and isn't asked again. */
enum class TasteState { ACTIVE, SUGGESTED, DISMISSED }

/** Why a meal was swapped, when the user says. Only [INGREDIENT] teaches taste. Stored by enum name. */
enum class SwapReason { NOT_IN_THE_MOOD, TOO_LONG, INGREDIENT, HAD_RECENTLY }

/**
 * One thing known about the user's taste. [value] is a [FoodGroup], [CuisineGroup] or [TypeGroup] as [groupValue] writes
 * it, or a food as the user typed it.
 */
data class TasteRule(
    val kind: TasteKind,
    val subject: TasteSubject,
    val value: String,
    val origin: TasteOrigin = TasteOrigin.USER,
    val state: TasteState = TasteState.ACTIVE,
    /** How many swaps it was learned from. */
    val evidence: Int? = null,
) {
    /** One rule for each thing, the same on every phone: "peanut" is liked, left out or never used, not two of them. */
    val id: String get() = "${subject.name}:${value.trim().lowercase()}"

    /** The kind of food it names, when it isn't typed text. */
    val foodGroup: FoodGroup? get() = if (subject == TasteSubject.FOOD) FoodGroup.entries.firstOrNull { groupValue(it) == value } else null

    companion object {
        /** "#MILK": nothing typed starts with "#". */
        fun groupValue(group: FoodGroup): String = "#${group.name}"
    }
}
