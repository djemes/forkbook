package app.forkbook.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.forkbook.R
import app.forkbook.core.domain.ask.AskParser
import app.forkbook.core.model.LibraryFilters
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryLayout
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.NutritionFilters
import app.forkbook.core.model.Tag
import app.forkbook.ui.ask.AskAiCard
import app.forkbook.ui.ask.AskAiOffer
import app.forkbook.ui.format.Formats
import app.forkbook.ui.recipe.originLabel
import app.forkbook.ui.theme.Motion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** What the Library list can ask for; the route turns these into ViewModel calls or navigation. */
data class LibraryActions(
    val onText: (String) -> Unit = {},
    val onFilters: (LibraryFilters) -> Unit = {},
    val onClear: () -> Unit = {},
    val onSort: (LibrarySort) -> Unit = {},
    /** "Group by" (LIB-12). */
    val onGrouping: (LibraryGrouping) -> Unit = {},
    val onToggleLayout: () -> Unit = {},
    val onOpen: (String) -> Unit = {},
    val onCreate: () -> Unit = {},
    val onImports: () -> Unit = {},
    val onShopping: () -> Unit = {},
    /** The week's meal plan (PLAN-3). */
    val onPlan: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onToggleSelected: (String) -> Unit = {},
    val onClearSelection: () -> Unit = {},
    val onFavoriteSelected: () -> Unit = {},
    /** "Pin to top" or "Unpin" for everything selected (LIB-13). */
    val onPinSelected: () -> Unit = {},
    /** Reorder and Done on the Pinned heading. */
    val onReorderPins: () -> Unit = {},
    /** A pinned recipe dragged over another one, by id. */
    val onMovePin: (String, String) -> Unit = { _, _ -> },
    /** TalkBack's Move up (-1) and Move down (1) for a pinned recipe. */
    val onMovePinBy: (String, Int) -> Unit = { _, _ -> },
    val onDeleteSelected: () -> Unit = {},
    /** "Add to shopping list" for everything selected (SHOP-1). */
    val onShopSelected: () -> Unit = {},
    /** "Share" for everything selected, as one file (IMP-14, IMP-15). */
    val onShareSelected: () -> Unit = {},
    val onDelete: (String) -> Unit = {},
    /** "Get ideas from AI" for what the Ask bar holds (DSC-3). */
    val onIdeas: (String) -> Unit = {},
    /** "Write it with AI" for what the Ask bar holds (DSC-4). */
    val onWrite: (String) -> Unit = {},
)

/** The Library, the one home (NAV-1): header, search, filters, sort, then the recipes as a list or grid (LIB-4, LIB-5, NAV-2). */
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    actions: LibraryActions,
    snackbar: SnackbarHostState,
    selectedId: String? = null,
    /** Rises by one when the Search shortcut arrives. */
    focusSearch: Int = 0,
    /** Cards above the recipes (missing keys, a backup due); null when there's nothing to say. */
    notices: (@Composable () -> Unit)? = null,
) {
    var showFilters by remember { mutableStateOf(false) }
    // The typed text lives here, as in Forkcast's search: the ViewModel's copy arrives a frame late, and fast typing
    // then lost or reordered letters. Every change of the text goes through here first.
    var text by rememberSaveable { mutableStateOf(state.query.text) }
    val setText: (String) -> Unit = {
        text = it
        actions.onText(it)
    }
    // After the process was recreated, the ViewModel starts empty while the field still holds its text.
    LaunchedEffect(Unit) { if (text != state.query.text) actions.onText(text) }
    val clear = {
        text = ""
        actions.onClear()
    }
    // A tap adds to a selection in progress; otherwise it opens the recipe.
    val rowActions = actions.copy(onOpen = if (state.isSelecting) actions.onToggleSelected else actions.onOpen)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            // Selection mode swaps the top bar with a quick cross-fade instead of a jump.
            AnimatedContent(
                targetState = state.isSelecting,
                transitionSpec = { fadeIn(Motion.enter(Motion.SHORT)) togetherWith fadeOut(Motion.exit()) },
                label = "topBar",
            ) { selecting ->
                if (selecting) SelectionBar(state, actions) else Header(actions)
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            AnimatedVisibility(
                visible = !state.isSelecting,
                enter = scaleIn(Motion.enter(), initialScale = 0.8f) + fadeIn(Motion.enter()),
                exit = scaleOut(Motion.exit(), targetScale = 0.8f) + fadeOut(Motion.exit()),
            ) {
                val label = stringResource(R.string.library_add)
                ExtendedFloatingActionButton(
                    onClick = actions.onCreate,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = { Text(label) },
                    // The button's own text doesn't reach TalkBack: it read only "Button".
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            SearchField(text, setText, focusSearch, Modifier.padding(horizontal = 16.dp))
            // A chip's × takes its part out of the text (the ranges are the text's while the chips show).
            val typed = remember(text, state.query.words) { AskParser.parse(text, state.query.words) }
            val ask = state.ask?.takeIf { it.request == typed }
            AskChips(ask, { setText(AskParser.remove(text, it)) }, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
            ControlsRow(state, actions, onShowFilters = { showFilters = true })
            // What the Library can't answer, the AI can (DSC-3, DSC-4): offered for any request, never while selecting.
            val request = text.trim()
            val offer = remember(request, actions) {
                request.takeIf { it.isNotEmpty() }?.let { AskAiOffer(it, onIdeas = { actions.onIdeas(it) }, onWrite = { actions.onWrite(it) }) }
            }?.takeIf { !state.isSelecting }
            // Only on the plain Library, as Forkcast's show only on Today: not over search results or a selection.
            val cards = notices?.takeIf { !state.isNarrowed && !state.isSelecting }
            // Pinned first, then the groups (LIB-12, LIB-13). While the Ask bar holds something, its answer is in
            // best-match order instead, with a small pin on pinned results.
            val searching = state.ask != null
            val sections = librarySections(state.split, state.groups, state.query.grouping, searching)
            when {
                !state.loaded -> Unit
                state.recipes.isEmpty() && state.isNarrowed -> Column {
                    offer?.let { AskAiCard(it, Modifier.padding(horizontal = 16.dp)) }
                    NoMatches(clear)
                }
                state.recipes.isEmpty() -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    cards?.let { Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) { it() } }
                    FirstLibraryCard(actions.onCreate, Modifier.padding(16.dp))
                }
                // Reordering is done in rows, whatever the layout: a handle per row, and Move up / Move down for TalkBack.
                state.layout == LibraryLayout.GRID && !state.reordering -> RecipeGrid(state.recipes, rowActions, state.selection, state.ask, offer, cards, sections)
                else -> RecipeList(state.recipes, rowActions, selectedId, state.selection, state.ask, offer, cards, sections, state.reordering)
            }
        }
    }

    if (showFilters) {
        LibraryFilterSheet(
            filters = state.query.filters,
            groups = state.groupChoices,
            tags = state.tags,
            onChange = actions.onFilters,
            onDismiss = { showFilters = false },
        )
    }
}

/** Everything else starts here, like Today's header in Forkcast: no bottom bar or rail at any size. */
@Composable
private fun Header(actions: LibraryActions) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
    ) {
        Text(
            stringResource(R.string.nav_library),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        IconButton(onClick = actions.onPlan) {
            Icon(painterResource(R.drawable.ic_today), contentDescription = stringResource(R.string.nav_plan))
        }
        IconButton(onClick = actions.onShopping) {
            Icon(painterResource(R.drawable.ic_shopping_cart), contentDescription = stringResource(R.string.nav_shopping))
        }
        IconButton(onClick = actions.onSettings) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.nav_settings))
        }
    }
}

/** Forkcast's selection bar: ×, the count, then what can be done to everything selected (LIB-10). */
@Composable
private fun SelectionBar(state: LibraryUiState, actions: LibraryActions) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        IconButton(onClick = actions.onClearSelection) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.action_clear_selection))
        }
        val count = state.selection.size
        Text(
            pluralStringResource(R.plurals.selected_count, count, count),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = actions.onFavoriteSelected) {
            val all = state.allSelectedFavorites
            Icon(
                painterResource(if (all) R.drawable.ic_star else R.drawable.ic_star_outline),
                stringResource(if (all) R.string.recipe_favorite_remove else R.string.recipe_favorite_add),
            )
        }
        IconButton(onClick = actions.onPinSelected) {
            val all = state.allSelectedPinned
            Icon(
                painterResource(if (all) R.drawable.ic_push_pin else R.drawable.ic_push_pin_outline),
                stringResource(if (all) R.string.recipe_pin_remove else R.string.recipe_pin_add),
            )
        }
        IconButton(onClick = actions.onShopSelected) {
            Icon(painterResource(R.drawable.ic_add_shopping_cart), stringResource(R.string.shopping_add_to_list))
        }
        IconButton(onClick = actions.onShareSelected) {
            Icon(painterResource(R.drawable.ic_share), stringResource(R.string.share_selected))
        }
        IconButton(onClick = actions.onDeleteSelected) {
            Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.recipe_delete))
        }
    }
}

@Composable
private fun SearchField(text: String, onText: (String) -> Unit, focusRequest: Int, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val window = LocalWindowInfo.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(focusRequest) {
        if (focusRequest == 0) return@LaunchedEffect
        // After the page has arrived, because the Library clears focus when it does.
        snapshotFlow { window.isWindowFocused }.first { it }
        lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        delay(Motion.LONG.toLong())
        focus.requestFocus()
        keyboard?.show()
    }
    var focused by remember { mutableStateOf(false) }
    Column(modifier) {
        AskField(text, onText, focus, onFocused = { focused = it })
        // Forkcast's search hint: what the field can take, while it's empty and in use.
        if (focused && text.isEmpty()) AskHint(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
    }
}

@Composable
private fun AskField(text: String, onText: (String) -> Unit, focus: FocusRequester, onFocused: (Boolean) -> Unit) {
    TextField(
        value = text,
        onValueChange = onText,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.library_search_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            if (text.isNotEmpty()) {
                IconButton(onClick = { onText("") }) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.library_search_clear))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).focusRequester(focus).onFocusChanged { onFocused(it.isFocused) },
    )
}

@Composable
fun sortLabel(sort: LibrarySort): String = stringResource(
    when (sort) {
        LibrarySort.RECENTLY_ADDED -> R.string.sort_recently_added
        LibrarySort.RECENTLY_COOKED -> R.string.sort_recently_cooked
        LibrarySort.TITLE -> R.string.sort_title
    },
)
