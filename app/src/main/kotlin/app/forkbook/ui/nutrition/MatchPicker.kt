package app.forkbook.ui.nutrition

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.Food
import app.forkbook.core.model.FoodSource
import app.forkbook.core.model.NutrientKey
import app.forkbook.core.network.FoodApiError
import app.forkbook.ui.format.Formats
import app.forkbook.ui.help.HelpLink
import app.forkbook.ui.help.HelpLinks

/** Why an online source failed, as the picker says it. */
enum class OnlineProblem {
    OFFLINE,
    INVALID_KEY,
    RATE_LIMITED,
    SERVER,
    ;

    companion object {
        fun of(error: FoodApiError) = when (error) {
            is FoodApiError.Offline -> OFFLINE
            is FoodApiError.InvalidKey -> INVALID_KEY
            is FoodApiError.RateLimited -> RATE_LIMITED
            is FoodApiError.Server, is FoodApiError.BadResponse -> SERVER
        }
    }
}

/** The match picker for one ingredient (NUT-3). */
data class PickerState(
    val ingredientId: String,
    val line: String,
    val query: String,
    val current: Food? = null,
    val grams: Double? = null,
    val userGrams: Boolean = false,
    val local: List<Food> = emptyList(),
    val online: List<Food> = emptyList(),
    val searchingOnline: Boolean = false,
    val onlineSearched: Boolean = false,
    val onlineEnabled: Boolean = true,
    val problems: Map<FoodSource, OnlineProblem> = emptyMap(),
) {
    val foundNothingOnline: Boolean get() = onlineSearched && !searchingOnline && online.isEmpty() && problems.isEmpty()
}

data class PickerActions(
    val onQuery: (String) -> Unit = {},
    val onSearchOnline: () -> Unit = {},
    val onChoose: (Food) -> Unit = {},
    val onGrams: (Double?) -> Unit = {},
    val onDismiss: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchPickerSheet(state: PickerState, actions: PickerActions) {
    ModalBottomSheet(onDismissRequest = actions.onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        MatchPicker(state, actions)
    }
}

@Composable
fun MatchPicker(state: PickerState, actions: PickerActions) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(horizontal = 16.dp).navigationBarsPadding().imePadding(),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                Text(stringResource(R.string.picker_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Text(state.line, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                WeightField(state, actions)
                OutlinedTextField(
                    value = state.query,
                    onValueChange = actions.onQuery,
                    label = { Text(stringResource(R.string.picker_search)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        state.current?.let { food ->
            item { Heading(stringResource(R.string.picker_current)) }
            item { FoodRow(food, selected = true, onClick = null) }
        }
        // Online first: it's one button until asked, and it would be lost under a full page of local results.
        item { Heading(stringResource(R.string.picker_online_results)) }
        item { OnlinePart(state, actions) }
        items(state.online, key = { "online-" + it.id }) { food -> FoodRow(food, selected = food.id == state.current?.id) { actions.onChoose(food) } }
        item { Heading(stringResource(R.string.picker_offline_results)) }
        if (state.local.isEmpty()) item { Note(stringResource(R.string.picker_no_results)) }
        items(state.local, key = { "local-" + it.id }) { food -> FoodRow(food, selected = food.id == state.current?.id) { actions.onChoose(food) } }
        item { Note(stringResource(R.string.picker_remembered), Modifier.padding(vertical = 16.dp)) }
    }
}

@Composable
private fun WeightField(state: PickerState, actions: PickerActions) {
    val locale = LocalConfiguration.current.locales[0]
    var text by remember(state.ingredientId, state.grams) { mutableStateOf(state.grams?.takeIf { state.userGrams }?.let { Formats.editable(it, locale) }.orEmpty()) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(R.string.picker_weight)) },
            placeholder = { state.grams?.let { Text(Formats.number(it, locale)) } },
            supportingText = { Text(stringResource(R.string.picker_weight_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = { actions.onGrams(Formats.parseNumber(text, locale)?.takeIf { it > 0 }) },
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(stringResource(R.string.picker_weight_save))
        }
    }
}

@Composable
private fun OnlinePart(state: PickerState, actions: PickerActions) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when {
            !state.onlineEnabled -> Note(stringResource(R.string.picker_online_off))
            state.searchingOnline -> Note(stringResource(R.string.picker_searching))
            else -> TextButton(onClick = actions.onSearchOnline) {
                Icon(painterResource(R.drawable.ic_search), contentDescription = null)
                Text(stringResource(R.string.picker_search_online), modifier = Modifier.padding(start = 8.dp))
            }
        }
        state.problems.forEach { (source, problem) ->
            Note(problemText(source, problem), color = MaterialTheme.colorScheme.error)
            // The sheet closes first, so it isn't still open on the way back from Help.
            HelpLink(HelpLinks.online(problem), onOpen = actions.onDismiss)
        }
        if (state.foundNothingOnline) Note(stringResource(R.string.picker_no_results))
    }
}

@Composable
private fun problemText(source: FoodSource, problem: OnlineProblem): String = when (problem) {
    OnlineProblem.OFFLINE -> stringResource(R.string.picker_error_offline)
    OnlineProblem.INVALID_KEY -> stringResource(R.string.picker_error_usda_key)
    OnlineProblem.RATE_LIMITED -> stringResource(R.string.picker_error_rate_limited)
    OnlineProblem.SERVER -> stringResource(R.string.picker_error_server, stringResource(if (source == FoodSource.OFF) R.string.source_name_off else R.string.source_name_usda))
}

/** One food: its name, brand, source badge and energy per 100 g, so similar entries can be told apart. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FoodRow(food: Food, selected: Boolean, onClick: (() -> Unit)?) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(food.name, style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                SourceBadge(food.source)
                food.brand?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                food.nutrientsPer100g[NutrientKey.ENERGY_KCAL]?.let { kcal ->
                    Text(
                        stringResource(R.string.picker_kcal_per_100g, amountText(NutrientKey.ENERGY_KCAL, kcal)),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun SourceBadge(source: FoodSource) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(6.dp)) {
        Text(
            stringResource(
                when (source) {
                    FoodSource.USDA_BUNDLED -> R.string.source_usda_bundled
                    FoodSource.USDA -> R.string.source_usda
                    FoodSource.OFF -> R.string.source_off
                    FoodSource.CUSTOM -> R.string.source_custom
                },
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier)
}
