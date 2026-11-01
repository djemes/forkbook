package app.forkbook.ui.cooking

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.cooking.StepPart
import app.forkbook.core.model.Ingredient
import app.forkbook.core.model.TimerState
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.detail.GroupTitle
import app.forkbook.ui.format.Formats
import app.forkbook.ui.theme.CookingIngredient
import app.forkbook.ui.theme.CookingStep

/** Mise en place (CK-2): how much to make, which timers are coming, and what's needed. Beside the step, the side pane has the list. */
@Composable
internal fun BeforeYouStart(state: CookingUiState, actions: CookingActions, showIngredients: Boolean) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        Text(
            state.recipe?.title.orEmpty(),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        ServingsRow(state.servings, actions.onServings)
        if (state.scaled) {
            Text(stringResource(R.string.cooking_scaled_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        NeededTimers(state)
        if (showIngredients) {
            UnitsChips(state, actions.onUnits)
            IngredientChecklist(state, actions.onCheck)
        }
    }
}

@Composable
private fun NeededTimers(state: CookingUiState) {
    val needed = state.content.needed
    if (needed.isEmpty()) return
    val locale = LocalConfiguration.current.locales[0]
    val items = needed.map { timer ->
        val length = Formats.duration(timer.durationMs, locale)
        timer.name?.let { stringResource(R.string.cooking_needed_item, length, it.lowercase(locale)) } ?: length
    }
    Text(
        stringResource(R.string.cooking_needed, items.joinToString(stringResource(R.string.list_separator))),
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun ServingsRow(servings: Double, onServings: (Double) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onServings(if (servings <= 1.0) MIN_SERVINGS else servings - 1.0) }, enabled = servings > MIN_SERVINGS) {
            Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.cooking_servings_less))
        }
        Text(
            pluralStringResource(R.plurals.recipe_servings, Formats.pluralCount(servings), Formats.number(servings, locale)),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onServings(if (servings < 1.0) 1.0 else servings + 1.0) }) {
            Icon(painterResource(R.drawable.ic_add), stringResource(R.string.cooking_servings_more))
        }
    }
}

/** As written · Metric · US (CK-8). A choice that isn't the Settings default looks temporary, and a tap on it goes back. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UnitsChips(state: CookingUiState, onUnits: (UnitSystem?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((system, name) in listOf(UnitSystem.AS_WRITTEN to R.string.units_as_written, UnitSystem.METRIC to R.string.units_metric, UnitSystem.US to R.string.units_us)) {
            val selected = state.units == system
            val temporary = selected && system != state.defaultUnits
            FilterChip(
                selected = selected,
                onClick = { onUnits(if (temporary) null else system) },
                label = { Text(if (temporary) stringResource(R.string.units_this_recipe_only, stringResource(name)) else stringResource(name)) },
                trailingIcon = if (temporary) {
                    { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.units_back_to_default), Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = if (temporary) colors.primaryContainer else colors.secondaryContainer,
                    selectedLabelColor = if (temporary) colors.onPrimaryContainer else colors.onSecondaryContainer,
                ),
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

/** Every ingredient, ticked off by hand, with its group headings. A changed line keeps the original under it (CK-8). */
@Composable
internal fun IngredientChecklist(state: CookingUiState, onCheck: (String, Boolean) -> Unit) {
    val ingredients = state.recipe?.ingredients.orEmpty()
    Column {
        var group: String? = null
        for (ingredient in ingredients) {
            if (ingredient.groupLabel != group) {
                group = ingredient.groupLabel
                group?.let { GroupTitle(it) }
            }
            ChecklistRow(state, ingredient, onCheck)
        }
    }
}

@Composable
private fun ChecklistRow(state: CookingUiState, ingredient: Ingredient, onCheck: (String, Boolean) -> Unit) {
    val checked = ingredient.id in state.checked
    val line = state.content.lines[ingredient.id] ?: return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox) { onCheck(ingredient.id, it) }
            .padding(vertical = 4.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column {
            Text(
                cookingLineText(line),
                style = CookingIngredient,
                color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            if (line.changed) {
                Text(stringResource(R.string.cooking_as_written, line.original), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** One step: the text, its timers, and the ingredients it mentions (CK-3, CK-4). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StepPage(state: CookingUiState, step: CookStep, actions: CookingActions) {
    val fallback = stringResource(R.string.cooking_step_label, step.index + 1)
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        step.section?.let { GroupTitle(it) }
        Text(
            stepText(step.parts) { actions.onTimer(TimerRequest(it.span.name ?: fallback, step.index, it.span.lowMs)) },
            style = CookingStep,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (step.durations.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (duration in step.durations) DurationChip(state, step, duration, fallback, actions)
            }
        }
        val mentioned = step.ingredientIds.mapNotNull { state.content.lines[it] }
        if (mentioned.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.cooking_for_this_step),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.semantics { heading() },
                )
                mentioned.forEach { Text(cookingLineText(it), style = CookingIngredient, color = MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
}

/** The tap target for a duration: a tap starts the timer, a long press gives the choices (CK-4, CK-6). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DurationChip(state: CookingUiState, step: CookStep, duration: StepPart.Duration, fallback: String, actions: CookingActions) {
    val label = duration.span.name ?: fallback
    val started = state.timers.any { it.recipeId == state.recipe?.id && it.stepIndex == step.index && it.label == label && it.state != TimerState.DONE }
    var options by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val text = duration.span.name?.let { stringResource(R.string.cooking_timer_chip, it, duration.text) } ?: duration.text
    Surface(
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        shape = CircleShape,
        modifier = Modifier.combinedClickable(
            role = Role.Button,
            onClickLabel = stringResource(R.string.cooking_timer_start),
            onLongClickLabel = stringResource(R.string.cooking_timer_options),
            onLongClick = { options = true },
            onClick = { if (!started) actions.onTimer(TimerRequest(label, step.index, duration.span.lowMs)) },
        ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Icon(painterResource(if (started) R.drawable.ic_check else R.drawable.ic_timer), contentDescription = null, modifier = Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
    if (options) {
        TimerOptionsDialog(duration, onDismiss = { options = false }, onHere = { actions.onTimerHere(TimerRequest(label, step.index, it)) }) {
            actions.onTimerInClock(TimerRequest(label, step.index, it))
        }
    }
}

/** Choose a range's end, or type any length, and where it runs (CK-4, CK-6). */
@Composable
private fun TimerOptionsDialog(duration: StepPart.Duration, onDismiss: () -> Unit, onHere: (Long) -> Unit, onClock: (Long) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val span = duration.span
    var minutes by rememberSaveable { mutableStateOf(wholeMinutes(span.lowMs)) }
    val typed = Formats.parseNumber(minutes, locale)?.takeIf { it > 0 && it <= MAX_TIMER_MINUTES }
    val length = typed?.let { (it * MS_PER_MINUTE).toLong() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cooking_timer_options)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(duration.text, style = MaterialTheme.typography.bodyLarge)
                span.highMs?.let { high ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (end in listOf(span.lowMs, high)) {
                            FilterChip(
                                selected = length == end,
                                onClick = { minutes = wholeMinutes(end) },
                                label = { Text(Formats.duration(end, locale)) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
                val label = stringResource(R.string.cooking_timer_minutes)
                OutlinedTextField(
                    value = minutes,
                    onValueChange = { minutes = it },
                    label = { Text(label) },
                    isError = typed == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                )
                TextButton(
                    enabled = length != null,
                    onClick = {
                        length?.let(onClock)
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.cooking_timer_use_clock)) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = length != null,
                onClick = {
                    length?.let(onHere)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.cooking_timer_start)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun wholeMinutes(ms: Long): String {
    val minutes = ms.toDouble() / MS_PER_MINUTE
    return if (minutes == Math.floor(minutes)) minutes.toLong().toString() else minutes.toString()
}

/** The last page: a note if there's one, "Done cooking", and a quiet confirmation (CK-11). No streaks, no scores. */
@Composable
internal fun Finish(state: CookingUiState, actions: CookingActions) {
    var note by rememberSaveable { mutableStateOf("") }
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        if (state.finished) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.cooking_finished), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            }
            Text(stringResource(R.string.cooking_finished_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = actions.onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.cooking_back_to_recipe)) }
        } else {
            Text(stringResource(R.string.cooking_finish_body), style = MaterialTheme.typography.bodyLarge)
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(stringResource(R.string.cooking_note_label)) },
                placeholder = { Text(stringResource(R.string.cooking_note_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { actions.onDone(note.trim()) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.cooking_done)) }
        }
    }
}

private const val MIN_SERVINGS = 0.5
private const val MS_PER_MINUTE = 60_000.0
private const val MAX_TIMER_MINUTES = 5_999.0
