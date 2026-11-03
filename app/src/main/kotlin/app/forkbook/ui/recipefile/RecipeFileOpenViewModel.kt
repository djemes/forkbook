package app.forkbook.ui.recipefile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.io.InputStream
import javax.inject.Inject

/** Add › Open a recipe file (IMP-14): keeps a copy of the picked file, then its checklist opens. */
@HiltViewModel
class RecipeFileOpenViewModel @Inject constructor(private val intake: RecipeFileIntake) : ViewModel() {
    fun keep(open: () -> InputStream?, onKept: (String) -> Unit, onFailed: () -> Unit) {
        viewModelScope.launch {
            val name = intake.keep(open)
            if (name != null) onKept(name) else onFailed()
        }
    }
}
