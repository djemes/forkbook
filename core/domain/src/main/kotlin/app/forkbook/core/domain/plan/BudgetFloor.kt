package app.forkbook.core.domain.plan

/**
 * Forkcast's lowest daily budgets (`NutritionConstants`). Forkcast picks one by sex; Forkbook never asks for body data,
 * so it warns below the higher one and names both. It warns and never blocks a budget. Below the lower one Forkbook
 * doesn't choose meals by itself (Phase 10.4): planning by hand still works.
 */
object BudgetFloor {
    const val MIN_BUDGET_MALE_KCAL = 1500.0
    const val MIN_BUDGET_FEMALE_KCAL = 1200.0

    /** What a budget may be typed as: anything else is a slip. */
    val TYPED = 500.0..10_000.0
    val TYPED_PROTEIN = 1.0..500.0

    fun warns(kcal: Double?): Boolean = kcal != null && kcal < MIN_BUDGET_MALE_KCAL

    fun plansByItself(kcal: Double?): Boolean = kcal == null || kcal >= MIN_BUDGET_FEMALE_KCAL
}
