package app.forkbook.ui.plan

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.plan.Leftovers
import app.forkbook.core.domain.plan.MealPrep
import app.forkbook.core.domain.plan.PlanDay
import app.forkbook.core.model.CookState
import app.forkbook.core.model.MealKind
import app.forkbook.core.model.MealStorage
import app.forkbook.core.model.PlanEntryKind
import app.forkbook.core.model.PlanEntryState
import app.forkbook.core.model.PlannedCook
import app.forkbook.core.model.PlannedMeal
import app.forkbook.ui.recipe.CoverImage

@Composable
internal fun MealRow(meal: PlannedMeal, state: PlanUiState, narrow: Boolean, onRemove: (() -> Unit)?, onClick: () -> Unit) {
    val skipped = meal.state == PlanEntryState.SKIPPED
    val remove = stringResource(R.string.plan_remove)
    PlanRow(
        picture = {
            when (meal.kind) {
                PlanEntryKind.COOK -> Cover(meal.cook)
                PlanEntryKind.FIXED, PlanEntryKind.OUT -> RowIcon(R.drawable.ic_restaurant)
            }
        },
        narrow = narrow,
        modifier = Modifier.semantics {
            if (onRemove != null) customActions = listOf(CustomAccessibilityAction(remove) { onRemove(); true })
        },
        onClick = onClick,
    ) {
        Text(stringResource(mealName(meal.meal)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(
            meal.title,
            style = MaterialTheme.typography.titleSmall.copy(textDecoration = if (skipped) TextDecoration.LineThrough else null),
            color = if (skipped) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (!skipped) mealNumbers(meal)?.let { Muted(it) }
        mealNote(meal, state)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (!skipped) CheckWarning(state.checks[meal.cook?.recipeId])
    }
}

/** "1½ servings · 980 kcal · 57 g protein": the servings only when they aren't one. */
@Composable
internal fun mealNumbers(meal: PlannedMeal): String? {
    val numbers = numbersText(meal.numbers)
    val servings = servingsText(meal.servings).takeIf { meal.kind == PlanEntryKind.COOK && meal.servings != 1.0 } ?: return numbers
    return numbers?.let { stringResource(R.string.plan_two, servings, it) } ?: servings
}

/** What the row says about its food: skipped, cooked, how much is made, or whose leftovers these are. */
@Composable
internal fun mealNote(meal: PlannedMeal, state: PlanUiState): String? {
    if (meal.state == PlanEntryState.SKIPPED) return stringResource(if (meal.kind == PlanEntryKind.FIXED) R.string.plan_not_today else R.string.plan_skipped)
    val cook = meal.cook ?: return null
    return when {
        !Leftovers.isFirst(meal, state.data.meals) -> {
            val frozen = MealPrep.storage(meal) == MealStorage.FREEZER
            if (frozen) stringResource(R.string.plan_two, leftoversFrom(cook), stringResource(R.string.plan_from_freezer)) else leftoversFrom(cook)
        }
        cook.state == CookState.COOKED -> stringResource(R.string.plan_cooked)
        cook.servings > meal.servings -> stringResource(R.string.plan_makes, servingsText(cook.servings))
        else -> null
    }
}

@Composable
internal fun leftoversFrom(cook: PlannedCook): String =
    stringResource(R.string.plan_leftovers_from, PlanDates.inSentence(cook.date, LocalConfiguration.current.locales[0]))

/** A cook with no meal on its own day: made ahead for others. */
@Composable
internal fun BatchRow(cook: PlannedCook, state: PlanUiState, narrow: Boolean, onClick: (() -> Unit)?) {
    PlanRow(
        picture = { Cover(cook) },
        narrow = narrow,
        onClick = onClick,
    ) {
        Text(stringResource(R.string.plan_batch), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(cook.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Muted(
            when (cook.state) {
                CookState.COOKED -> stringResource(R.string.plan_cooked)
                CookState.SKIPPED -> stringResource(R.string.plan_skipped)
                CookState.PLANNED -> stringResource(R.string.plan_makes, servingsText(cook.servings))
            },
        )
        val left = state.left(cook)
        if (cook.state != CookState.SKIPPED && left >= Leftovers.SMALLEST) {
            Text(leftText(left), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (cook.state == CookState.PLANNED) CheckWarning(state.checks[cook.recipeId])
    }
}

/** A meal to plan: "Choose dinner", and the room it has. */
@Composable
internal fun OpenMealRow(kind: MealKind, state: PlanUiState, day: PlanDay, onClick: () -> Unit) {
    PlanRow(picture = null, onClick = onClick) {
        Text(stringResource(mealName(kind)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.plan_choose), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        roomText(state.room(day.date, kind))?.let { Muted(it) }
    }
}

/** A prep day with nothing to cook ahead yet. */
@Composable
internal fun PrepRow(onClick: () -> Unit) {
    PlanRow(picture = null, onClick = onClick) {
        Text(stringResource(R.string.plan_prep_day), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.plan_prep_choose), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PlanRow(
    picture: (@Composable () -> Unit)?,
    /** Null for a row that only says something. */
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** One of seven columns: no room for a picture. */
    narrow: Boolean = false,
    content: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .then(modifier)
            .padding(8.dp),
    ) {
        if (!narrow) picture?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
    }
}

@Composable
private fun Cover(cook: PlannedCook?) = CoverImage(cook?.recipe?.coverImagePath, Modifier.size(48.dp), corner = 10.dp, iconSize = 20.dp)

@Composable
private fun RowIcon(@DrawableRes icon: Int) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) { Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
}
