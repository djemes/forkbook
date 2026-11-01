package app.forkbook.ui.library

import app.forkbook.core.data.recipe.RecipeRepository
import app.forkbook.core.model.Recipe
import app.forkbook.core.model.RecipeSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the Library's snackbars can still take back (LIB-2, LIB-10). */
class LibraryUndo(private val recipes: RecipeRepository, private val scope: CoroutineScope) {
    private val deletedRecipes = MutableStateFlow<List<Recipe>>(emptyList())
    private val unfavoritedRecipes = MutableStateFlow<List<RecipeSummary>>(emptyList())

    val deleted: StateFlow<List<Recipe>> = deletedRecipes.asStateFlow()
    val unfavorited: StateFlow<List<RecipeSummary>> = unfavoritedRecipes.asStateFlow()

    /** Deletes now and offers Undo. A second delete ends the first one's Undo. */
    fun delete(ids: List<String>) {
        scope.launch {
            deletedRecipes.value.forEach { recipes.forget(it) }
            deletedRecipes.value = ids.mapNotNull { recipes.delete(it) }
        }
    }

    fun undoDelete() {
        scope.launch {
            val snapshots = deletedRecipes.value
            deletedRecipes.value = emptyList()
            snapshots.forEach { recipes.restore(it) }
        }
    }

    /** The Undo snackbar went away without Undo. */
    fun undoExpired() {
        scope.launch {
            val snapshots = deletedRecipes.value
            deletedRecipes.value = emptyList()
            snapshots.forEach { recipes.forget(it) }
        }
    }

    fun unfavorite(picked: List<RecipeSummary>) {
        scope.launch {
            picked.forEach { recipes.setFavorite(it.id, false) }
            unfavoritedRecipes.value = picked
        }
    }

    fun undoUnfavorite() {
        scope.launch {
            val picked = unfavoritedRecipes.value
            unfavoritedRecipes.value = emptyList()
            picked.forEach { recipes.setFavorite(it.id, true) }
        }
    }

    fun unfavoriteExpired() {
        unfavoritedRecipes.value = emptyList()
    }
}
