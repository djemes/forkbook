package app.forkbook.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.nutrition.FoodRepository
import app.forkbook.core.data.nutrition.NutritionRepository
import app.forkbook.core.data.plan.CheckedRecipe
import app.forkbook.core.data.plan.PlanSuggester
import app.forkbook.core.data.recipe.CookingRecord
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.shopping.ShoppingRepository
import app.forkbook.core.domain.cooking.CookingLine
import app.forkbook.core.domain.cooking.CookingLines
import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.domain.units.Scaler
import app.forkbook.core.model.Food
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.GroupCorrection
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Rating
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSummary
import app.forkbook.core.model.UnitSystem
import app.forkbook.ui.nutrition.NutritionBasis
import app.forkbook.ui.nutrition.NutritionView
import app.forkbook.ui.nutrition.OnlineProblem
import app.forkbook.ui.nutrition.PickerState
import app.forkbook.ui.video.VideoUi
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DetailUiState(
    val loaded: Boolean = false,
    val recipe: Recipe? = null,
    /** Title of the recipe this one was adapted from, for the badge (LIB-3). */
    val parentTitle: String? = null,
    /** Null while it's being worked out. */
    val nutrition: NutritionView? = null,
    val basis: NutritionBasis = NutritionBasis.SERVING,
    /** The match picker, when open. */
    val picker: PickerState? = null,
    /** What the slider says (Phase 4.6). Null is where the recipe opens: its saved default, or its own number. */
    val chosenServings: Double? = null,
    /** Each ingredient at [servings], in the recipe's own units, by id. */
    val lines: Map<String, CookingLine> = emptyMap(),
    /** An ingredient line that reads like a group's heading, for the hint above the list (Phase 8.8). */
    val headingHint: String? = null,
    /** The recipe's video, under its photo (Phase 8.15). */
    val video: VideoUi? = null,
    /** The original and what was made from it, without this one (LIB-17). */
    val versions: List<RecipeSummary> = emptyList(),
    /** "Let AI match the rest" on the nutrition panel (NUT-9). */
    val aiMatch: AiMatchUi = AiMatchUi(),
    /** Against the diet style and "Never use" foods (PLAN-15, PLAN-16); null when neither is set. */
    val checked: CheckedRecipe? = null,
) {
    /** How many servings the page shows. */
    val servings: Double get() = chosenServings ?: recipe?.openingServings ?: 1.0

    val scaled: Boolean get() = recipe != null && servings != recipe.servings

    /** "Save as default servings" shows while the page isn't where the recipe opens. */
    val canSaveDefault: Boolean get() = recipe != null && servings != recipe.openingServings
}

sealed interface DetailEvent {
    data class Duplicated(val id: String) : DetailEvent

    data class Unfavorited(val title: String) : DetailEvent

    /** Unpinned from the page: [undo] puts it back where it was among the pinned. */
    data class Unpinned(val title: String, val undo: () -> Unit) : DetailEvent

    data class DefaultServingsSaved(val servings: Double) : DetailEvent

    /** "Added to shopping list" (SHOP-1). */
    data object AddedToShopping : DetailEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = RecipeDetailViewModel.Factory::class)
@Suppress("TooManyFunctions") // One function per thing the page does: favorite, duplicate, servings, matching, shopping.
class RecipeDetailViewModel @AssistedInject constructor(
    @Assisted private val recipeId: String,
    private val recipes: RecipeRepository,
    private val nutrition: NutritionRepository,
    private val foods: FoodRepository,
    private val settings: SettingsRepository,
    private val shopping: ShoppingRepository,
    private val record: CookingRecord,
    suggester: PlanSuggester,
) : ViewModel() {

    private val basis = MutableStateFlow(NutritionBasis.SERVING)
    private val picker = MutableStateFlow<PickerState?>(null)

    /**
     * The recipe with what's worked out from it, recalculated whenever it changes: servings, amounts, matches
     * (NUT-6). One flow, so the numbers on screen always belong to the recipe on screen.
     */
    private val content = recipes.observeRecipe(recipeId).flatMapLatest { recipe ->
        val parentId = recipe?.parentRecipeId?.takeIf { recipe.origin == Origin.AI_ADAPTED }
        val parentTitle = parentId?.let { id -> recipes.observeRecipe(id).map { it?.title } } ?: flowOf(null)
        val foods = recipe?.let { nutrition.foodsFor(it) }.orEmpty()
        parentTitle.map { title -> Content(recipe, title, foods) }
    }

    /** The slider and "Save as default servings" (Phase 4.6). */
    val servings = PageServings(viewModelScope, record, { state.value.recipe to state.value.servings }) {
        eventChannel.send(DetailEvent.DefaultServingsSaved(it))
    }

    /** The page at the chosen servings: lines and nutrition worked out again only when the recipe or the number changes. */
    private val scaled = combine(content, servings.chosen) { c, picked ->
        val recipe = c.recipe ?: return@combine Scaled(c, 1.0, null, emptyMap())
        val servings = picked ?: recipe.openingServings
        val factor = Scaler.factor(recipe.servings, servings)
        val view = NutritionView.build(recipe, c.foods, nutrition.calculate(recipe, c.foods, factor), factor)
        // As written, scaled: units are a cooking-mode choice (CK-8). In parts, for the page (Phase 8.17).
        val lines = recipe.ingredients.associate { it.id to CookingLines.line(it, factor, UnitSystem.AS_WRITTEN, withParts = true) }
        Scaled(c, servings, view, lines)
    }

    /** The recipe's other versions, asked for again only when what it was made from changes. */
    private val versions = recipes.observeRecipe(recipeId).distinctUntilChangedBy { it?.parentRecipeId }
        .flatMapLatest { recipe -> recipe?.let(recipes::observeVersions) ?: flowOf(emptyList()) }

    val state: StateFlow<DetailUiState> = combine(scaled, basis, picker, versions, suggester.check(recipeId)) { s, b, p, v, checked ->
        DetailUiState(
            loaded = true,
            recipe = s.content.recipe,
            parentTitle = s.content.parentTitle,
            nutrition = s.nutrition,
            basis = b,
            picker = p,
            chosenServings = s.servings,
            lines = s.lines,
            versions = v,
            checked = checked,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DetailUiState())

    private val eventChannel = Channel<DetailEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    /** Pantry staples set to Hide start unticked in the add sheet (Phase 8.17). */
    val hiddenStaples: StateFlow<List<String>> = settings.settings.map { it.pantry.hidden }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** The recipe already has items on the list: adding it again asks first (Phase 8.17). */
    suspend fun isOnShoppingList(): Boolean = shopping.isOnList(recipeId)

    /** The ticked lines, at the servings the page shows (SHOP-1). */
    fun addToShopping(picked: Set<String>) {
        val current = state.value
        val recipe = current.recipe ?: return
        viewModelScope.launch {
            if (shopping.addFromRecipe(recipe, picked, current.servings) > 0) eventChannel.send(DetailEvent.AddedToShopping)
        }
    }

    /** Taking it out of the favorites offers Undo, as Forkcast does. */
    fun toggleFavorite() {
        val recipe = state.value.recipe ?: return
        viewModelScope.launch {
            recipes.setFavorite(recipe.id, !recipe.isFavorite)
            if (recipe.isFavorite) eventChannel.send(DetailEvent.Unfavorited(recipe.title))
        }
    }

    /** "Pin to top" puts it above the other pinned recipes; "Unpin" offers Undo, like a favorite (LIB-13). */
    fun togglePin() {
        val recipe = state.value.recipe ?: return
        viewModelScope.launch {
            if (recipe.pinOrder == null) {
                recipes.pin(listOf(recipe.id))
            } else {
                val was = recipes.unpin(listOf(recipe.id))
                eventChannel.send(DetailEvent.Unpinned(recipe.title) { viewModelScope.launch { recipes.restorePins(was) } })
            }
        }
    }

    /** "Your rating" (LIB-9); null takes it back. */
    fun rate(rating: Rating?) = viewModelScope.launch { record.setRating(recipeId, rating) }

    /** "Change group" (LIB-12): the page doesn't change; the Library places the recipe there. */
    fun setGroupCorrection(correction: GroupCorrection) = viewModelScope.launch { recipes.setGroupCorrection(recipeId, correction) }

    /** [copyTitle] makes the copy's title from the original's, from a string resource. */
    fun duplicate(copyTitle: (String) -> String) = viewModelScope.launch {
        recipes.duplicate(recipeId, copyTitle)?.let { eventChannel.send(DetailEvent.Duplicated(it)) }
    }

    fun setBasis(b: NutritionBasis) {
        basis.value = b
    }

    // ---- Match picker (NUT-3)

    private var searchJob: Job? = null

    fun openPicker(ingredientId: String) = viewModelScope.launch {
        val recipe = currentRecipe() ?: return@launch
        val ing = recipe.ingredients.firstOrNull { it.id == ingredientId } ?: return@launch
        val s = settings.settings.first().foodDatabases
        picker.value = PickerState(
            ingredientId = ingredientId,
            line = ing.originalText,
            query = IngredientLineParser.parse(ing.originalText).name,
            current = ing.foodId?.let { foods.food(it) },
            grams = ing.grams,
            userGrams = ing.gramsSource == GramsSource.USER,
            onlineEnabled = s.usdaOnline || s.openFoodFacts,
        )
        searchLocal(immediately = true)
    }

    fun closePicker() {
        searchJob?.cancel()
        picker.value = null
    }

    fun setQuery(query: String) {
        picker.update { it?.copy(query = query, online = emptyList(), onlineSearched = false, problems = emptyMap()) }
        searchLocal(immediately = false)
    }

    private fun searchLocal(immediately: Boolean) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (!immediately) delay(SEARCH_DEBOUNCE_MS)
            val query = picker.value?.query ?: return@launch
            val found = foods.searchLocal(query)
            picker.update { if (it?.query == query) it.copy(local = found) else it }
        }
    }

    /** Asks USDA and Open Food Facts, only when the user taps "Search online". */
    fun searchOnline() = viewModelScope.launch {
        val query = picker.value?.query?.takeIf { it.isNotBlank() } ?: return@launch
        picker.update { it?.copy(searchingOnline = true, problems = emptyMap()) }
        val results = foods.searchOnline(query)
        picker.update {
            it?.copy(
                searchingOnline = false,
                onlineSearched = true,
                online = results.foods,
                problems = results.errors.mapValues { (_, e) -> OnlineProblem.of(e) },
            )
        }
    }

    fun choose(food: Food) = viewModelScope.launch {
        val id = picker.value?.ingredientId ?: return@launch
        val recipe = currentRecipe() ?: return@launch
        recipes.save(nutrition.choose(recipe, id, food))
        closePicker()
    }

    fun setGrams(grams: Double?) = viewModelScope.launch {
        val id = picker.value?.ingredientId ?: return@launch
        val recipe = currentRecipe() ?: return@launch
        val saved = recipes.save(nutrition.setGrams(recipe, id, grams))
        val ing = saved.ingredients.firstOrNull { it.id == id }
        picker.update { it?.copy(grams = ing?.grams, userGrams = ing?.gramsSource == GramsSource.USER) }
    }

    private suspend fun currentRecipe(): Recipe? = state.value.recipe ?: recipes.get(recipeId)

    @AssistedFactory
    interface Factory {
        fun create(recipeId: String): RecipeDetailViewModel
    }

    private data class Content(val recipe: Recipe?, val parentTitle: String?, val foods: Map<String, Food>)

    private data class Scaled(val content: Content, val servings: Double, val nutrition: NutritionView?, val lines: Map<String, CookingLine>)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val SEARCH_DEBOUNCE_MS = 250L
    }
}
