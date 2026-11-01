package app.forkbook.ui.detail

import androidx.lifecycle.SavedStateHandle
import app.forkbook.core.data.recipe.CookingRecord
import app.forkbook.core.domain.units.ServingScale
import app.forkbook.core.model.Recipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The recipe page's servings (Phase 4.6): what the slider says, in saved state so it survives rotation, and "Save as
 * default servings". Leaving the page forgets the slider; a saved default stays with the recipe.
 */
class PageServings(
    private val savedState: SavedStateHandle,
    private val scope: CoroutineScope,
    private val record: CookingRecord,
    /** The recipe on the page and the number it shows. */
    private val current: () -> Pair<Recipe?, Double>,
    private val onSaved: suspend (Double) -> Unit,
) {
    /** Null until the slider moves: the page then shows where the recipe opens. */
    val chosen: StateFlow<Double?> = savedState.getStateFlow(KEY, null)

    fun set(value: Double) {
        savedState[KEY] = value.coerceIn(ServingScale.MIN, ServingScale.MAX)
    }

    /** The page and cooking mode open here from now on; the recipe's own number clears it. Only the preference is written (rule 13). */
    fun saveDefault() = scope.launch {
        val (recipe, servings) = current()
        if (recipe == null) return@launch
        record.setPreferredServings(recipe.id, servings.takeIf { it != recipe.servings })
        onSaved(servings)
    }

    private companion object {
        const val KEY = "servings"
    }
}
