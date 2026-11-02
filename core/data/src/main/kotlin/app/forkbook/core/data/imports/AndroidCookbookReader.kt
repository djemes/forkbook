package app.forkbook.core.data.imports

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresExtension
import app.forkbook.core.model.CookbookLimits
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * A PDF's text, read on the phone (IMP-8, R5): Android's own page text on Android 15 and later, `PdfRendererPreV` on
 * Android 12–14 with a recent Google system update (S Extensions 13), and otherwise, or on a page with no text (a
 * scan), a picture of the page read by ML Kit's on-device text recognition. Page photos go to the same text
 * recognition. Nothing leaves the phone.
 */
@Singleton
class AndroidCookbookReader @Inject constructor() : CookbookReader {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun read(file: File, from: Int, max: Int): BookRead = withContext(Dispatchers.IO) {
        try {
            val (count, texts) = textLayer(file, from, max)
            if (count > CookbookLimits.MAX_PAGES) return@withContext BookRead.TooLarge
            // A scanned page has no text layer: a picture of it goes to text recognition.
            val scanned = texts.indices.filter { texts[it].count(Char::isLetter) < MIN_LETTERS }
            val read = if (scanned.isEmpty()) texts else withOcr(file, from, texts, scanned)
            BookRead.Pages(count, read)
        } catch (_: SecurityException) {
            BookRead.Locked
        } catch (_: IOException) {
            BookRead.Unreadable
        } catch (_: IllegalStateException) {
            BookRead.Unreadable
        }
    }

    /** The photo was stored upright with no EXIF ([CookbookFiles.savePhoto]), so it's read as it is. */
    override suspend fun readPhoto(file: File): String = withContext(Dispatchers.IO) {
        val bitmap = BitmapFactory.decodeFile(file.path) ?: return@withContext ""
        try {
            recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text
        } catch (_: com.google.mlkit.common.MlKitException) {
            ""
        } finally {
            bitmap.recycle()
        }
    }

    /** The page count, and each page's own text, empty where Android can't give it. */
    private fun textLayer(file: File, from: Int, max: Int): Pair<Int, List<String>> = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> platformText(file, from, max)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= PRE_V_EXTENSION ->
            preVText(file, from, max)
        else -> PdfRenderer(open(file)).use { pdf -> pdf.pageCount to List(pagesFrom(pdf.pageCount, from, max).count()) { "" } }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun platformText(file: File, from: Int, max: Int) = PdfRenderer(open(file)).use { pdf ->
        pdf.pageCount to pagesFrom(pdf.pageCount, from, max).map { i ->
            pdf.openPage(i).use { page -> page.textContents.joinToString("\n") { it.text } }
        }
    }

    @SuppressLint("NewApi") // Checked by the caller: S Extensions 13.
    @RequiresExtension(extension = Build.VERSION_CODES.S, version = PRE_V_EXTENSION)
    private fun preVText(file: File, from: Int, max: Int) = PdfRendererPreV(open(file)).use { pdf ->
        pdf.pageCount to pagesFrom(pdf.pageCount, from, max).map { i ->
            pdf.openPage(i).use { page -> page.textContents.joinToString("\n") { it.text } }
        }
    }

    private suspend fun withOcr(file: File, from: Int, texts: List<String>, scanned: List<Int>): List<String> {
        val out = texts.toMutableList()
        PdfRenderer(open(file)).use { pdf ->
            for (i in scanned) {
                val bitmap = pdf.openPage(from + i).use { page ->
                    val scale = OCR_WIDTH.toFloat() / page.width
                    val height = (page.height * scale).roundToInt().coerceIn(1, MAX_OCR_HEIGHT)
                    Bitmap.createBitmap(OCR_WIDTH, height, Bitmap.Config.ARGB_8888).also {
                        // A page draws onto transparent: white behind it, like paper.
                        it.eraseColor(Color.WHITE)
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
                try {
                    out[i] = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text
                } catch (_: com.google.mlkit.common.MlKitException) {
                    out[i] = ""
                } finally {
                    bitmap.recycle()
                }
            }
        }
        return out
    }

    private fun open(file: File): ParcelFileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)

    private fun pagesFrom(count: Int, from: Int, max: Int) = from until minOf(count, from + max)

    private companion object {
        const val PRE_V_EXTENSION = 13
        const val MIN_LETTERS = 20

        /** About 200 dpi for an A4 page: enough for text recognition, and a bitmap of about 15 MB. */
        const val OCR_WIDTH = 1654
        const val MAX_OCR_HEIGHT = 4000
    }
}
