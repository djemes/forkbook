package app.forkbook.ui.taste

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.model.CuisineGroup
import app.forkbook.core.model.FoodGroup
import app.forkbook.core.model.TasteKind
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteSubject
import app.forkbook.core.model.TypeGroup
import app.forkbook.ui.plan.Muted
import app.forkbook.ui.plan.PartTitle
import app.forkbook.ui.plan.PlanSheetFrame
import app.forkbook.ui.plan.SheetColumn
import app.forkbook.ui.plan.TasteQuestion
import app.forkbook.ui.plan.tasteName
import app.forkbook.ui.settings.SettingsScaffold
import kotlinx.coroutines.launch

/** What "Your taste" can ask for. */
data class TasteActions(
    val onSet: (TasteRule) -> Unit = {},
    val onRemove: (TasteRule) -> Unit = {},
    val onAnswer: (TasteRule, Boolean) -> Unit = { _, _ -> },
    val onForget: () -> Unit = {},
)

@Composable
fun TasteRoute(onBack: () -> Unit, viewModel: TasteViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        viewModel.event.collect { event ->
            snackbar.currentSnackbarData?.dismiss()
            launch {
                val message = event.message(resources, resources.configuration.locales[0])
                val result = snackbar.showSnackbar(message, actionLabel = resources.getString(R.string.action_undo), duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) event.takeBack?.invoke()
            }
        }
    }
    if (!state.loaded) return
    TasteScreen(
        state,
        TasteActions(
            onSet = { viewModel.set(it) },
            onRemove = { viewModel.remove(it) },
            onAnswer = { rule, yes -> viewModel.answer(rule, yes) },
            onForget = { viewModel.forget() },
        ),
        onBack,
        snackbar,
    )
}

/** Settings › Meal planning › Your taste (PLAN-16, PLAN-19): what's left out, what's liked, and what Forkbook noticed. */
@Composable
fun TasteScreen(state: TasteUiState, actions: TasteActions, onBack: () -> Unit, snackbar: SnackbarHostState? = null) {
    var adding by rememberSaveable { mutableStateOf<TasteKind?>(null) }
    SettingsScaffold(title = stringResource(R.string.taste_title), onBack = onBack, snackbarHostState = snackbar) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.questions.forEach { rule -> TasteQuestion(rule, onAnswer = { actions.onAnswer(rule, it) }) }
            Part(R.string.taste_never, R.string.taste_never_body)
            Never(state, actions) { adding = TasteKind.NEVER }
            Muted(stringResource(R.string.check_labels_allergen))
            Part(R.string.taste_dislike, R.string.taste_dislike_body)
            Chips(TasteKind.DISLIKE, state.own(TasteKind.DISLIKE), actions.onRemove) { adding = TasteKind.DISLIKE }
            Part(R.string.taste_like, R.string.taste_like_body)
            Chips(TasteKind.LIKE, state.own(TasteKind.LIKE), actions.onRemove) { adding = TasteKind.LIKE }
            Part(R.string.taste_noticed, R.string.taste_noticed_body)
            state.noticed.forEach { NoticedRow(it) { actions.onRemove(it) } }
            TextButton(onClick = actions.onForget, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.taste_forget)) }
        }
    }
    adding?.let { kind -> PlanSheetFrame({ adding = null }) { TasteAddContent(kind, state, actions) } }
}

@Composable
private fun Part(title: Int, body: Int) {
    PartTitle(stringResource(title), Modifier.padding(top = 16.dp))
    Muted(stringResource(body))
}

/** The nine major allergens one tap away, then what was typed. An allergy and a dislike look the same here: Forkbook doesn't ask which. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Never(state: TasteUiState, actions: TasteActions, onAdd: () -> Unit) {
    val rules = state.own(TasteKind.NEVER)
    val picks = FoodGroup.ALLERGENS.map { TasteRule(TasteKind.NEVER, TasteSubject.FOOD, TasteRule.groupValue(it)) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        picks.forEach { pick -> PickChip(pick, rules.any { it.id == pick.id }, actions) }
    }
    Chips(TasteKind.NEVER, rules.filter { rule -> picks.none { it.id == rule.id } }, actions.onRemove, onAdd)
}

/** On or off with a tap. */
@Composable
private fun PickChip(rule: TasteRule, selected: Boolean, actions: TasteActions) {
    FilterChip(selected = selected, onClick = { if (selected) actions.onRemove(rule) else actions.onSet(rule) }, label = { Text(tasteName(rule)) })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(kind: TasteKind, rules: List<TasteRule>, onRemove: (TasteRule) -> Unit, onAdd: () -> Unit) {
    if (rules.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            rules.forEach { rule ->
                val name = tasteName(rule)
                val remove = stringResource(R.string.taste_remove, name)
                InputChip(
                    selected = false,
                    onClick = { onRemove(rule) },
                    label = { Text(name) },
                    trailingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null) },
                    modifier = Modifier.semantics { contentDescription = remove },
                )
            }
        }
    }
    val add = stringResource(R.string.taste_add_to, stringResource(titleOf(kind)))
    TextButton(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = add }) { Text(stringResource(R.string.taste_add)) }
}

/** Something the user said yes to, and how it came up. */
@Composable
private fun NoticedRow(rule: TasteRule, onRemove: () -> Unit) {
    val name = tasteName(rule)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Muted(stringResource(R.string.taste_dislike))
        }
        IconButton(onClick = onRemove) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.taste_remove, name)) }
    }
}

/** Foods by name and, for likes and dislikes, whole cuisines and types of recipe. Each tap is saved. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TasteAddContent(kind: TasteKind, state: TasteUiState, actions: TasteActions) {
    var text by rememberSaveable { mutableStateOf("") }
    val add = {
        if (text.isNotBlank()) actions.onSet(TasteRule(kind, TasteSubject.FOOD, text.trim()))
        text = ""
    }
    val rules = state.own(kind)
    SheetColumn(stringResource(titleOf(kind)), stringResource(R.string.taste_add_body)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_NAME) },
                label = { Text(stringResource(R.string.taste_food)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = add, enabled = text.isNotBlank()) { Text(stringResource(R.string.pantry_add)) }
        }
        val foods = rules.filter { it.subject == TasteSubject.FOOD }
        if (foods.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { foods.forEach { PickChip(it, true, actions) } }
        if (kind != TasteKind.NEVER) {
            Picks(R.string.taste_cuisines, kind, TasteSubject.CUISINE, CuisineGroup.entries.filter { it != CuisineGroup.OTHER }.map { it.name }, rules, actions)
            Picks(R.string.taste_types, kind, TasteSubject.TYPE, TypeGroup.entries.filter { it != TypeGroup.OTHER }.map { it.name }, rules, actions)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Picks(title: Int, kind: TasteKind, subject: TasteSubject, values: List<String>, rules: List<TasteRule>, actions: TasteActions) {
    PartTitle(stringResource(title), Modifier.padding(top = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { value ->
            val rule = TasteRule(kind, subject, value)
            PickChip(rule, rules.any { it.id == rule.id }, actions)
        }
    }
}

private fun titleOf(kind: TasteKind): Int = when (kind) {
    TasteKind.NEVER -> R.string.taste_never
    TasteKind.DISLIKE -> R.string.taste_dislike
    TasteKind.LIKE -> R.string.taste_like
}

private const val MAX_NAME = 60
