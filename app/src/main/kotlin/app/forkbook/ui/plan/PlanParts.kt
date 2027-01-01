package app.forkbook.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.annotation.DrawableRes
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.UnitConversions
import app.forkbook.core.domain.plan.PlanWeeks
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.model.WeekDays
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.LocalEnergyUnit
import app.forkbook.ui.theme.ForkbookTheme
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

// Pieces the plan's page, sheets and settings share.

/** A sheet in the app's usual shape: a title, then what it holds, scrolling when it has to. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlanSheetFrame(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) { content() }
}

@Composable
internal fun SheetColumn(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .imePadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        SheetTitle(title, subtitle)
        content()
    }
}

@Composable
internal fun SheetTitle(title: String, subtitle: String? = null) {
    Column {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
internal fun PartTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = modifier.semantics { heading() })
}

@Composable
internal fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** One thing a sheet can do, as the Add sheet's rows. */
@Composable
internal fun SheetRow(@DrawableRes icon: Int, text: String, detail: String? = null, error: Boolean = false, onClick: () -> Unit) {
    val color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    ListItem(
        headlineContent = { Text(text, color = color) },
        supportingContent = detail?.let { { Text(it) } },
        leadingContent = { Icon(painterResource(icon), contentDescription = null, tint = if (error) color else MaterialTheme.colorScheme.onSurfaceVariant) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
    )
}

/** "Your servings  −  1½  +". The value is read with its label; each button says what it changes. */
@Composable
internal fun Stepper(label: String, value: String, canLess: Boolean, canMore: Boolean, onLess: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier) {
    val less = stringResource(R.string.plan_less, label)
    val more = stringResource(R.string.plan_more, label)
    val read = stringResource(R.string.plan_stepper_value, label, value)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = read })
        IconButton(onClick = onLess, enabled = canLess) { Icon(painterResource(R.drawable.ic_remove), less) }
        Text(value, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 40.dp).clearAndSetSemantics {})
        IconButton(onClick = onMore, enabled = canMore) { Icon(painterResource(R.drawable.ic_add), more) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MealChips(selected: MealKind?, onPick: (MealKind) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        MealKind.entries.forEach { kind ->
            FilterChip(selected = kind == selected, onClick = { onPick(kind) }, label = { Text(stringResource(mealName(kind))) })
        }
    }
}

/** The weekdays as chips, in the region's order; any number of them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeekdayChips(days: WeekDays, onChange: (WeekDays) -> Unit, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        PlanWeeks.days(locale).forEach { day ->
            val name = PlanDates.weekday(day, locale)
            FilterChip(
                selected = day in days,
                onClick = { onChange(days.with(day, day !in days)) },
                label = { Text(PlanDates.weekdayShort(day, locale), modifier = Modifier.semantics { contentDescription = name }) },
            )
        }
    }
}

/** The next days as chips, one at most. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DayChips(days: List<LocalDate>, selected: LocalDate?, today: LocalDate, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        days.forEach { day ->
            val name = dayHeading(day, today)
            FilterChip(
                selected = day == selected,
                onClick = { onPick(day) },
                label = { Text(if (day == today) stringResource(R.string.plan_today_short) else PlanDates.chip(day, locale), modifier = Modifier.semantics { contentDescription = name }) },
            )
        }
    }
}

/**
 * How far a day's total is along the daily budget. Over it the bar is plum, never red, and the words beside it say so:
 * it's hidden from TalkBack.
 */
@Composable
internal fun BudgetBar(kcal: Double, budget: Double, modifier: Modifier = Modifier) {
    val over = kcal > budget
    val fraction = (kcal / budget).toFloat().coerceIn(0f, 1f)
    Box(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clearAndSetSemantics {}) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(if (over) ForkbookTheme.colors.plum else MaterialTheme.colorScheme.primary))
    }
}

/** A typed amount: [base] in kcal or grams (CLAUDE.md rule 13); null when blank. [valid] is false for a slip. */
internal data class TypedAmount(val base: Double?, val valid: Boolean)

/** Energy is typed in the unit the user reads, kcal or kJ. */
internal class AmountReader(val key: NutrientKey, private val kj: Boolean, private val locale: Locale) {
    fun text(amount: Double?): String = amount?.let { Formats.editable(shown(it), locale) }.orEmpty()

    fun shown(amount: Double): Double = (if (kj) UnitConversions.kcalToKj(amount) else amount).let { if (key == NutrientKey.ENERGY_KCAL) it.roundToInt().toDouble() else it }

    fun read(text: String, range: ClosedFloatingPointRange<Double>): TypedAmount {
        if (text.isBlank()) return TypedAmount(null, true)
        val typed = Formats.parseNumber(text, locale)?.let { if (kj) UnitConversions.kjToKcal(it) else it }
        return TypedAmount(typed, typed != null && typed in range)
    }

    /** "500", for the message that names the range. */
    fun bound(amount: Double): String = Formats.number(shown(amount), locale)
}

@Composable
internal fun amountReader(key: NutrientKey): AmountReader =
    AmountReader(key, key == NutrientKey.ENERGY_KCAL && LocalEnergyUnit.current == EnergyUnit.KJ, LocalConfiguration.current.locales[0])

@Composable
internal fun AmountField(
    label: String,
    text: String,
    onText: (String) -> Unit,
    reader: AmountReader,
    range: ClosedFloatingPointRange<Double>,
    modifier: Modifier = Modifier,
) {
    val valid = reader.read(text, range).valid
    val unit = when {
        reader.key != NutrientKey.ENERGY_KCAL -> R.string.targets_unit_g
        LocalEnergyUnit.current == EnergyUnit.KJ -> R.string.targets_unit_kj
        else -> R.string.targets_unit_kcal
    }
    OutlinedTextField(
        value = text,
        onValueChange = onText,
        label = { Text(label) },
        suffix = { Text(stringResource(unit)) },
        isError = !valid,
        supportingText = if (valid) null else ({ Text(stringResource(R.string.targets_invalid, reader.bound(range.start), reader.bound(range.endInclusive))) }),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}
