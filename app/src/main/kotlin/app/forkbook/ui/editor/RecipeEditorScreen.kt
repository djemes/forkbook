package app.forkbook.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.PdfPictureRef
import app.forkbook.core.domain.EditorRow
import app.forkbook.ui.common.DiscardChangesDialog
import app.forkbook.ui.format.Formats
import app.forkbook.ui.imports.ImportActions
import app.forkbook.ui.imports.ImportAiState
import app.forkbook.ui.imports.ImportCard
import app.forkbook.ui.nutrition.NutritionPerServingCard
import app.forkbook.ui.recipe.CoverImage
import app.forkbook.ui.video.VideoUi
import app.forkbook.ui.settings.MAX_FORM_WIDTH
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

data class EditorActions(
    val onEdit: ((EditorForm) -> EditorForm) -> Unit = {},
    val onSave: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** A new random ID for a row the user adds. */
    val newId: () -> String = { "" },
    val onPickPhoto: () -> Unit = {},
    val onTakePhoto: () -> Unit = {},
    val onRemovePhoto: () -> Unit = {},
    /** Review of a recipe whose picture is in a PDF (Phase 8.11): its pictures, to choose one. */
    val onPdfPicture: (PdfPictureRef) -> Unit = {},
    val onSaveDraft: () -> Unit = {},
    val onDiscardImport: () -> Unit = {},
    val onOpenDuplicate: (String) -> Unit = {},
    val onImportAnyway: () -> Unit = {},
    /** "Correct it", with the user's words. */
    val onCorrect: (String) -> Unit = {},
    /** "Find video": the source page read again for this recipe's video (owner, 2026-11-10). */
    val onFindVideo: () -> Unit = {},
    /** "Make 5 servings" and "Make it fit" for a written recipe (DSC-4). */
    val onMakeServings: (Int) -> Unit = {},
    val onFit: () -> Unit = {},
    /** The status card's actions while a correction runs. */
    val correction: ImportActions = ImportActions(),
)

/**
 * Create or edit a recipe (LIB-2), Forkcast's editor layout: back arrow, ⋮ for Delete, and a full-width Save at the
 * bottom with a line saying what's missing. One scrolling form; ingredients and steps reorderable by drag.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeEditorScreen(
    state: EditorUiState,
    actions: EditorActions,
    snackbar: SnackbarHostState,
    askDiscard: Boolean = false,
    onDismissDiscard: () -> Unit = {},
    onConfirmDiscard: () -> Unit = {},
    ai: ImportAiState = ImportAiState(),
) {
    val locale = LocalConfiguration.current.locales[0]
    val form = state.form
    val errors = if (state.showErrors) form.errors(locale) else emptySet()
    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to -> actions.onEdit { it.move(from.key as String, to.key as String) } }
    var menu by remember { mutableStateOf(false) }
    // The ingredient row whose Details are open, and Paste ingredients (Phase 8.17b).
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    var pasting by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    val title = when {
                        state.review != null -> R.string.review_title
                        state.isNew -> R.string.editor_title_new
                        else -> R.string.editor_title_edit
                    }
                    Text(stringResource(title))
                },
                navigationIcon = {
                    IconButton(onClick = actions.onClose) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (state.loaded && (!state.isNew || state.review != null)) {
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.action_more))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (state.review != null) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.review_save_draft)) },
                                        onClick = {
                                            menu = false
                                            actions.onSaveDraft()
                                        },
                                    )
                                }
                                val removal = if (state.review != null) R.string.review_discard else R.string.recipe_delete
                                DropdownMenuItem(
                                    text = { Text(stringResource(removal), color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menu = false
                                        if (state.review != null) actions.onDiscardImport() else actions.onDelete()
                                    },
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = { SaveBar(state, actions.onSave) },
    ) { padding ->
        if (!state.loaded) return@Scaffold
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxSize(),
            ) {
                state.review?.let { review ->
                    if (review.photos.isNotEmpty()) item(key = "photos") { PagePhotos(review.photos) }
                    item(key = "review") {
                        // Hidden while "Make it fit" runs: what it would fix is on its way.
                        val check = state.aimCheck.takeIf { state.correcting == null }
                        ReviewNotes(
                            // A picture added here answers "add one" / "choose one".
                            if (form.coverPath == null) review else review.copy(gaps = review.gaps - PICTURE_GAPS),
                            actions.onOpenDuplicate,
                            actions.onImportAnyway,
                            AimActions(check, actions.onMakeServings, actions.onFit),
                            after = state.nutrition?.perServing,
                        )
                    }
                }
                // While "Correct it" runs, its status takes the form's place, as on Forkcast's review.
                state.correcting?.let { job ->
                    item(key = "correcting") { ImportCard(job, actions.correction, ai, discardable = false) }
                    return@LazyColumn
                }
                val aiRows = state.review?.aiRows.orEmpty()
                item(key = "basics") {
                    val video = VideoBits(state.video, state.showErrors, state.findingVideo, state.sourceUrl != null)
                    Basics(form, errors, CoverSource(state.importingCover, state.review?.pdf), actions, video)
                }

                item(key = "ingredients-title") { SectionTitle(stringResource(R.string.recipe_ingredients)) }
                val lineMarks = LineMarks(state.lineMatches, aiRows, if (state.showErrors) form.partsErrors() else emptySet())
                rows(form.ingredients, reorder, isStep = false, actions = actions, marks = lineMarks, onDetails = { details = it })
                item(key = "ingredients-add") {
                    AddButtons(
                        R.string.editor_add_ingredient,
                        { actions.onEdit { it.addIngredient(actions.newId()) } },
                        R.string.editor_add_group,
                        { actions.onEdit { it.addIngredientGroup(actions.newId()) } },
                        onPaste = { pasting = true },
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
                rows(form.steps, reorder, isStep = true, actions = actions, marks = LineMarks(aiRows = aiRows))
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
                if (state.review?.draft?.aiService != null) item(key = "correct") { CorrectField(actions.onCorrect) }
            }
        }
    }

    if (askDiscard) DiscardChangesDialog(onDiscard = onConfirmDiscard, onKeepEditing = onDismissDiscard)
    details?.let { key ->
        val parts = form.partsOf(key, locale)
        val draft = (form.ingredients.firstOrNull { it.key == key } as? EditorRow.Item)?.value
        if (parts == null || draft == null) {
            // The row went (removed, or a correction replaced the form).
            LaunchedEffect(key) { details = null }
        } else {
            PartsSheet(
                draft.text,
                parts,
                byHand = draft.parts != null,
                PartsActions(
                    onLine = { text -> actions.onEdit { it.setRowText(key, text) } },
                    onChange = { changed -> actions.onEdit { it.setParts(key, changed) } },
                    onUndo = { actions.onEdit { it.setParts(key, null) } },
                    onDone = { details = null },
                ),
            )
        }
    }
    if (pasting) {
        PasteSheet(
            onAdd = { lines ->
                pasting = false
                actions.onEdit { it.addPasted(lines, actions.newId) }
            },
            onDismiss = { pasting = false },
        )
    }
}

/** What's said under an editor line: the AI wrote it, the food it matched (review), or its Details need a look. */
private data class LineMarks(
    val matches: Map<String, LineMatch?> = emptyMap(),
    val aiRows: Map<String, String> = emptyMap(),
    val partsErrors: Set<String> = emptySet(),
)

/** Above the keyboard, and it pushes the form up with it: the Scaffold's padding includes this bar's height. */
@Composable
private fun SaveBar(state: EditorUiState, onSave: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp),
    ) {
        if (state.loaded && state.form.title.isBlank()) {
            Text(
                stringResource(R.string.editor_need_title),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            )
        }
        Button(onClick = onSave, enabled = state.canSave, modifier = Modifier.widthIn(max = MAX_FORM_WIDTH).fillMaxWidth().heightIn(min = 56.dp)) {
            Text(stringResource(R.string.editor_save))
        }
    }
}

@Composable
private fun Basics(form: EditorForm, errors: Set<FormError>, cover: CoverSource, actions: EditorActions, video: VideoBits) {
    val locale = LocalConfiguration.current.locales[0]
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = form.title,
            onValueChange = { v -> actions.onEdit { it.copy(title = v) } },
            label = { Text(stringResource(R.string.editor_field_title)) },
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

        Cover(form.coverPath, cover, actions)
        VideoField(
            form.video,
            video.ui,
            video.showErrors,
            onChange = { v -> actions.onEdit { it.copy(video = v) } },
            finding = video.finding,
            onFind = actions.onFindVideo.takeIf { video.hasSource },
        )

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

/** What the Video link field shows: its preview, its errors, and Find video for a recipe with a source page. */
private data class VideoBits(val ui: VideoUi?, val showErrors: Boolean, val finding: Boolean, val hasSource: Boolean)

/** Where the cover can come from besides the phone: [pdf], in review of a recipe whose picture is in a PDF. */
private data class CoverSource(val importing: Boolean, val pdf: PdfPictureRef?)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Cover(path: String?, source: CoverSource, actions: EditorActions) {
    val importing = source.importing
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (path != null) CoverImage(path, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        // Wraps at a large font size or with From the PDF beside the phone's two.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            source.pdf?.let { pdf ->
                OutlinedButton(onClick = { actions.onPdfPicture(pdf) }, enabled = !importing) {
                    Icon(painterResource(R.drawable.ic_picture_as_pdf), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.editor_photo_pdf), modifier = Modifier.padding(start = 8.dp))
                }
            }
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
    marks: LineMarks = LineMarks(),
    onDetails: ((String) -> Unit)? = null,
) {
    var number = 0
    val numbers = rows.map { if (it is EditorRow.Item) ++number else 0 }
    items(rows.size, key = { rows[it].key }) { index ->
        val row = rows[index]
        ReorderableItem(reorder, key = row.key) {
            val value = (row as? EditorRow.Item)?.value
            val ingredient = (value as? IngredientDraft)?.id
            val (id, text) = when (value) {
                is IngredientDraft -> value.id to value.text
                is StepDraft -> value.id to value.text
                else -> null to null
            }
            // An AI's line is marked while it reads as the AI wrote it (IMP-9).
            val byAi = id != null && marks.aiRows[id] == text
            val matched = ingredient != null && marks.matches.containsKey(ingredient)
            val partsError = row.key in marks.partsErrors
            val note: (@Composable () -> Unit)? = if (byAi || matched || partsError) {
                {
                    Column {
                        if (partsError) Text(stringResource(R.string.parts_error_row))
                        if (byAi) Text(stringResource(R.string.review_line_ai))
                        if (matched) MatchNote(marks.matches[ingredient])
                    }
                }
            } else {
                null
            }
            // Only an ingredient line has Details (Phase 8.17b).
            val details = onDetails?.takeIf { ingredient != null }?.let { open -> { open(row.key) } }
            EditorRowField(row, numbers[index], isStep, actions, Modifier.draggableHandle(), RowExtras(note, details, partsError))
        }
    }
}

/** Under and beside an editor line: its [note], the Details button, and whether its Details need a look. */
private data class RowExtras(val note: (@Composable () -> Unit)? = null, val onDetails: (() -> Unit)? = null, val isError: Boolean = false)

/**
 * "Correct it" (Forkcast's field): what's wrong, in the user's words, sent with the form as it is. Send sits inside the
 * field, so it stays above the keyboard with the text.
 */
@Composable
private fun CorrectField(onSend: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(stringResource(R.string.review_correct)) },
        placeholder = { Text(stringResource(R.string.review_correct_hint)) },
        minLines = 2,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        trailingIcon = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = {
                    onSend(text)
                    text = ""
                },
            ) { Text(stringResource(R.string.review_send)) }
        },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

/** While reviewing an import: the food a line matched, or that it needs one (IMP-9). */
@Composable
private fun MatchNote(match: LineMatch?) {
    val locale = LocalConfiguration.current.locales[0]
    if (match == null) {
        Text(stringResource(R.string.ingredient_needs_food))
    } else {
        val grams = match.grams?.let { stringResource(R.string.unit_g, Formats.number(Math.round(it).toDouble(), locale)) }
        val weight = when {
            grams == null -> stringResource(R.string.ingredient_needs_amount)
            match.estimated -> stringResource(R.string.ingredient_weight_estimate, grams)
            else -> grams
        }
        Text(stringResource(R.string.ingredient_match, match.food, weight))
    }
}

@Composable
private fun <T> EditorRowField(row: EditorRow<T>, number: Int, isStep: Boolean, actions: EditorActions, handle: Modifier, extras: RowExtras = RowExtras()) {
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
                supportingText = extras.note,
                isError = extras.isError,
                // In the field, so the row keeps its width for the words (Phase 8.17b).
                trailingIcon = extras.onDetails?.let { open ->
                    {
                        IconButton(onClick = open) {
                            Icon(painterResource(R.drawable.ic_tune), contentDescription = stringResource(R.string.parts_open))
                        }
                    }
                },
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

/** Add a line, add a heading, and for ingredients Paste ingredients (Phase 8.17b). Wraps at a large font size. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddButtons(main: Int, onMain: () -> Unit, group: Int, onGroup: () -> Unit, onPaste: (() -> Unit)? = null) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onMain) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(main), modifier = Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = onGroup) { Text(stringResource(group)) }
        onPaste?.let {
            TextButton(onClick = it) {
                Icon(painterResource(R.drawable.ic_content_paste), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.paste_open), modifier = Modifier.padding(start = 8.dp))
            }
        }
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

private val PICTURE_GAPS = setOf(ReviewGap.PICTURE, ReviewGap.PDF_PICTURE)
