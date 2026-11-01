package app.forkbook.ui.detail

import app.forkbook.core.data.recipe.CookingRecord
import app.forkbook.core.domain.units.ServingScale
import app.forkbook.core.model.Recipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The recipe page's servings (Phase 4.6): what the slider says, and "Save as default servings". Leaving the page
 * forgets the slider; a saved default stays with the recipe. The route keeps the number in `rememberSaveable` and
 * hands it back after process death, because a `SavedStateHandle` can't be injected into this assisted view model
 * (planning/TECHNICAL_DECISIONS.md, 2026-11-01).
 */
class PageServings(
    private val scope: CoroutineScope,
    private val record: CookingRecord,
    /** The recipe on the page and the number it shows. */
    private val current: () -> Pair<Recipe?, Double>,
    private val onSaved: suspend (Double) -> Unit,
) {
    private val picked = MutableStateFlow<Double?>(null)

    /** Null until the slider moves: the page then shows where the recipe opens. */
    val chosen: StateFlow<Double?> = picked.asStateFlow()

    fun set(value: Double) {
        picked.value = value.coerceIn(ServingScale.MIN, ServingScale.MAX)
    }

    /** The page and cooking mode open here from now on; the recipe's own number clears it. Only the preference is written (rule 13). */
    fun saveDefault() = scope.launch {
        val (recipe, servings) = current()
        if (recipe == null) return@launch
        record.setPreferredServings(recipe.id, servings.takeIf { it != recipe.servings })
        onSaved(servings)
    }
}
