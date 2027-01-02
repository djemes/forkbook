package app.forkbook.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.forkbook.R
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.Rating
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.Step
import app.forkbook.ui.common.ScreenEntrance
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.MatchPickerSheet
import app.forkbook.ui.nutrition.NutritionBasis
import app.forkbook.ui.nutrition.NutritionPanel
import app.forkbook.ui.nutrition.NutritionView
import app.forkbook.ui.nutrition.PickerActions
import app.forkbook.ui.plan.FoodCheckCard
import app.forkbook.ui.recipe.CoverImage
import app.forkbook.ui.recipe.OriginBadge
import app.forkbook.ui.recipe.PersonalMarker
import app.forkbook.ui.recipe.RatingChips
import app.forkbook.ui.recipe.cookbookSource
import app.forkbook.ui.video.RecipeHero
import app.forkbook.ui.video.VideoSession
import app.forkbook.ui.video.VideoUi

data class DetailActions(
    val onBack: (() -> Unit)? = null,
    val onEdit: () -> Unit = {},
    val onStartCooking: () -> Unit = {},
    val onToggleFavorite: () -> Unit = {},
    /** "Pin to top" / "Unpin" (LIB-13), beside the star. */
    val onTogglePin: () -> Unit = {},
    val onDuplicate: () -> Unit = {},
    /** "Add to plan": a day and a meal for this recipe (PLAN-4). */
    val onAddToPlan: () -> Unit = {},
    /** "Change group" saved (LIB-12). */
    val onChangeGroup: (GroupCorrection) -> Unit = {},
    /** Share, in the top bar: a PDF or a Forkbook file (IMP-14, IMP-15). */
    val onShare: () -> Unit = {},
    /** "Adapt…": the Adapt sheet (DSC-5). */
    val onAdapt: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** "Your rating" (LIB-9); null takes it back. */
    val onRate: (Rating?) -> Unit = {},
    /** Another version of the recipe (LIB-17). */
    val onOpenVersion: (String) -> Unit = {},
    /** "Make a lighter version": Adapt with Lighter picked. */
    val onLighter: () -> Unit = {},
    /** "Let AI match the rest" (NUT-9). */
    val onAiMatch: () -> Unit = {},
    val onBasis: (NutritionBasis) -> Unit = {},
    /** The servings slider moved (Phase 4.6). */
    val onServings: (Double) -> Unit = {},
    val onSaveDefaultServings: () -> Unit = {},
    /** "Add to shopping list": the sheet with this recipe's lines (SHOP-1). */
    val onAddToShopping: () -> Unit = {},
    /** Opens the match picker for one ingredient (NUT-3). */
    val onChooseFood: (String) -> Unit = {},
    /** The heading hint's two answers (Phase 8.8). */
    val onMakeGroup: () -> Unit = {},
    val onKeepHeading: () -> Unit = {},
    /** Asked when the video's Play is tapped (Phase 8.15). */
    val isOnline: () -> Boolean = { true },
    /** Where the video is, kept by the page's view model (Phase 8.15). Null: kept with the screen. */
    val videoSession: ((VideoUi) -> VideoSession)? = null,
    val picker: PickerActions = PickerActions(),
)

/**
 * One recipe (LIB-1). On wide panes, ingredients and steps sit side by side (NAV-3); otherwise they stack.
 * [DetailActions.onBack] is null when the list is shown next to it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeDetailScreen(state: DetailUiState, actions: DetailActions, snackbar: SnackbarHostState = remember { SnackbarHostState() }) {
    val recipe = state.recipe
    var menu by remember { mutableStateOf(false) }
    var changeGroup by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    actions.onBack?.let { back ->
                        IconButton(onClick = back) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.action_back))
                        }
                    }
                },
                actions = {
                    if (recipe != null) {
                        val pinned = recipe.pinOrder != null
                        IconButton(onClick = actions.onTogglePin) {
                            Icon(
                                painterResource(if (pinned) R.drawable.ic_push_pin else R.drawable.ic_push_pin_outline),
                                contentDescription = stringResource(if (pinned) R.string.recipe_pin_remove else R.string.recipe_pin_add),
                                tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = actions.onToggleFavorite) {
                            Icon(
                                painterResource(if (recipe.isFavorite) R.drawable.ic_star else R.drawable.ic_star_outline),
                                contentDescription = stringResource(if (recipe.isFavorite) R.string.recipe_favorite_remove else R.string.recipe_favorite_add),
                                tint = if (recipe.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        // Share sits in the bar (owner, 8.14), not in ⋮: the bar has no title, so nothing it could crowd.
                        IconButton(onClick = actions.onShare) {
                            Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.share_recipe))
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.action_more))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.recipe_edit)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        actions.onEdit()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.plan_add_recipe)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ic_today), contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        actions.onAddToPlan()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.recipe_adapt)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ic_auto_awesome), contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        actions.onAdapt()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.recipe_duplicate)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        actions.onDuplicate()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.recipe_change_group)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ic_category), contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        changeGroup = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.recipe_delete), color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menu = false
                                        actions.onDelete()
                                    },
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                recipe != null -> ScreenEntrance { RecipeContent(recipe, state, actions, snackbar) }
                state.loaded -> Text(
                    stringResource(R.string.recipe_not_found),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }
        }
    }
    state.picker?.let { MatchPickerSheet(it, actions.picker) }
    if (changeGroup && recipe != null) {
        ChangeGroupDialog(
            recipe,
            onDismiss = { changeGroup = false },
            onSave = {
                changeGroup = false
                actions.onChangeGroup(it)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeContent(recipe: Recipe, state: DetailUiState, actions: DetailActions, snackbar: SnackbarHostState) {
    val nutrition = state.nutrition
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoColumns = maxWidth >= TWO_COLUMN_WIDTH
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .widthIn(max = MAX_CONTENT_WIDTH)
                .align(Alignment.TopCenter),
        ) {
            // The photo, which is also the recipe's video when it has one (Phase 8.15).
            RecipeHero(
                recipe.coverImagePath,
                state.video,
                wide = twoColumns,
                isOnline = actions.isOnline,
                snackbar = snackbar,
                session = state.video?.let { actions.videoSession?.invoke(it) },
            )
            Header(recipe, state.parentTitle, nutrition)
            state.checked?.let { FoodCheckCard(it) }
            if (recipe.steps.isNotEmpty()) {
                Button(onClick = actions.onStartCooking, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(R.string.cooking_start))
                }
            }
            val panel: @Composable () -> Unit = {
                nutrition?.let { NutritionPanel(it, state.basis, actions.onBasis, actions.onChooseFood, aiMatch = state.aiMatch, onAiMatch = actions.onAiMatch) }
            }
            if (twoColumns) {
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Column(Modifier.weight(2f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Ingredients(state, actions)
                        panel()
                    }
                    Column(Modifier.weight(3f)) { Steps(recipe.steps) }
                }
            } else {
                Ingredients(state, actions)
                Steps(recipe.steps)
                panel()
            }
            recipe.notes?.let { notes ->
                SectionTitle(stringResource(R.string.recipe_notes))
                Text(notes, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionTitle(stringResource(R.string.rating_title))
                RatingChips(recipe.rating, actions.onRate)
            }
            Versions(recipe, state.versions, actions.onOpenVersion, actions.onLighter)
            Source(recipe)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(recipe: Recipe, parentTitle: String?, nutrition: NutritionView?) {
    val locale = LocalConfiguration.current.locales[0]
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            recipe.title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OriginBadge(recipe.origin, recipe.source.platform, parentTitle = parentTitle, modifier = Modifier.align(Alignment.CenterVertically))
            if (recipe.personalOnly) PersonalMarker(Modifier.align(Alignment.CenterVertically))
        }
        recipe.description?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            recipe.totalMin?.let { total ->
                val parts = buildList {
                    recipe.prepMin?.let { add(stringResource(R.string.recipe_time_prep, Formats.duration(it, locale))) }
                    recipe.cookMin?.let { add(stringResource(R.string.recipe_time_cook, Formats.duration(it, locale))) }
                }
                Fact(R.drawable.ic_schedule, Formats.duration(total, locale), parts.joinToString(stringResource(R.string.list_separator)))
            }
            // The recipe's own number, not the slider's: this is what the recipe says it makes.
            val servings = pluralStringResource(R.plurals.recipe_servings, Formats.pluralCount(recipe.servings), Formats.number(recipe.servings, locale))
            val estimate = stringResource(R.string.servings_estimate).takeIf { recipe.servingsEstimated }
            val separator = stringResource(R.string.list_separator)
            val yieldText = recipe.yieldText
            if (yieldText != null) {
                Fact(R.drawable.ic_restaurant, yieldText, listOfNotNull(servings, estimate).joinToString(separator))
            } else {
                Fact(R.drawable.ic_restaurant, servings, estimate)
            }
            recipe.cuisine?.let { Fact(null, it, null) }
        }
        nutrition?.let { NutritionSummary(it) }
        if (recipe.tags.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                recipe.tags.forEach { tag -> TagLabel(tag.name) }
            }
        }
    }
}

@Composable
private fun Fact(icon: Int?, main: String, secondary: String?) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        icon?.let {
            Icon(painterResource(it), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp).size(18.dp))
        }
        Column {
            Text(main, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            if (!secondary.isNullOrEmpty()) {
                Text(secondary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A tag, shown as a quiet outlined label. Not a button: tags are for filtering in the Library. */
@Composable
private fun TagLabel(name: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.background,
    ) {
        Text(
            name,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun Steps(steps: List<Step>) {
    val locale = LocalConfiguration.current.locales[0]
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(stringResource(R.string.recipe_steps))
        if (steps.isEmpty()) Placeholder(stringResource(R.string.recipe_no_steps))
        var section: String? = null
        steps.forEachIndexed { index, step ->
            if (step.sectionLabel != section) {
                section = step.sectionLabel
                section?.let { GroupTitle(it) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    Formats.number((index + 1).toDouble(), locale),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.widthIn(min = 24.dp),
                )
                Text(step.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun Source(recipe: Recipe) {
    val s = recipe.source
    val uri = LocalUriHandler.current
    val lines = listOfNotNull(
        s.cookbookTitle?.let { cookbookSource(it, s.cookbookPage) },
        s.name,
        s.author?.let { stringResource(R.string.recipe_source_author, it) },
    )
    if (lines.isEmpty() && s.url == null) return
    HorizontalDivider()
    SectionTitle(stringResource(R.string.recipe_source))
    lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    // Through LinkOpener: a Custom Tab, like every outside link (IMP-11).
    s.url?.let { url ->
        TextButton(onClick = { uri.openUri(url) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(url, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
    )
}

@Composable
internal fun GroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(top = 4.dp).semantics { heading() },
    )
}

@Composable
internal fun Placeholder(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val TWO_COLUMN_WIDTH = 600.dp
private val MAX_CONTENT_WIDTH = 1040.dp
