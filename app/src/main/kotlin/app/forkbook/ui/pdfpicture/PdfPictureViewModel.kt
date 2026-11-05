package app.forkbook.ui.pdfpicture

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.core.data.image.CoverImageStore
import app.forkbook.core.data.imports.CookbookFiles
import app.forkbook.core.data.imports.PdfBook
import app.forkbook.core.data.imports.PdfBooks
import app.forkbook.core.data.imports.PdfOpened
import app.forkbook.core.importer.PageBox
import app.forkbook.core.importer.PagePicture
import app.forkbook.core.importer.PdfPageContent
import app.forkbook.core.importer.PdfPictures
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.concurrent.thread

/** One page of the PDF on the picker: a small drawing of it and the pictures on it, once they're read. */
data class PickerPage(val number: Int, val image: File? = null, val pictures: List<PickerPicture> = emptyList(), val ready: Boolean = false)

data class PickerPicture(val picture: PagePicture, val thumb: File)

/** A page drawn large enough to crop from: [width] × [height] pixels, and the part to keep, from the page's top left. */
data class CropPage(val number: Int, val image: File, val width: Int, val height: Int, val box: PageBox)

data class PdfPictureState(
    val loaded: Boolean = false,
    /** The PDF is gone or can't be opened. */
    val gone: Boolean = false,
    val pageCount: Int = 0,
    val pages: List<PickerPage> = emptyList(),
    val working: Boolean = false,
    val crop: CropPage? = null,
) {
    val canGoEarlier: Boolean get() = (pages.firstOrNull()?.number ?: 1) > 1
    val canGoLater: Boolean get() = (pages.lastOrNull()?.number ?: pageCount) < pageCount
}

sealed interface PdfPictureEvent {
    /** The picture is saved as a cover: its stored path. */
    data class Chosen(val coverPath: String) : PdfPictureEvent

    data object Failed : PdfPictureEvent
}

/**
 * Choosing a recipe's picture from the PDF kept for it (Phase 8.11): the pictures on its page and the pages beside it,
 * more pages on request, and a crop from any page. What's chosen is saved like any cover: scaled and re-encoded.
 */
@HiltViewModel(assistedFactory = PdfPictureViewModel.Factory::class)
class PdfPictureViewModel @AssistedInject constructor(
    @Assisted private val source: String,
    @Assisted private val page: Int,
    @param:ApplicationContext context: Context,
    private val books: CookbookFiles,
    private val pdfs: PdfBooks,
    private val covers: CoverImageStore,
) : ViewModel() {
    private val mutable = MutableStateFlow(PdfPictureState())
    val state: StateFlow<PdfPictureState> = mutable.asStateFlow()
    private val eventChannel = Channel<PdfPictureEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    private val dir = File(context.cacheDir, "$DIR/$source")
    private var book: PdfBook? = null

    init {
        viewModelScope.launch {
            val opened = books.pictureSource(source)?.let { pdfs.open(it) }
            val ok = opened as? PdfOpened.Ok
            if (ok == null) {
                mutable.value = PdfPictureState(loaded = true, gone = true)
                return@launch
            }
            book = ok.book
            val count = ok.book.pageCount
            val first = (page - 1).coerceIn(1, count)
            val last = (page + 1).coerceIn(1, count)
            mutable.value = PdfPictureState(loaded = true, pageCount = count, pages = (first..last).map { PickerPage(it) })
            load(first..last)
        }
    }

    fun earlier() {
        val first = mutable.value.pages.firstOrNull()?.number ?: return
        val pages = (first - MORE).coerceAtLeast(1) until first
        if (pages.isEmpty()) return
        mutable.update { s -> s.copy(pages = pages.map { PickerPage(it) } + s.pages) }
        viewModelScope.launch { load(pages) }
    }

    fun later() {
        val s = mutable.value
        val last = s.pages.lastOrNull()?.number ?: return
        val pages = last + 1..(last + MORE).coerceAtMost(s.pageCount)
        if (pages.isEmpty()) return
        mutable.update { it.copy(pages = it.pages + pages.map { n -> PickerPage(n) }) }
        viewModelScope.launch { load(pages) }
    }

    fun use(number: Int, picture: PagePicture) = save { it.picture(number, picture) }

    /** The page drawn large, with the frame on its largest picture, or most of the page when it has none. */
    fun openCrop(number: Int) {
        val pdf = book ?: return
        if (mutable.value.working) return
        mutable.update { it.copy(working = true) }
        viewModelScope.launch {
            val crop = withContext(Dispatchers.IO) {
                val bitmap = pdf.render(number, CROP_EDGE) ?: return@withContext null
                val file = write(bitmap, "crop-$number")
                val largest = PdfPictures.usable(PdfPageContent(number, pdf.pictures(number), "")).firstOrNull()?.box
                CropPage(number, file, bitmap.width, bitmap.height, largest ?: START).also { bitmap.recycle() }
            }
            mutable.update { it.copy(working = false, crop = crop) }
            if (crop == null) eventChannel.send(PdfPictureEvent.Failed)
        }
    }

    fun moveCrop(box: PageBox) = mutable.update { s -> s.copy(crop = s.crop?.copy(box = box)) }

    fun closeCrop() = mutable.update { it.copy(crop = null) }

    fun useCrop() {
        val crop = mutable.value.crop ?: return
        save { it.crop(crop.number, crop.box) }
    }

    private fun save(bytes: (PdfBook) -> ByteArray?) {
        val pdf = book ?: return
        if (mutable.value.working) return
        mutable.update { it.copy(working = true) }
        viewModelScope.launch {
            val path = try {
                withContext(Dispatchers.IO) { bytes(pdf) }?.let { covers.importBytes(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                // ImageDecoder throws several kinds for a picture it can't read.
                null
            }
            mutable.update { it.copy(working = false) }
            eventChannel.send(if (path != null) PdfPictureEvent.Chosen(path) else PdfPictureEvent.Failed)
        }
    }

    /** Each page's drawing and its pictures' thumbnails, one page after another. */
    private suspend fun load(numbers: IntRange) {
        val pdf = book ?: return
        for (n in numbers) {
            val loaded = withContext(Dispatchers.IO) {
                val image = pdf.render(n, THUMB_EDGE)?.let { bitmap -> write(bitmap, "page-$n").also { bitmap.recycle() } }
                val pictures = PdfPictures.usable(PdfPageContent(n, pdf.pictures(n), "")).take(MAX_PICTURES).mapNotNull { p ->
                    pdf.crop(n, p.box, THUMB_EDGE)?.let { bytes -> PickerPicture(p, File(dir.apply { mkdirs() }, "picture-$n-${p.index}.jpg").apply { writeBytes(bytes) }) }
                }
                PickerPage(n, image, pictures, ready = true)
            }
            mutable.update { s -> s.copy(pages = s.pages.map { if (it.number == n) loaded else it }) }
        }
    }

    private fun write(bitmap: Bitmap, name: String): File = File(dir.apply { mkdirs() }, "$name.jpg").apply {
        outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
    }

    override fun onCleared() {
        val pdf = book
        book = null
        // A page may still be drawing; closing waits for it, so not on the main thread.
        thread(name = "pdf-picture-close") {
            pdf?.close()
            dir.deleteRecursively()
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(source: String, page: Int): PdfPictureViewModel
    }

    private companion object {
        const val DIR = "pdf-picker"
        const val THUMB_EDGE = 480
        const val CROP_EDGE = 1600
        const val MORE = 2
        const val MAX_PICTURES = 12
        const val JPEG_QUALITY = 85
        val START = PageBox(0.1f, 0.1f, 0.9f, 0.9f)
    }
}
