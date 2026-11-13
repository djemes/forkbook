package app.forkbook.ui.shopping.export

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import app.forkbook.ShareActivity
import app.forkbook.ui.backup.BackupShares
import app.forkbook.ui.share.PaperSize
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Forkcast's `ReportCache`: the exported PDF, once, in the app's cache (`cache/export/`, never in Android's backup).
 * Save copies it, Share hands it out read-only through the FileProvider, Print sends it to Android's print dialog. It's
 * deleted when the preview closes, and anything left over (the app was closed meanwhile) when the app starts.
 */
object ExportCache {
    private const val DIR = "export"

    private fun dir(context: Context) = File(context.cacheDir, DIR)

    /** An empty file named [name]; any earlier export is deleted first. */
    fun newFile(context: Context, name: String): File {
        val dir = dir(context)
        dir.deleteRecursively()
        if (!dir.mkdirs()) throw IOException("export folder")
        return File(dir, name)
    }

    fun clear(context: Context) {
        dir(context).deleteRecursively()
    }

    fun uri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + BackupShares.AUTHORITY_SUFFIX, file)
}

/** Forkcast's `ReportOutput`: Share and Print for the made file, and Share for the text export. */
object ExportOutput {
    /** The share sheet, with read-only access to this one file. */
    fun share(context: Context, file: File, format: ExportFormat, chooserTitle: String) {
        val uri = ExportCache.uri(context, file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(format.mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri)
        context.startActivity(Intent.createChooser(send, chooserTitle))
    }

    /** The text export, straight to a messaging app: no file. Forkbook's own share target (recipe text) isn't offered. */
    fun shareText(context: Context, text: String, subject: String, chooserTitle: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType(ExportFormat.TEXT.mimeType)
            .putExtra(Intent.EXTRA_TEXT, text)
            .putExtra(Intent.EXTRA_SUBJECT, subject)
        val chooser = Intent.createChooser(send, chooserTitle)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, ShareActivity::class.java)))
        context.startActivity(chooser)
    }

    /** Android's print dialog (which also offers "Save as PDF"); [context] must be the activity. */
    fun print(context: Context, file: File, jobName: String, paper: PaperSize) {
        val manager = context.getSystemService(PrintManager::class.java) ?: return
        val media = if (paper == PaperSize.LETTER) PrintAttributes.MediaSize.NA_LETTER else PrintAttributes.MediaSize.ISO_A4
        manager.print(jobName, PdfFileAdapter(file), PrintAttributes.Builder().setMediaSize(media).build())
    }
}

/** Prints a finished PDF as it is: the print service asks for all pages and gets the file. */
private class PdfFileAdapter(private val file: File) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) return callback.onLayoutCancelled()
        val info = PrintDocumentInfo.Builder(file.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build()
        callback.onLayoutFinished(info, oldAttributes != newAttributes)
    }

    override fun onWrite(pages: Array<out PageRange>, destination: ParcelFileDescriptor, cancellationSignal: CancellationSignal?, callback: WriteResultCallback) {
        try {
            file.inputStream().use { input -> FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) } }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: IOException) {
            callback.onWriteFailed(e.message)
        }
    }
}
