package app.forkbook.ui.photos

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.imports.ImportIntake
import app.forkbook.core.model.CookbookLimits
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

enum class PhotoStep { CAPTURE, DETAILS }

/** Cookbook page photos (IMP-8), Forkcast's photo meal flow: the camera, then the cookbook's name and Read pages. */
data class CookbookPhotosUiState(
    val step: PhotoStep = PhotoStep.CAPTURE,
    val photos: List<Uri> = emptyList(),
    val bookTitle: String = "",
    /** Cookbooks already in the library, to pick from instead of typing. */
    val recentBooks: List<String> = emptyList(),
    val submitting: Boolean = false,
    /** A photo couldn't be read (not a picture, or too large); cleared when the photos change. */
    val photoUnreadable: Boolean = false,
) {
    val canAddPhoto: Boolean get() = photos.size < MAX_PHOTOS
    val canRead: Boolean get() = photos.isNotEmpty() && !submitting

    companion object {
        const val MAX_PHOTOS = CookbookLimits.MAX_PHOTOS
    }
}

sealed interface CookbookPhotosEvent {
    data class AddPhotos(val uris: List<Uri>) : CookbookPhotosEvent
    data class RemovePhoto(val index: Int) : CookbookPhotosEvent
    data object Next : CookbookPhotosEvent
    data object BackToCamera : CookbookPhotosEvent
    data class SetBookTitle(val title: String) : CookbookPhotosEvent
    data object Read : CookbookPhotosEvent
}

sealed interface CookbookPhotosEffect {
    data object Queued : CookbookPhotosEffect
}

@HiltViewModel
class CookbookPhotosViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val intake: ImportIntake,
) : ViewModel() {
    private val mutable = MutableStateFlow(CookbookPhotosUiState())
    val state: StateFlow<CookbookPhotosUiState> = mutable.asStateFlow()

    private val effects = Channel<CookbookPhotosEffect>(Channel.BUFFERED)
    val effect: Flow<CookbookPhotosEffect> = effects.receiveAsFlow()

    init {
        viewModelScope.launch { mutable.update { it.copy(recentBooks = intake.recentBooks()) } }
    }

    fun onEvent(event: CookbookPhotosEvent) {
        when (event) {
            is CookbookPhotosEvent.AddPhotos ->
                mutable.update { it.copy(photos = (it.photos + event.uris).take(CookbookPhotosUiState.MAX_PHOTOS), photoUnreadable = false) }
            is CookbookPhotosEvent.RemovePhoto -> mutable.update { s ->
                s.photos.getOrNull(event.index)?.let(::deleteCapture)
                s.copy(photos = s.photos.filterIndexed { i, _ -> i != event.index }, photoUnreadable = false)
            }
            CookbookPhotosEvent.Next -> mutable.update { if (it.photos.isNotEmpty()) it.copy(step = PhotoStep.DETAILS) else it }
            CookbookPhotosEvent.BackToCamera -> mutable.update { it.copy(step = PhotoStep.CAPTURE) }
            is CookbookPhotosEvent.SetBookTitle -> mutable.update { it.copy(bookTitle = event.title.take(MAX_TITLE)) }
            CookbookPhotosEvent.Read -> read()
        }
    }

    private fun read() {
        val s = mutable.value
        if (!s.canRead) return
        mutable.update { it.copy(submitting = true) }
        viewModelScope.launch {
            val resolver = context.contentResolver
            val id = intake.addPhotos(s.bookTitle, s.photos.map { uri -> { resolver.openInputStream(uri) } }, strict = true)
            if (id == null) {
                mutable.update { it.copy(submitting = false, photoUnreadable = true) }
                return@launch
            }
            // Camera shots were stored again (upright, EXIF-free) in app storage; the originals go.
            s.photos.forEach(::deleteCapture)
            mutable.update { it.copy(photos = emptyList()) }
            effects.send(CookbookPhotosEffect.Queued)
        }
    }

    /** Camera shots left behind when the screen closes without reading them. */
    override fun onCleared() {
        mutable.value.photos.forEach(::deleteCapture)
    }

    /** Only the camera's own shots, in the cache; a gallery photo is the user's. */
    private fun deleteCapture(uri: Uri) {
        if (uri.scheme != "file") return
        val file = uri.path?.let(::File) ?: return
        if (file.parentFile?.name == CAPTURE_DIR) file.delete()
    }

    private companion object {
        const val MAX_TITLE = 120
    }
}

/** Camera shots wait here, in the cache, until Read pages stores them. */
const val CAPTURE_DIR = "photo-capture"
