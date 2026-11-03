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
    /** Recipe JSON went to Imports. */
    val onImported: () -> Unit = {},
    val onFailed: () -> Unit = {},
)

/** "Open a file" in Add and Imports (IMP-14): a recipe file's checklist, or recipe JSON into Imports. */
@HiltViewModel
class RecipeFileOpenViewModel @Inject constructor(private val files: IncomingFiles) : ViewModel() {
    fun open(read: () -> InputStream?, nav: OpenFileNav) {
        viewModelScope.launch {
            when (val opened = files.open(read)) {
                is OpenedFile.RecipeFile -> nav.onRecipeFile(opened.name)
                is OpenedFile.Imported -> nav.onImported()
                OpenedFile.Unreadable -> nav.onFailed()
            }
        }
    }
}
