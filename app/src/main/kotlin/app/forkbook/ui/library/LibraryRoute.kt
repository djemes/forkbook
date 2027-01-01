package app.forkbook.ui.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.ui.recipefile.AddedSnackbar
import app.forkbook.ui.recipefile.OpenFileNav
import app.forkbook.ui.recipefile.RecipeFileOpenViewModel
import app.forkbook.ui.shopping.AlreadyOnListDialog
import app.forkbook.ui.plan.TodayPlanCard
import app.forkbook.ui.plan.TodayPlanViewModel
import app.forkbook.ui.share.ShareRecipesSheet
import app.forkbook.core.data.notify.OpenExtra
import app.forkbook.ui.ai.AiConsentSheet
import app.forkbook.ui.ask.IdeasActions
import app.forkbook.ui.ask.IdeasEvent
import app.forkbook.ui.ask.IdeasSheet
import app.forkbook.ui.ask.IdeasViewModel
import app.forkbook.ui.detail.DetailNav
import app.forkbook.ui.detail.RecipeDetailRoute
import app.forkbook.ui.imports.ImportLinks
import app.forkbook.ui.imports.AddActions
import app.forkbook.ui.imports.AddSheet
import app.forkbook.ui.imports.AiChatDialog
import app.forkbook.ui.imports.PDF_TYPE
import app.forkbook.ui.imports.PasteTextDialog
import app.forkbook.ui.imports.displayName
import app.forkbook.ui.imports.rememberTemplateCopy
import kotlinx.coroutines.launch
import java.net.URLEncoder

/** Where the Library can go, and what the rest of the app asks of it. */
data class HomeNav(
    val openRecipe: (String) -> Unit = {},
    val newRecipe: () -> Unit = {},
    /** The camera for cookbook page photos (IMP-8). */
    val photos: () -> Unit = {},
    val imports: () -> Unit = {},
    val editRecipe: (String) -> Unit = {},
    /** A recipe's cooking mode, at the servings its page showed. */
    val startCooking: (String, Double) -> Unit = { _, _ -> },
    val shopping: () -> Unit = {},
    /** The week's meal plan. */
    val plan: () -> Unit = {},
    val settings: () -> Unit = {},
    /** A recipe to show: the editor just saved it, or the window just got wide. */
    val openRequest: String? = null,
    val onOpenHandled: () -> Unit = {},
    /** A recipe deleted on its own page: deleted here, so Undo shows on the Library. */
    val deleteRequest: String? = null,
    val onDeleteHandled: () -> Unit = {},
    /** A launcher shortcut, once it has reached the Library (NAV-5). */
    val shortcut: String? = null,
    val onShortcutHandled: () -> Unit = {},
    /** The Write page for what the Ask bar holds (DSC-4). */
    val write: (String) -> Unit = {},
    /** The AI setup guide, from the Ideas sheet's explainer. */
    val setUpAi: () -> Unit = {},
    /** Settings › Backup & data, from "Time for a backup". */
    val backup: () -> Unit = {},
    /** Settings › AI services or Food databases, from "Add your API keys again". */
    val aiSettings: () -> Unit = {},
    val foodDatabases: () -> Unit = {},
    /** A recipe file's checklist, for the copy kept under this name (IMP-14). */
    val recipeFile: (String) -> Unit = {},
    /** What a recipe file just added ([app.forkbook.core.data.imports.AddedRecipes.encode]): the snackbar says so, with Undo. */
    val addedFromFile: String? = null,
    val onAddedHandled: () -> Unit = {},
)

/** Where the Add button has got to. */
private enum class AddStep { SHEET, LINK, TEXT, AI_CHAT }

/** From 840 dp wide the window holds the list and a recipe side by side (NAV-3). */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun showsTwoPanes(): Boolean = calculatePaneScaffoldDirective(currentWindowAdaptiveInfo()).maxHorizontalPartitions > 1

/**
 * The home screen. On phones a recipe is a page of its own, so it moves like every other page (planning/DESIGN.md
 * §15); on wide windows it opens beside the list. The selection survives the window narrowing, and then becomes that page.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun LibraryRoute(
    nav: HomeNav,
    viewModel: LibraryViewModel = hiltViewModel(),
    fileOpener: RecipeFileOpenViewModel = hiltViewModel(),
    ideas: IdeasViewModel = hiltViewModel(),
    noticesViewModel: LibraryNoticesViewModel = hiltViewModel(),
    crashViewModel: CrashReportViewModel = hiltViewModel(),
    todayPlan: TodayPlanViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val keyAndBackupNotices by noticesViewModel.state.collectAsStateWithLifecycle()
    val crash by crashViewModel.pending.collectAsStateWithLifecycle()
    val noticeState = keyAndBackupNotices.copy(crash = crash)
    val copyTemplate by rememberUpdatedState(rememberTemplateCopy())
    val noticeActions = remember(nav) {
        NoticeActions(
            addKeys = { anyAi -> if (anyAi) nav.aiSettings() else nav.foodDatabases() },
            dismissKeys = { noticesViewModel.dismissKeys() },
            backUp = nav.backup,
            dismissBackup = { noticesViewModel.dismissBackup() },
            saveCrash = { crashViewModel.save(it) },
            dismissCrash = { crashViewModel.discard() },
            copyTemplate = {
                copyTemplate()
                noticesViewModel.dismissCleared()
            },
            dismissCleared = { noticesViewModel.dismissCleared() },
        )
    }
    val today by todayPlan.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(todayPlan) {
        todayPlan.refresh()
        onPauseOrDispose { }
    }
    val notices: (@Composable () -> Unit)? = if (noticeState.isEmpty && today == null) {
        null
    } else {
        {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!noticeState.isEmpty) LibraryNoticeCards(noticeState, noticeActions)
                today?.let { plan -> TodayPlanCard(plan, nav.plan) { cook -> cook.recipeId?.let { nav.startCooking(it, cook.servings) } } }
            }
        }
    }
    // Only for the pane layout: the open recipe is `selected`, and Back is the NavHost's.
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()
    val twoPanes = showsTwoPanes()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val language = LocalConfiguration.current.locales[0].toLanguageTag()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf<AddStep?>(null) }
    var sharing by rememberSaveable { mutableStateOf<List<String>?>(null) }
    // "Add to shopping list" for recipes already on it (Phase 8.17): the selection, and those of it on the list.
    var shopIds by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var shopAlready by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var focusSearch by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = state.isSelecting) { viewModel.clearSelection() }

    // The system's own file picker: Forkbook asks for no storage permission (IMP-8).
    val resolver = LocalContext.current.applicationContext.contentResolver
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.addPdf(resolver.displayName(uri)) { resolver.openInputStream(uri) }
        nav.imports()
    }
    // A recipe file or recipe JSON (IMP-14): neither has a registered type, so the picker shows every file.
    val pickRecipeFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        fileOpener.open(
            read = { resolver.openInputStream(uri) },
            nav = OpenFileNav(
                onRecipeFile = nav.recipeFile,
                onImported = nav.imports,
                onFailed = { scope.launch { snackbar.showSnackbar(resources.getString(R.string.recipe_file_unreadable)) } },
            ),
        )
    }

    when (adding) {
        AddStep.SHEET -> AddSheet(
            importCount = state.importCount,
            actions = AddActions(
                onLink = { adding = AddStep.LINK },
                onPdf = {
                    adding = null
                    pickPdf.launch(arrayOf(PDF_TYPE))
                },
                onPhoto = {
                    adding = null
                    nav.photos()
                },
                onWrite = {
                    adding = null
                    nav.newRecipe()
                },
                onPasteText = { adding = AddStep.TEXT },
                onAiChat = { adding = AddStep.AI_CHAT },
                onOpenFile = {
                    adding = null
                    pickRecipeFile.launch(arrayOf("*/*"))
                },
                onImports = {
                    adding = null
                    nav.imports()
                },
            ),
            onDismiss = { adding = null },
        )
        AddStep.LINK, AddStep.TEXT -> {
            val link = adding == AddStep.LINK
            PasteTextDialog(
                title = stringResource(if (link) R.string.add_link else R.string.add_paste_text),
                label = stringResource(if (link) R.string.add_link_label else R.string.add_text_label),
                singleLine = link,
                onDismiss = { adding = null },
                onSave = { text ->
                    adding = null
                    // Several recipes in JSON make the checklist; anything else goes to Imports (Phase 8.8).
                    fileOpener.openText(text, OpenFileNav(onRecipeFile = nav.recipeFile, onImported = nav.imports))
                },
            )
        }
        AddStep.AI_CHAT -> AiChatDialog(onDismiss = { adding = null })
        null -> Unit
    }

    IdeasLayer(ideas, nav)

    shopIds?.let { ids ->
        val count = shopAlready.size
        AlreadyOnListDialog(
            title = if (ids.size == 1) {
                stringResource(R.string.shopping_already_title, state.recipes.firstOrNull { it.id == ids.single() }?.title.orEmpty())
            } else {
                pluralStringResource(R.plurals.shopping_already_many_title, count, count)
            },
            body = stringResource(if (ids.size == 1) R.string.shopping_already_body else R.string.shopping_already_many_body),
            onAddAgain = {
                shopIds = null
                viewModel.addToShopping(ids) { added -> scope.launch { snackbar.showSnackbar(shopResult(resources, added)) } }
            },
            onSkip = {
                shopIds = null
                val rest = ids - shopAlready.toSet()
                if (rest.isNotEmpty()) viewModel.addToShopping(rest) { added -> scope.launch { snackbar.showSnackbar(shopResult(resources, added)) } }
            },
        )
    }
    sharing?.let { ids ->
        ShareRecipesSheet(
            ids,
            onDismiss = { sharing = null },
            onShared = {
                sharing = null
                viewModel.clearSelection()
            },
        )
    }

    LaunchedEffect(nav.shortcut) {
        when (nav.shortcut) {
            OpenExtra.ADD_LINK -> adding = AddStep.LINK
            OpenExtra.SEARCH -> focusSearch++
        }
        if (nav.shortcut != null) nav.onShortcutHandled()
    }
    LaunchedEffect(nav.openRequest) {
        nav.openRequest?.let {
            selected = it
            nav.onOpenHandled()
        }
    }
    LaunchedEffect(nav.deleteRequest) {
        nav.deleteRequest?.let {
            viewModel.delete(it)
            if (selected == it) selected = null
            nav.onDeleteHandled()
        }
    }
    LaunchedEffect(twoPanes, selected) {
        if (!twoPanes) {
            selected?.let {
                selected = null
                nav.openRecipe(it)
            }
        }
    }

    // Undo for a delete (LIB-2): the snackbar stays a few seconds, then the delete is final.
    val pending = state.pendingUndo
    LaunchedEffect(pending.map { it.id }) {
        if (pending.isEmpty()) return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = pending.singleOrNull()?.let { resources.getString(R.string.library_deleted, it.title) }
                ?: resources.getQuantityString(R.plurals.library_deleted_many, pending.size, pending.size),
            actionLabel = resources.getString(R.string.action_undo),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undo.undoDelete() else viewModel.undo.undoExpired()
    }

    AddedSnackbar(nav.addedFromFile, nav.onAddedHandled, snackbar)

    val unfavorited = state.pendingUnfavorite
    LaunchedEffect(unfavorited.map { it.id }) {
        if (unfavorited.isEmpty()) return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = unfavorited.singleOrNull()?.let { resources.getString(R.string.favorite_removed, it.title) }
                ?: resources.getQuantityString(R.plurals.favorite_removed_many, unfavorited.size, unfavorited.size),
            actionLabel = resources.getString(R.string.action_undo),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undo.undoUnfavorite() else viewModel.undo.unfavoriteExpired()
    }

    val unpinned = state.pendingUnpin
    LaunchedEffect(unpinned.map { it.id }) {
        if (unpinned.isEmpty()) return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = unpinned.singleOrNull()?.let { resources.getString(R.string.pin_removed, it.title) }
                ?: resources.getQuantityString(R.plurals.pin_removed_many, unpinned.size, unpinned.size),
            actionLabel = resources.getString(R.string.action_undo),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undo.undoUnpin() else viewModel.undo.unpinExpired()
    }
    // Back closes Reorder first, like a selection.
    BackHandler(enabled = state.reordering) { viewModel.toggleReorder() }

    val actions = LibraryActions(
        onText = viewModel::setText,
        onFilters = viewModel::setFilters,
        onClear = viewModel::clearSearchAndFilters,
        onSort = viewModel::setSort,
        onGrouping = viewModel::setGrouping,
        onToggleLayout = viewModel::toggleLayout,
        onOpen = { if (twoPanes) selected = it else nav.openRecipe(it) },
        onToggleSelected = { if (!state.reordering) viewModel.toggleSelected(it) },
        onClearSelection = viewModel::clearSelection,
        onFavoriteSelected = { viewModel.favoriteSelected() },
        onPinSelected = { viewModel.pinSelected() },
        onReorderPins = viewModel::toggleReorder,
        onMovePin = viewModel::movePin,
        onMovePinBy = viewModel::movePinBy,
        onDeleteSelected = {
            if (selected in state.selection) selected = null
            viewModel.deleteSelected()
        },
        onShopSelected = {
            val ids = state.selection.toList()
            viewModel.clearSelection()
            scope.launch {
                val already = viewModel.onShoppingList(ids)
                if (already.isEmpty()) {
                    viewModel.addToShopping(ids) { added -> scope.launch { snackbar.showSnackbar(shopResult(resources, added)) } }
                } else {
                    shopAlready = already
                    shopIds = ids
                }
            }
        },
        onShareSelected = { sharing = state.selection.toList() },
        onDelete = {
            if (selected == it) selected = null
            viewModel.delete(it)
        },
        onCreate = { adding = AddStep.SHEET },
        onIdeas = { ideas.open(it, language) },
        onWrite = nav.write,
        onImports = nav.imports,
        onShopping = nav.shopping,
        onPlan = nav.plan,
        onSettings = nav.settings,
    )
    if (!twoPanes) {
        LibraryScreen(state = state, actions = actions, snackbar = snackbar, focusSearch = focusSearch, notices = notices)
        return
    }
    ListDetailPaneScaffold(
        directive = navigator.scaffoldDirective,
        value = navigator.scaffoldValue,
        listPane = {
            AnimatedPane {
                LibraryScreen(state = state, actions = actions, snackbar = snackbar, selectedId = selected, focusSearch = focusSearch, notices = notices)
            }
        },
        detailPane = {
            AnimatedPane {
                val id = selected
                if (id == null) {
                    NothingSelected()
                } else {
                    RecipeDetailRoute(
                        id = id,
                        onBack = null,
                        onEdit = { nav.editRecipe(id) },
                        onDelete = {
                            viewModel.delete(id)
                            selected = null
                        },
                        onOpen = { selected = it },
                        onStartCooking = { servings -> nav.startCooking(id, servings) },
                        nav = DetailNav(imports = nav.imports, setUpAi = nav.setUpAi, version = { selected = it }),
                    )
                }
            }
        },
    )
}

/**
 * "Get ideas" over the Library (DSC-3): the Ideas sheet, or first the permission sheet for the service it would go to.
 * "Write this recipe" goes to Imports, where it's written; "Find it on the web" opens a search in a Custom Tab.
 */
@Composable
private fun IdeasLayer(ideas: IdeasViewModel, nav: HomeNav) {
    val state by ideas.state.collectAsStateWithLifecycle()
    val consent by ideas.askConsent.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    LaunchedEffect(ideas) {
        ideas.event.collect { if (it is IdeasEvent.Writing) nav.imports() }
    }
    val asking = consent
    val current = state
    when {
        asking != null -> AiConsentSheet(asking.provider, asking.baseUrl, onAllow = ideas::allow, onNotNow = ideas::close)
        current != null -> IdeasSheet(
            current,
            IdeasActions(
                onWrite = ideas::write,
                onFind = { uri.openUri(ImportLinks.SEARCH + URLEncoder.encode(it.query, "UTF-8")) },
                onRetry = ideas::retry,
                onSetUpAi = {
                    ideas.close()
                    nav.setUpAi()
                },
                onTurnOnAi = { ideas.turnOn() },
                onDismiss = ideas::close,
            ),
        )
    }
}

@Composable
private fun NothingSelected() {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            stringResource(R.string.library_pick_recipe),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun shopResult(resources: android.content.res.Resources, added: Int): String =
    resources.getString(if (added > 0) R.string.shopping_added else R.string.shopping_nothing_added)
