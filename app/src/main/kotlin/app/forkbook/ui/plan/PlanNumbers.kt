package app.forkbook.ui.plan

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.forkbook.R
import app.forkbook.core.domain.UnitConversions
import app.forkbook.core.domain.plan.DayTotal
import app.forkbook.core.domain.plan.MealRoom
import app.forkbook.core.domain.plan.TotalKind
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.MealNumbers
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.NutrientUnit
import app.forkbook.core.model.NutritionStatus
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.LocalEnergyUnit
import app.forkbook.ui.nutrition.NutrientText
import app.forkbook.ui.nutrition.amountText

/** "≈ 650 kcal · 38 g protein"; null when there's no number at all. */
@Composable
internal fun numbersText(numbers: MealNumbers): String? {
    val kcal = numbers.kcal ?: return null
    val energy = withTrust(NutrientKey.ENERGY_KCAL, kcal, numbers)
    return numbers.proteinG?.let { stringResource(R.string.library_row_nutrition, energy, withTrust(NutrientKey.PROTEIN_G, it, numbers)) } ?: energy
}

/** A lower bound says "at least", an estimate "≈": never by color alone. */
@Composable
private fun withTrust(key: NutrientKey, amount: Double, numbers: MealNumbers): String {
    val text = amountText(key, amount)
    return when {
        numbers.status == NutritionStatus.PARTIAL -> stringResource(R.string.nutrition_at_least, text)
        numbers.estimated -> stringResource(R.string.plan_about, text)
        else -> text
    }
}

/** A day's energy, against the daily budget when there is one: "≈ 1,450 of 2,000 kcal". */
@Composable
internal fun dayEnergyText(total: DayTotal, budgetKcal: Double?): String? {
    val kcal = total.kcal ?: return null
    val amount = if (budgetKcal == null) amountText(NutrientKey.ENERGY_KCAL, kcal) else energyNumber(kcal)
    val trusted = withKind(amount, total.kind)
    return if (budgetKcal == null) trusted else stringResource(R.string.plan_of, trusted, amountText(NutrientKey.ENERGY_KCAL, budgetKcal))
}

@Composable
private fun withKind(amount: String, kind: TotalKind): String = when (kind) {
    TotalKind.EXACT -> amount
    TotalKind.ESTIMATE -> stringResource(R.string.plan_about, amount)
    TotalKind.AT_LEAST -> stringResource(R.string.nutrition_at_least, amount)
}

/** A day's protein, marked as its energy is: "at least 13 of 120 g protein" when a meal's protein isn't known. */
@Composable
internal fun dayProteinText(total: DayTotal, proteinG: Double?): String? {
    val protein = total.proteinG ?: return null
    val locale = LocalConfiguration.current.locales[0]
    return if (proteinG == null) {
        stringResource(R.string.plan_protein, withKind(amountText(NutrientKey.PROTEIN_G, protein), total.proteinKind))
    } else {
        val planned = withKind(NutrientText.number(protein, NutrientUnit.G, locale), total.proteinKind)
        stringResource(R.string.plan_protein_of, planned, amountText(NutrientKey.PROTEIN_G, proteinG))
    }
}

/** Energy without its unit, in kcal or kJ as the user reads it. */
@Composable
internal fun energyNumber(kcal: Double): String {
    val shown = if (LocalEnergyUnit.current == EnergyUnit.KJ) UnitConversions.kcalToKj(kcal) else kcal
    return NutrientText.number(shown, NutrientUnit.KCAL, LocalConfiguration.current.locales[0])
}

/** "Up to 600 kcal, at least 35 g protein"; null with no budget. */
@Composable
internal fun roomText(room: MealRoom): String? {
    val most = room.kcalMax?.let { stringResource(R.string.plan_room_kcal, amountText(NutrientKey.ENERGY_KCAL, it)) }
    val least = room.proteinMinG?.let { amountText(NutrientKey.PROTEIN_G, it) }
    return when {
        most != null && least != null -> stringResource(R.string.plan_room_both, most, least)
        most != null -> most
        least != null -> stringResource(R.string.plan_room_protein, least)
        else -> null
    }
}

/** "3 servings left". */
@Composable
internal fun leftText(servings: Double): String =
    pluralStringResource(R.plurals.plan_left, Formats.pluralCount(servings), Formats.number(servings, LocalConfiguration.current.locales[0]))
