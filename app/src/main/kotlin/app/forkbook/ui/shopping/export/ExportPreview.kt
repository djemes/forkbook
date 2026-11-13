package app.forkbook.ui.shopping.export

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.forkbook.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.IOException

/**
 * Forkcast's `ReportPreview`: the made PDF full screen, its pages, with Save, Share and Print. Closing it deletes the
 * file. [pages] is null when the file can't be drawn here (tests, where Robolectric has no PdfRenderer).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportPreview(
    ready: ExportStep.Ready,
    snackbar: SnackbarHostState,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onPrint: () -> Unit,
    onClose: () -> Unit,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(R.string.shopping_export_title)) },
                        navigationIcon = {
                            IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.shopping_export_close)) }
                        },
                    )
                },
                bottomBar = { PreviewActions(onSave, onShare, onPrint) },
                snackbarHost = { SnackbarHost(snackbar) },
            ) { padding -> PdfPreview(ready, Modifier.padding(padding)) }
        }
    }
}

@Composable
private fun PreviewActions(onSave: () -> Unit, onShare: () -> Unit, onPrint: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onSave, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.shopping_export_save)) }
            OutlinedButton(onClick = onShare, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.shopping_export_share)) }
            OutlinedButton(onClick = onPrint, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.shopping_export_print)) }
        }
    }
}

/** The pages, drawn as they scroll into view. */
@Composable
private fun PdfPreview(ready: ExportStep.Ready, modifier: Modifier) {
    val pages = remember(ready.path) { PdfPages.open(ready.file) }
    DisposableEffect(pages) { onDispose { pages?.close() } }
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
        val widthPx = with(LocalDensity.current) { (maxWidth - 32.dp).roundToPx() }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(ready.date, style = MaterialTheme.typography.titleMedium)
                    Text(pluralStringResource(R.plurals.shopping_export_items, ready.items, ready.items), style = MaterialTheme.typography.bodyMedium)
                    Text(pluralStringResource(R.plurals.shopping_export_pages, ready.pages, ready.pages), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (pages == null) {
                item { Text(stringResource(R.string.shopping_export_no_preview), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                items((0 until pages.count).toList()) { i -> PdfPage(pages, i, widthPx, ready.paperRatio) }
            }
        }
    }
}

@Composable
private fun PdfPage(pages: PdfPages, index: Int, widthPx: Int, ratio: Float) {
    val bitmap by produceState<ImageBitmap?>(null, pages, index, widthPx) { value = pages.render(index, widthPx)?.asImageBitmap() }
    val label = stringResource(R.string.shopping_export_page_of, index + 1, pages.count)
    Surface(
        Modifier.fillMaxWidth().aspectRatio(ratio).border(1.dp, MaterialTheme.colorScheme.outlineVariant).semantics { contentDescription = label },
        color = androidx.compose.ui.graphics.Color.White,
    ) {
        bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
    }
}

/** Android's own PdfRenderer over the made file; one page at a time (it isn't thread-safe). */
private class PdfPages private constructor(private val fd: ParcelFileDescriptor, private val renderer: PdfRenderer) : Closeable {
    private val lock = Any()
    private var closed = false
    val count: Int = renderer.pageCount

    suspend fun render(index: Int, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (closed || widthPx <= 0) return@synchronized null
            val page = renderer.openPage(index)
            try {
                val bitmap = Bitmap.createBitmap(widthPx, (widthPx.toLong() * page.height / page.width).toInt(), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            } finally {
                page.close()
            }
        }
    }

    override fun close() = synchronized(lock) {
        if (!closed) {
            closed = true
            renderer.close()
            fd.close()
        }
    }

    companion object {
        /** Null when the file can't be read (it was deleted, the PDF is damaged, or there's no renderer). */
        @Suppress("SwallowedException", "TooGenericExceptionCaught")
        fun open(file: File): PdfPages? = try {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                PdfPages(fd, PdfRenderer(fd))
            } catch (e: IOException) {
                fd.close()
                throw e
            }
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        } catch (e: RuntimeException) { // Robolectric's renderer.
            null
        }
    }
}
