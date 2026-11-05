package app.forkbook.ui.recipefile

import android.content.res.Resources
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.imports.AddedRecipes
import app.forkbook.core.data.imports.RecipeBundles
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Undo for a checklist's Add (Phase 8.8): everything that tap brought in goes again. */
@HiltViewModel
class AddedUndoViewModel @Inject constructor(private val bundles: RecipeBundles) : ViewModel() {
    fun undo(added: AddedRecipes) {
        viewModelScope.launch { withContext(NonCancellable) { bundles.undo(added) } }
    }
}

/**
 * "Added 24 recipes. 3 need review." with Undo, where a checklist's Add lands: the Library, or Imports when some wait
 * for review there. [encoded] is [AddedRecipes.encode]; [onHandled] clears it so it shows once.
 */
@Composable
fun AddedSnackbar(encoded: String?, onHandled: () -> Unit, snackbar: SnackbarHostState, undo: AddedUndoViewModel = hiltViewModel()) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(encoded) {
        val added = AddedRecipes.decode(encoded) ?: return@LaunchedEffect
        onHandled()
        // Not in this effect: clearing the key ends it, and the snackbar with it.
        scope.launch {
            val result = snackbar.showSnackbar(
                message = addedMessage(resources, added),
                actionLabel = resources.getString(R.string.action_undo),
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) undo.undo(added)
        }
    }
}

/** What the snackbar says: how many went to the Library, and how many wait for review. */
fun addedMessage(resources: Resources, added: AddedRecipes): String {
    val count = added.recipeIds.size
    val review = added.reviewIds.size
    return when {
        review == 0 -> resources.getQuantityString(R.plurals.recipe_file_added, count, count)
        count == 0 -> resources.getQuantityString(R.plurals.bulk_only_review, review, review)
        else -> resources.getString(
            R.string.bulk_added_and_review,
            resources.getQuantityString(R.plurals.bulk_added, count, count),
            resources.getQuantityString(R.plurals.bulk_review, review, review),
        )
    }
}
