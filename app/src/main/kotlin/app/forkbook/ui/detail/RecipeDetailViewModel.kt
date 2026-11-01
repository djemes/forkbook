package app.forkbook.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.nutrition.FoodRepository
import app.forkbook.core.data.nutrition.NutritionRepository
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.domain.ingredient.IngredientLineParser
import app.forkbook.core.model.Food
import app.forkbook.core.model.GramsSource
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import app.forkbook.ui.nutrition.NutritionBasis
import app.forkbook.ui.nutrition.NutritionView
import app.forkbook.ui.nutrition.OnlineProblem
import app.forkbook.ui.nutrition.PickerState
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
)

sealed interface DetailEvent {
    data class Duplicated(val id: String) : DetailEvent

    data class Unfavorited(val title: String) : DetailEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = RecipeDetailViewModel.Factory::class)
class RecipeDetailViewModel @AssistedInject constructor(
    @Assisted private val recipeId: String,
    private val recipes: RecipeRepository,
    private val nutrition: NutritionRepository,
    private val foods: FoodRepository,
    private val settings: SettingsRepository,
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
        parentTitle.map { title ->
            val view = recipe?.let {
                val byId = nutrition.foodsFor(it)
                NutritionView.build(it, byId, nutrition.calculate(it, byId))
            }
            Content(recipe, title, view)
        }
    }

    val state: StateFlow<DetailUiState> = combine(content, basis, picker) { c, b, p ->
        DetailUiState(loaded = true, recipe = c.recipe, parentTitle = c.parentTitle, nutrition = c.nutrition, basis = b, picker = p)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DetailUiState())

    private val eventChannel = Channel<DetailEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    /** Taking it out of the favorites offers Undo, as Forkcast does. */
    fun toggleFavorite() {
        val recipe = state.value.recipe ?: return
        viewModelScope.launch {
            recipes.setFavorite(recipe.id, !recipe.isFavorite)
            if (recipe.isFavorite) eventChannel.send(DetailEvent.Unfavorited(recipe.title))
        }
    }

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

    private data class Content(val recipe: Recipe?, val parentTitle: String?, val nutrition: NutritionView?)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val SEARCH_DEBOUNCE_MS = 250L
    }
}
