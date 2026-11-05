package app.forkbook.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.data.settings.DevicePrefs
import app.forkbook.core.domain.ingredient.HeadingLines
import app.forkbook.core.model.Ingredient
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The heading hint on a recipe page (Phase 8.8): the first ingredient line that reads like a group's heading and wasn't
 * kept as a line on this phone. "Keep" is remembered on this phone only, like Forkbook's other dismissed prompts.
 */
@HiltViewModel(assistedFactory = HeadingHintViewModel.Factory::class)
class HeadingHintViewModel @AssistedInject constructor(
    @Assisted private val recipeId: String,
    private val recipes: RecipeRepository,
    private val prefs: DevicePrefs,
) : ViewModel() {

    val hint: StateFlow<Ingredient?> = combine(recipes.observeRecipe(recipeId), prefs.state.map { it.keptHeadings }) { recipe, kept ->
        recipe?.let { r -> HeadingLines.candidates(r.ingredients).firstOrNull { key(it) !in kept } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** "Make it a group": the line goes, and the lines after it in its group are a group under its name. */
    fun makeGroup() {
        val line = hint.value ?: return
        viewModelScope.launch {
            val recipe = recipes.get(recipeId) ?: return@launch
            recipes.save(recipe.copy(ingredients = HeadingLines.makeSection(recipe.ingredients, line.id)))
        }
    }

    /** "Keep": it stays a line, and the hint doesn't ask about it again. */
    fun keep() {
        val line = hint.value ?: return
        prefs.update { it.copy(keptHeadings = it.keptHeadings + key(line)) }
    }

    private fun key(line: Ingredient) = "$recipeId/${line.id}"

    @AssistedFactory
    interface Factory {
        fun create(recipeId: String): HeadingHintViewModel
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
