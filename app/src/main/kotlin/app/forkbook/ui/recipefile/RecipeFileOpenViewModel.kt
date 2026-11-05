package app.forkbook.ui.recipefile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.io.InputStream
import javax.inject.Inject

/** Where an opened file leads. */
data class OpenFileNav(
    /** A recipe file's checklist, for the copy kept under this name. */
    val onRecipeFile: (String) -> Unit = {},
    /** Text went to Imports. */
    val onImported: () -> Unit = {},
    val onFailed: () -> Unit = {},
)

/** "Open a file" in Add and Imports (IMP-14), and Paste text: the checklist for a file or several recipes, else Imports. */
@HiltViewModel
class RecipeFileOpenViewModel @Inject constructor(private val files: IncomingFiles) : ViewModel() {
    fun open(read: () -> InputStream?, nav: OpenFileNav) {
        viewModelScope.launch { go(files.open(read), nav) }
    }

    fun openText(text: String, nav: OpenFileNav) {
        viewModelScope.launch { go(files.openText(text), nav) }
    }

    private fun go(opened: OpenedFile, nav: OpenFileNav) = when (opened) {
        is OpenedFile.RecipeFile -> nav.onRecipeFile(opened.name)
        is OpenedFile.Imported -> nav.onImported()
        OpenedFile.Unreadable -> nav.onFailed()
    }
}
