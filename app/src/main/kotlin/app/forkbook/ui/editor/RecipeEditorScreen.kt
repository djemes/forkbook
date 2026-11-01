package app.forkbook.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.domain.EditorRow
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.NutritionPerServingCard
import app.forkbook.ui.recipe.CoverImage
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

data class EditorActions(
    val onEdit: ((EditorForm) -> EditorForm) -> Unit = {},
    val onSave: () -> Unit = {},
    val onClose: () -> Unit = {},
    /** A new random ID for a row the user adds. */
    val newId: () -> String = { "" },
    val onPickPhoto: () -> Unit = {},
    val onTakePhoto: () -> Unit = {},
    val onRemovePhoto: () -> Unit = {},
)

/** Create or edit a recipe (LIB-2): one scrolling form, ingredients and steps reorderable by drag. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeEditorScreen(
    state: EditorUiState,
    actions: EditorActions,
    snackbar: SnackbarHostState,
    askDiscard: Boolean = false,
    onDismissDiscard: () -> Unit = {},
    onConfirmDiscard: () -> Unit = {},
) {
    val locale = LocalConfiguration.current.locales[0]
    val form = state.form
    val errors = if (state.showErrors) form.errors(locale) else emptySet()
    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to -> actions.onEdit { it.move(from.key as String, to.key as String) } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.isNew) R.string.editor_title_new else R.string.editor_title_edit)) },
                navigationIcon = {
                    IconButton(onClick = actions.onClose) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.editor_close))
                    }
                },
                actions = {
                    TextButton(onClick = actions.onSave, enabled = state.loaded && !state.saving) { Text(stringResource(R.string.editor_save)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (!state.loaded) return@Scaffold
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxSize().imePadding(),
            ) {
                item(key = "basics") { Basics(form, errors, state.importingCover, actions) }

                item(key = "ingredients-title") { SectionTitle(stringResource(R.string.recipe_ingredients)) }
                rows(form.ingredients, reorder, isStep = false, actions = actions)
                item(key = "ingredients-add") {
                    AddButtons(
                        R.string.editor_add_ingredient,
                        { actions.onEdit { it.addIngredient(actions.newId()) } },
                        R.string.editor_add_group,
                        { actions.onEdit { it.addIngredientGroup(actions.newId()) } },
                    )
                }

                state.nutrition?.let { result -> item(key = "nutrition") { NutritionPerServingCard(result) } }
                item(key = "cooked-weight") {
                    NumberField(
                        form.cookedWeight,
                        { v -> actions.onEdit { it.copy(cookedWeight = v) } },
                        stringResource(R.string.editor_field_cooked_weight),
                        FormError.COOKED_WEIGHT_INVALID in errors,
                        stringResource(R.string.editor_error_cooked_weight),
                        KeyboardType.Decimal,
                        Modifier.fillMaxWidth(),
                        hint = stringResource(R.string.editor_field_cooked_weight_hint),
                    )
                }

                item(key = "steps-title") { SectionTitle(stringResource(R.string.recipe_steps)) }
                rows(form.steps, reorder, isStep = true, actions = actions)
                item(key = "steps-add") {
                    AddButtons(
                        R.string.editor_add_step,
                        { actions.onEdit { it.addStep(actions.newId()) } },
                        R.string.editor_add_section,
                        { actions.onEdit { it.addStepSection(actions.newId()) } },
                    )
                }

                item(key = "notes") {
                    OutlinedTextField(
                        value = form.notes,
                        onValueChange = { v -> actions.onEdit { it.copy(notes = v) } },
                        label = { Text(stringResource(R.string.recipe_notes)) },
                        minLines = 3,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = onDismissDiscard,
            title = { Text(stringResource(R.string.editor_discard_title)) },
            text = { Text(stringResource(R.string.editor_discard_body)) },
            confirmButton = { TextButton(onClick = onConfirmDiscard) { Text(stringResource(R.string.editor_discard_confirm)) } },
            dismissButton = { TextButton(onClick = onDismissDiscard) { Text(stringResource(R.string.editor_keep_editing)) } },
        )
    }
}

@Composable
private fun Basics(form: EditorForm, errors: Set<FormError>, importingCover: Boolean, actions: EditorActions) {
    val locale = LocalConfiguration.current.locales[0]
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = form.title,
            onValueChange = { v -> actions.onEdit { it.copy(title = v) } },
            label = { Text(stringResource(R.string.editor_field_title)) },
            isError = FormError.TITLE_MISSING in errors,
            supportingText = if (FormError.TITLE_MISSING in errors) ({ Text(stringResource(R.string.editor_error_title)) }) else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.description,
            onValueChange = { v -> actions.onEdit { it.copy(description = v) } },
            label = { Text(stringResource(R.string.editor_field_description)) },
            minLines = 2,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )

        Cover(form.coverPath, importingCover, actions)

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField(
                form.servings,
                { v -> actions.onEdit { it.copy(servings = v) } },
                stringResource(R.string.editor_field_servings),
                FormError.SERVINGS_INVALID in errors,
                stringResource(R.string.editor_error_servings),
                KeyboardType.Decimal,
                Modifier.weight(1f),
                placeholder = Formats.number(EditorForm.DEFAULT_SERVINGS, locale),
            )
            OutlinedTextField(
                value = form.yieldText,
                onValueChange = { v -> actions.onEdit { it.copy(yieldText = v) } },
                label = { Text(stringResource(R.string.editor_field_yield)) },
                placeholder = { Text(stringResource(R.string.editor_field_yield_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }

        // A Row, not a FlowRow: text fields have a 280 dp minimum width that only a weight overrides.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val minutesError = stringResource(R.string.editor_error_minutes)
            NumberField(
                form.prep,
                { v -> actions.onEdit { it.copy(prep = v) } },
                stringResource(R.string.editor_field_prep),
                FormError.PREP_INVALID in errors,
                minutesError,
                KeyboardType.Number,
                Modifier.weight(1f),
            )
            NumberField(
                form.cook,
                { v -> actions.onEdit { it.copy(cook = v) } },
                stringResource(R.string.editor_field_cook),
                FormError.COOK_INVALID in errors,
                minutesError,
                KeyboardType.Number,
                Modifier.weight(1f),
            )
            NumberField(
                form.total,
                { v -> actions.onEdit { it.copy(total = v) } },
                stringResource(R.string.editor_field_total),
                FormError.TOTAL_INVALID in errors,
                minutesError,
                KeyboardType.Number,
                Modifier.weight(1f),
                hint = form.computedTotal()?.takeIf { form.total.isBlank() }?.let {
                    stringResource(R.string.editor_total_auto, Formats.duration(it, locale))
                },
            )
        }
        Text(
            stringResource(R.string.editor_minutes_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = form.cuisine,
            onValueChange = { v -> actions.onEdit { it.copy(cuisine = v) } },
            label = { Text(stringResource(R.string.editor_field_cuisine)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = form.tags,
            onValueChange = { v -> actions.onEdit { it.copy(tags = v) } },
            label = { Text(stringResource(R.string.editor_field_tags)) },
            supportingText = { Text(stringResource(R.string.editor_field_tags_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Cover(path: String?, importing: Boolean, actions: EditorActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (path != null) CoverImage(path, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = actions.onPickPhoto, enabled = !importing) {
                Icon(painterResource(R.drawable.ic_image), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.editor_photo_pick), modifier = Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = actions.onTakePhoto, enabled = !importing) {
                Icon(painterResource(R.drawable.ic_photo_camera), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.editor_photo_take), modifier = Modifier.padding(start = 8.dp))
            }
            if (path != null) {
                IconButton(onClick = actions.onRemovePhoto, enabled = !importing) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.editor_photo_remove))
                }
            }
        }
    }
}

@Composable
private fun NumberField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    isError: Boolean,
    error: String,
    keyboard: KeyboardType,
    modifier: Modifier,
    placeholder: String? = null,
    hint: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, maxLines = 1) },
        placeholder = placeholder?.let { { Text(it) } },
        isError = isError,
        supportingText = when {
            isError -> ({ Text(error) })
            hint != null -> ({ Text(hint) })
            else -> null
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Next),
        modifier = modifier,
    )
}

/** Ingredient or step rows. Headers (groups, sections) are rows too, so they reorder with the rest. */
private fun <T> LazyListScope.rows(
    rows: List<EditorRow<T>>,
    reorder: ReorderableLazyListState,
    isStep: Boolean,
    actions: EditorActions,
) {
    var number = 0
    val numbers = rows.map { if (it is EditorRow.Item) ++number else 0 }
    items(rows.size, key = { rows[it].key }) { index ->
        val row = rows[index]
        ReorderableItem(reorder, key = row.key) {
            EditorRowField(row, numbers[index], isStep, actions, Modifier.draggableHandle())
        }
    }
}

@Composable
private fun <T> EditorRowField(row: EditorRow<T>, number: Int, isStep: Boolean, actions: EditorActions, handle: Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    val moveUp = stringResource(R.string.editor_move_up)
    val moveDown = stringResource(R.string.editor_move_down)
    val header = row is EditorRow.Header
    val text = when (row) {
        is EditorRow.Header -> row.label
        is EditorRow.Item -> when (val v = row.value) {
            is IngredientDraft -> v.text
            is StepDraft -> v.text
            else -> ""
        }
    }
    val label = when {
        header && isStep -> stringResource(R.string.editor_section_name)
        header -> stringResource(R.string.editor_group_name)
        isStep -> stringResource(R.string.editor_step_number, Formats.number(number.toDouble(), locale))
        else -> stringResource(R.string.editor_ingredient)
    }
    Surface(color = MaterialTheme.colorScheme.background) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.semantics {
                customActions = listOf(
                    CustomAccessibilityAction(moveUp) {
                        actions.onEdit { it.moveBy(row.key, -1) }
                        true
                    },
                    CustomAccessibilityAction(moveDown) {
                        actions.onEdit { it.moveBy(row.key, 1) }
                        true
                    },
                )
            },
        ) {
            Icon(
                painterResource(R.drawable.ic_drag_handle),
                contentDescription = stringResource(R.string.editor_reorder),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = handle.padding(12.dp),
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text -> actions.onEdit { it.setRowText(row.key, text) } },
                label = { Text(label) },
                singleLine = header,
                textStyle = if (header) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { actions.onEdit { it.removeRow(row.key) } }) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.editor_remove_row))
            }
        }
    }
}

@Composable
private fun AddButtons(main: Int, onMain: () -> Unit, group: Int, onGroup: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onMain) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(main), modifier = Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = onGroup) { Text(stringResource(group)) }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 12.dp).semantics { heading() },
    )
}

private val MAX_FORM_WIDTH = 720.dp
