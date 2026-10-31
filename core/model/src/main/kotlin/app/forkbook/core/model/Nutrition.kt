package app.forkbook.core.model

/**
 * How complete a number is (NUT-5). Shown everywhere a nutrition number appears. Stored by enum name, so
 * never rename an entry; add new ones at the end.
 */
enum class NutritionStatus {
    /** Every counted ingredient matched and has this nutrient. */
    CALCULATED,

    /** Some counted ingredients are missing; the value is a lower bound ("at least"). */
    PARTIAL,

    /** The source's own numbers, shown beside Forkbook's, never mixed in. */
    STATED_BY_SOURCE,

    /** No data: shown as "—", never as 0. */
    UNAVAILABLE,
}

/** One nutrient's amount and how far it can be trusted. [amount] is null exactly when [status] is UNAVAILABLE. */
data class NutrientValue(
    val amount: Double?,
    val status: NutritionStatus,
    /**
     * Share of the counted ingredients' weight whose food has this nutrient (0–1). Micronutrients with low
     * coverage show "incomplete data" (NUT-5).
     */
    val coverage: Double,
) {
    companion object {
        val Unavailable = NutrientValue(null, NutritionStatus.UNAVAILABLE, 0.0)
    }
}
