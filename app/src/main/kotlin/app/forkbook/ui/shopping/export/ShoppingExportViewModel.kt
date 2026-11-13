package app.forkbook.ui.shopping.export

import android.content.Context
import android.content.res.Resources
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.domain.shopping.ShoppingListModel
import app.forkbook.ui.backup.DocumentIo
import app.forkbook.ui.share.PaperSize
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject
import kotlin.concurrent.thread

/** Where the PDF is: being made, or made once and shown for Save, Share and Print. */
sealed interface ExportStep {
    data object Working : ExportStep

    data class Ready(
        val path: String,
        /** The suggested name for Save. */
        val name: String,
        val date: String,
        val items: Int,
        val pages: Int,
        val paper: PaperSize,
    ) : ExportStep {
        val file: File get() = File(path)
        val paperRatio: Float get() = paper.width.toFloat() / paper.height
    }
}

/** The text export, waiting to be handed to Android's share sheet. */
data class TextShare(val text: String, val subject: String)

data class ExportUiState(
    val step: ExportStep? = null,
    val text: TextShare? = null,
    /** "Shopping list saved", "Couldn't save the file" or "Couldn't make the PDF", until shown. */
    @param:StringRes val notice: Int? = null,
)

/**
 * The shopping list's Export (Phase 8.17, §8), Forkcast's meal report flow: the PDF is written once into the cache, off
 * the main thread, then saved, shared or printed from its preview; the text goes straight to the share sheet.
 */
@HiltViewModel
class ShoppingExportViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val documents: DocumentIo,
) : ViewModel() {
    private val mutable = MutableStateFlow(ExportUiState())
    val state: StateFlow<ExportUiState> = mutable.asStateFlow()
    private var job: Job? = null

    /** [res] is the screen's, so the export is in the app's language. A failure is said, never logged. */
    fun export(list: ShoppingListModel, options: ExportOptions, res: Resources, date: LocalDate = LocalDate.now()) {
        val content = ShoppingExport.content(list, options, res, date)
        if (options.format == ExportFormat.TEXT) {
            mutable.update { it.copy(text = TextShare(ShoppingExport.text(content, res), content.title)) }
            return
        }
        job?.cancel()
        mutable.update { it.copy(step = ExportStep.Working) }
        val locale = res.configuration.locales[0]
        val paper = PaperSize.forCountry(locale.country)
        val labels = ShoppingPdfLabels(res.getString(R.string.share_pdf_made_with)) { res.getString(R.string.shopping_export_page, it) }
        val name = ShoppingExport.fileName(date, ExportFormat.PDF, res)
        job = viewModelScope.launch {
            val ready = try {
                withContext(Dispatchers.IO) {
                    val file = ExportCache.newFile(context, name)
                    val pdf = ShoppingPdf(labels, paper, locale)
                    val pages = file.outputStream().buffered().use { pdf.write(content, it) }
                    ExportStep.Ready(file.path, name, content.date, content.count, pages, paper)
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable + Dispatchers.IO) { ExportCache.clear(context) }
                throw e
            } catch (_: IOException) {
                null
            }
            if (ready == null) {
                discard()
                mutable.update { it.copy(step = null, notice = R.string.shopping_export_failed) }
            } else {
                mutable.update { it.copy(step = ready) }
            }
        }
    }

    fun textHandedOver() = mutable.update { it.copy(text = null) }

    fun cancel() {
        job?.cancel()
        job = null
        mutable.update { it.copy(step = null) }
    }

    /** The preview closed: the file goes (an app it was shared with has had it since Share). */
    fun close() {
        cancel()
        discard()
    }

    /** The picker returned [uri] (null = canceled): a copy of the made file goes there. */
    fun saveTo(uri: Uri?) {
        val ready = mutable.value.step as? ExportStep.Ready ?: return
        if (uri == null) return
        viewModelScope.launch {
            val notice = try {
                documents.writeStream(uri) { out -> ready.file.inputStream().use { it.copyTo(out) } }
                R.string.shopping_export_saved
            } catch (_: IOException) {
                R.string.backup_save_failed
            } catch (_: SecurityException) {
                R.string.backup_save_failed
            }
            mutable.update { it.copy(notice = notice) }
        }
    }

    fun noticeShown() = mutable.update { it.copy(notice = null) }

    private fun discard() {
        viewModelScope.launch(Dispatchers.IO) { ExportCache.clear(context) }
    }

    override fun onCleared() {
        // Leaving the shopping list: the scope is gone, so a plain thread deletes the file.
        thread { ExportCache.clear(context) }
    }
}
