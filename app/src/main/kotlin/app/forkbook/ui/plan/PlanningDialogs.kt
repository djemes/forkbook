package app.forkbook.ui.plan

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.plan.BudgetFloor
import app.forkbook.core.model.FixedMeal
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealSlot
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.WeekDays
import app.forkbook.ui.common.DiscardChangesDialog
import app.forkbook.ui.nutrition.amountText

// What Settings › Meal planning's rows open.

/** Forkcast's words for a low budget. Forkbook doesn't ask for sex, so both numbers are named (PLAN-2). It warns and never blocks. */
@Composable
internal fun LowBudget(modifier: Modifier = Modifier) {
    val female = amountText(NutrientKey.ENERGY_KCAL, BudgetFloor.MIN_BUDGET_FEMALE_KCAL)
    val male = amountText(NutrientKey.ENERGY_KCAL, BudgetFloor.MIN_BUDGET_MALE_KCAL)
    Warning(stringResource(R.string.planning_low_budget, female, male), modifier)
}

/** An icon with the words: color is never the only signal (CLAUDE.md rule 18). */
@Composable
internal fun Warning(text: String, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.padding(vertical = 4.dp)) {
        Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun DaysDialog(title: String, days: WeekDays, onDismiss: () -> Unit, @StringRes body: Int = R.string.planning_days_body, onSave: (WeekDays) -> Unit) {
    var bits by rememberSaveable { mutableIntStateOf(days.bits) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Muted(stringResource(body))
                WeekdayChips(WeekDays(bits), onChange = { bits = it.bits }, modifier = Modifier.padding(top = 8.dp))
                Row {
                    TextButton(onClick = { bits = WeekDays.ALL.bits }) { Text(stringResource(R.string.plan_days_every)) }
                    TextButton(onClick = { bits = WeekDays.NONE.bits }) { Text(stringResource(R.string.planning_days_clear)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(WeekDays(bits)) }) { Text(stringResource(R.string.targets_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The daily budget or protein. Blank takes it off; a low budget warns here already. */
@Composable
internal fun AmountDialog(
    title: String,
    key: NutrientKey,
    amount: Double?,
    range: ClosedFloatingPointRange<Double>,
    onDismiss: () -> Unit,
    onSave: (Double?) -> Unit,
) {
    val reader = amountReader(key)
    var text by rememberSaveable { mutableStateOf(reader.text(amount)) }
    val typed = reader.read(text, range)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AmountField(stringResource(R.string.targets_amount), text, { text = it }, reader, range)
                if (key == NutrientKey.ENERGY_KCAL && typed.valid && BudgetFloor.warns(typed.base)) LowBudget()
                Muted(stringResource(R.string.planning_amount_blank))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(typed.base) }, enabled = typed.valid) { Text(stringResource(R.string.targets_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A meal's share, as a plain number against the others'. */
@Composable
internal fun ShareDialog(kind: MealKind, weight: Int, onDismiss: () -> Unit, onSave: (Int?) -> Unit) {
    var text by rememberSaveable { mutableStateOf(weight.toString()) }
    val typed = text.trim().toIntOrNull()?.takeIf { it in SHARES }
    val default = MealSlot.default(kind).weight
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(mealName(kind))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Muted(stringResource(R.string.planning_share_body))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.planning_share)) },
                    isError = typed == null,
                    supportingText = if (typed != null) null else ({ Text(stringResource(R.string.targets_invalid, SHARES.first.toString(), SHARES.last.toString())) }),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(typed) }, enabled = typed != null) { Text(stringResource(R.string.targets_save)) } },
        dismissButton = {
            Row {
                if (weight != default) TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.targets_reset)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** A fixed meal's fields, as typed. */
private data class FixedForm(val name: String, val meal: MealKind, val days: Int, val kcal: String, val protein: String, val carbs: String, val fat: String) : java.io.Serializable

/** "Work lunch": what it's called, when it is, and about how much. Saved only on Save; leaving with changes asks first. */
@Composable
internal fun FixedMealSheet(old: FixedMeal?, onDismiss: () -> Unit, onSave: (FixedMeal) -> Unit, onDelete: (FixedMeal) -> Unit) {
    var discarding by rememberSaveable { mutableStateOf(false) }
    var changed by rememberSaveable { mutableStateOf(false) }
    PlanSheetFrame(onDismiss = { if (changed) discarding = true else onDismiss() }) {
        FixedMealContent(old, onChanged = { changed = it }, onSave, onDelete)
    }
    if (discarding) DiscardChangesDialog(onDiscard = onDismiss, onKeepEditing = { discarding = false })
}

@Composable
internal fun FixedMealContent(old: FixedMeal?, onChanged: (Boolean) -> Unit = {}, onSave: (FixedMeal) -> Unit = {}, onDelete: (FixedMeal) -> Unit = {}) {
    val energy = amountReader(NutrientKey.ENERGY_KCAL)
    val grams = amountReader(NutrientKey.PROTEIN_G)
    val start = FixedForm(
        name = old?.name.orEmpty(),
        meal = old?.meal ?: MealKind.LUNCH,
        days = (old?.days ?: WeekDays.WORKDAYS).bits,
        kcal = energy.text(old?.kcal),
        protein = grams.text(old?.proteinG),
        carbs = grams.text(old?.carbsG),
        fat = grams.text(old?.fatG),
    )
    var form by rememberSaveable { mutableStateOf(start) }
    val set = { to: FixedForm ->
        form = to
        onChanged(to != start)
    }
    val kcal = energy.read(form.kcal, MEAL_KCAL)
    val more = listOf(form.protein, form.carbs, form.fat).map { grams.read(it, MACRO_GRAMS) }
    SheetColumn(stringResource(if (old == null) R.string.planning_fixed_add else R.string.planning_fixed_edit)) {
        OutlinedTextField(
            value = form.name,
            onValueChange = { set(form.copy(name = it)) },
            label = { Text(stringResource(R.string.planning_fixed_name)) },
            placeholder = { Text(stringResource(R.string.planning_fixed_example)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        MealChips(form.meal, onPick = { set(form.copy(meal = it)) })
        WeekdayChips(WeekDays(form.days), onChange = { set(form.copy(days = it.bits)) })
        AmountField(stringResource(R.string.planning_fixed_kcal), form.kcal, { set(form.copy(kcal = it)) }, energy, MEAL_KCAL)
        Muted(stringResource(R.string.planning_fixed_optional))
        AmountField(stringResource(R.string.n_protein), form.protein, { set(form.copy(protein = it)) }, grams, MACRO_GRAMS)
        AmountField(stringResource(R.string.n_carbs), form.carbs, { set(form.copy(carbs = it)) }, grams, MACRO_GRAMS)
        AmountField(stringResource(R.string.n_fat), form.fat, { set(form.copy(fat = it)) }, grams, MACRO_GRAMS)
        val amount = kcal.base
        // Says why it can't be saved yet, as the shopping sheet does.
        val missing = form.name.isBlank() || amount == null || form.days == 0
        if (missing) Muted(stringResource(R.string.planning_fixed_missing))
        PlanButton(stringResource(R.string.targets_save), enabled = !missing && kcal.valid && more.all { it.valid }) {
            if (amount != null) onSave(FixedMeal(old?.id.orEmpty(), form.name.trim(), form.meal, WeekDays(form.days), amount, more[0].base, more[1].base, more[2].base))
        }
        if (old != null) {
            TextButton(onClick = { onDelete(old) }, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.planning_fixed_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private val MACRO_GRAMS = 0.0..500.0
private val SHARES = 1..100
