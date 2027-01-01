package app.forkbook.ui.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.plan.PlanWeeks
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.WeekDays
import java.time.LocalDate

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

/** The next days as chips. What a tap does to [selected] is the caller's. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DayChips(
    days: List<LocalDate>,
    selected: Collection<LocalDate>,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    enabled: (LocalDate) -> Boolean = { true },
) {
    val locale = LocalConfiguration.current.locales[0]
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        days.forEach { day ->
            val name = dayHeading(day, today)
            FilterChip(
                selected = day in selected,
                onClick = { onPick(day) },
                enabled = enabled(day),
                label = {
                    val text = if (day == today) stringResource(R.string.plan_today_short) else PlanDates.chip(day, locale)
                    Text(text, modifier = Modifier.semantics { contentDescription = name })
                },
            )
        }
    }
}
