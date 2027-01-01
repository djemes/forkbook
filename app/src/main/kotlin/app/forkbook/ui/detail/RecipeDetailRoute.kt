package app.forkbook.ui.detail

import android.content.res.Resources
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.R
import app.forkbook.core.domain.ingredient.HeadingLines
import app.forkbook.core.model.AdaptPreset
import app.forkbook.ui.ai.AiOptionalInSheet
import app.forkbook.ui.plan.AddToPlanLayer
import app.forkbook.ui.plan.AddToPlanViewModel
import app.forkbook.ui.share.ShareRecipesSheet
import app.forkbook.ui.ai.AiConsentSheet
import app.forkbook.ui.ask.AdaptActions
import app.forkbook.ui.ask.AdaptEvent
import app.forkbook.ui.ask.AdaptSheet
import app.forkbook.ui.ask.AdaptViewModel
import app.forkbook.ui.format.Formats
import app.forkbook.ui.nutrition.PickerActions
import app.forkbook.ui.shopping.AddToShoppingSheet
import app.forkbook.ui.shopping.AlreadyOnListDialog
import app.forkbook.ui.video.VideoPlayback
import app.forkbook.ui.video.VideoViewModel
import app.forkbook.ui.video.rememberVideoUi
import kotlinx.coroutines.launch

/**
 * Where a recipe page can go besides the recipe itself: Adapt's queue and AI setup (DSC-5), and another version of the
 * recipe (LIB-17), from which Back returns here.
 */
data class DetailNav(val imports: () -> Unit = {}, val setUpAi: () -> Unit = {}, val version: (String) -> Unit = {})

/** One recipe, as a page on phones and as the detail pane on wide windows. [onBack] is null beside the list. */
@Composable
@Suppress("LongParameterList") // One per place the page leads, as the Library's HomeNav.
fun RecipeDetailRoute(
    id: String,
    onBack: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpen: (String) -> Unit,
    onStartCooking: (Double) -> Unit,
    nav: DetailNav = DetailNav(),
) {
    val viewModel = hiltViewModel<RecipeDetailViewModel, RecipeDetailViewModel.Factory>(key = id) { it.create(id) }
    val adapt = hiltViewModel<AdaptViewModel>(key = "adapt-$id")
    val headings = hiltViewModel<HeadingHintViewModel, HeadingHintViewModel.Factory>(key = "headings-$id") { it.create(id) }
    val matching = hiltViewModel<AiMatchViewModel, AiMatchViewModel.Factory>(key = "match-$id") { it.create(id) }
    val planning = hiltViewModel<AddToPlanViewModel>(key = "plan-$id")
    val aiMatch by matching.state.collectAsStateWithLifecycle()
    val page by viewModel.state.collectAsStateWithLifecycle()
    val hint by headings.hint.collectAsStateWithLifecycle()
    val videos = hiltViewModel<VideoViewModel>()
    val video = rememberVideoUi(page.recipe?.videoUrl, videos)
    val state = page.copy(headingHint = hint?.let { HeadingLines.label(it.originalText) }, video = video, aiMatch = aiMatch)
    // The slider's number goes with the page, so it survives process death too (PageServings says why it's kept here).
    var savedServings by rememberSaveable(id) { mutableStateOf<Double?>(null) }
    LaunchedEffect(viewModel) { savedServings?.let(viewModel.servings::set) }
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is DetailEvent.Duplicated -> onOpen(event.id)
                is DetailEvent.Unfavorited -> launch {
                    val result = snackbar.showSnackbar(
                        message = resources.getString(R.string.favorite_removed, event.title),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) viewModel.toggleFavorite()
                }
                is DetailEvent.Unpinned -> launch {
                    val result = snackbar.showSnackbar(
                        message = resources.getString(R.string.pin_removed, event.title),
                        actionLabel = resources.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) event.undo()
                }
                DetailEvent.AddedToShopping -> launch { snackbar.showSnackbar(resources.getString(R.string.shopping_added)) }
                is DetailEvent.DefaultServingsSaved -> launch {
                    val servings = resources.getQuantityString(
                        R.plurals.recipe_servings,
                        Formats.pluralCount(event.servings),
                        Formats.number(event.servings, resources.configuration.locales[0]),
                    )
                    snackbar.showSnackbar(resources.getString(R.string.servings_default_saved, servings))
                }
            }
        }
    }
    LaunchedEffect(matching) {
        matching.event.collect { done -> launch { snackbar.showSnackbar(resources.aiMatchedMessage(done)) } }
    }
    var addingToShopping by rememberSaveable(id) { mutableStateOf(false) }
    var askAgain by rememberSaveable(id) { mutableStateOf(false) }
    val hidden by viewModel.hiddenStaples.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var sharing by rememberSaveable(id) { mutableStateOf(false) }
    RecipeDetailScreen(
        state = state,
        snackbar = snackbar,
        actions = DetailActions(
            onBack = onBack,
            onEdit = onEdit,
            onStartCooking = { onStartCooking(state.servings) },
            onToggleFavorite = viewModel::toggleFavorite,
            onTogglePin = viewModel::togglePin,
            onChangeGroup = { viewModel.setGroupCorrection(it) },
            onDuplicate = { viewModel.duplicate { title -> resources.getString(R.string.recipe_copy_title, title) } },
            onAdapt = { state.recipe?.let { adapt.open(it.id, it.title) } },
            onAddToPlan = { planning.open() },
            onShare = { sharing = true },
            onRate = { viewModel.rate(it) },
            onOpenVersion = nav.version,
            onLighter = { state.recipe?.let { adapt.open(it.id, it.title, AdaptPreset.LIGHTER) } },
            onAiMatch = matching::match,
            onDelete = onDelete,
            onBasis = viewModel::setBasis,
            onServings = {
                viewModel.servings.set(it)
                savedServings = it
            },
            onSaveDefaultServings = { viewModel.servings.saveDefault() },
            onAddToShopping = {
                scope.launch { if (viewModel.isOnShoppingList()) askAgain = true else addingToShopping = true }
            },
            onChooseFood = { viewModel.openPicker(it) },
            onMakeGroup = headings::makeGroup,
            onKeepHeading = headings::keep,
            isOnline = videos::isOnline,
            videoSession = { video -> videos.session(video.link.url) { VideoPlayback.initial(video) } },
            picker = PickerActions(
                onQuery = viewModel::setQuery,
                onSearchOnline = { viewModel.searchOnline() },
                onChoose = { viewModel.choose(it) },
                onGrams = { viewModel.setGrams(it) },
                onDismiss = viewModel::closePicker,
            ),
        ),
    )
    val recipe = state.recipe
    if (askAgain && recipe != null) {
        AlreadyOnListDialog(
            title = stringResource(R.string.shopping_already_title, recipe.title),
            body = stringResource(R.string.shopping_already_body),
            onAddAgain = {
                askAgain = false
                addingToShopping = true
            },
            onSkip = { askAgain = false },
        )
    }
    if (addingToShopping && recipe != null) {
        AddToShoppingSheet(
            recipe,
            state.servings,
            state.lines,
            onAdd = {
                addingToShopping = false
                viewModel.addToShopping(it)
            },
            onDismiss = { addingToShopping = false },
            hidden = hidden,
        )
    }
    if (sharing) ShareRecipesSheet(listOf(id), onDismiss = { sharing = false })
    state.recipe?.let { AddToPlanLayer(id, it.title, state.servings, planning, snackbar) }
    AdaptLayer(adapt, nav)
    AiMatchLayer(matching, aiMatch, nav)
}

/** "Matched 2 of 3 ingredients", and what's left to do; nothing matched says so. */
private fun Resources.aiMatchedMessage(done: AiMatched): String = when {
    done.counted == 0 -> getString(R.string.nutrition_ai_none)
    done.counted < done.asked -> getString(R.string.nutrition_ai_some, done.counted, done.asked)
    else -> getQuantityString(R.plurals.nutrition_ai_all, done.counted, done.counted)
}

/** Permission, or what AI is, before "Let AI match the rest" sends anything (CLAUDE.md rule 4). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiMatchLayer(matching: AiMatchViewModel, state: AiMatchUi, nav: DetailNav) {
    state.askConsent?.let { AiConsentSheet(it.provider, it.baseUrl, onAllow = matching::allow, onNotNow = matching::dismiss) }
    val off = state.explainOff ?: return
    ModalBottomSheet(onDismissRequest = matching::dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            AiOptionalInSheet(
                off,
                onSetUp = {
                    matching.dismiss()
                    nav.setUpAi()
                },
                onTurnOn = { matching.turnOn() },
                onNotNow = matching::dismiss,
            )
        }
    }
}

/**
 * "Adapt…" over the recipe (DSC-5): the Adapt sheet, or the permission sheet for the service it would go to once Adapt
 * is tapped. Queued, it goes to Imports, where it's adapted.
 */
@Composable
private fun AdaptLayer(adapt: AdaptViewModel, nav: DetailNav) {
    val state by adapt.state.collectAsStateWithLifecycle()
    LaunchedEffect(adapt) {
        adapt.event.collect { if (it is AdaptEvent.Queued) nav.imports() }
    }
    val current = state ?: return
    val asking = current.needsPermission?.takeIf { current.asking }
    if (asking != null) {
        AiConsentSheet(asking.provider, asking.baseUrl, onAllow = adapt::allow, onNotNow = adapt::notNow)
        return
    }
    AdaptSheet(
        current,
        AdaptActions(
            onPick = adapt::pick,
            onHave = adapt::setHave,
            onOwnWords = adapt::setOwnWords,
            onKcal = adapt::setKcal,
            onAdapt = adapt::adapt,
            onSetUpAi = {
                adapt.close()
                nav.setUpAi()
            },
            onTurnOnAi = { adapt.turnOnAi() },
            onDismiss = adapt::close,
        ),
    )
}
