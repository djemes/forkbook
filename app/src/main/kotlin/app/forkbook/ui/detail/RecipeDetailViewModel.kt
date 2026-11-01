package app.forkbook.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.model.Origin
import app.forkbook.core.model.Recipe
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DetailUiState(
    val loaded: Boolean = false,
    val recipe: Recipe? = null,
    /** Title of the recipe this one was adapted from, for the badge (LIB-3). */
    val parentTitle: String? = null,
)

sealed interface DetailEvent {
    data class Duplicated(val id: String) : DetailEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = RecipeDetailViewModel.Factory::class)
class RecipeDetailViewModel @AssistedInject constructor(
    @Assisted private val recipeId: String,
    private val recipes: RecipeRepository,
) : ViewModel() {

    val state: StateFlow<DetailUiState> = recipes.observeRecipe(recipeId).flatMapLatest { recipe ->
        val parentId = recipe?.parentRecipeId?.takeIf { recipe.origin == Origin.AI_ADAPTED }
        val parentTitle = parentId?.let { id -> recipes.observeRecipe(id).map { it?.title } } ?: flowOf(null)
        parentTitle.map { DetailUiState(loaded = true, recipe = recipe, parentTitle = it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DetailUiState())

    private val eventChannel = Channel<DetailEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    fun toggleFavorite() {
        val recipe = state.value.recipe ?: return
        viewModelScope.launch { recipes.setFavorite(recipe.id, !recipe.isFavorite) }
    }

    /** [copyTitle] makes the copy's title from the original's, from a string resource. */
    fun duplicate(copyTitle: (String) -> String) = viewModelScope.launch {
        recipes.duplicate(recipeId, copyTitle)?.let { eventChannel.send(DetailEvent.Duplicated(it)) }
    }

    @AssistedFactory
    interface Factory {
        fun create(recipeId: String): RecipeDetailViewModel
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
