package app.forkbook.core.data.imports

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.forkbook.core.domain.ImageSizing
import app.forkbook.core.importer.PageBox
import app.forkbook.core.importer.PagePicture
import app.forkbook.core.importer.PdfPictures
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.contentstream.operator.state.SetGraphicsStateParameters
import com.tom_roush.pdfbox.contentstream.operator.state.SetMatrix
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * A PDF opened to take recipe pictures from (Phase 8.11), pages counted from 1. Its calls block: make them off the main
 * thread. One at a time; it's closed when done.
 */
interface PdfBook : Closeable {
    val pageCount: Int

    /** The pictures drawn on page [number], in drawing order; none for a page that can't be read. */
    fun pictures(number: Int): List<PagePicture>

    /** Page [number]'s text, empty when it has none (a scan) or can't be read. */
    fun text(number: Int): String

    /**
     * A picture as a cover's bytes: the JPEG as the PDF stores it, when it shows as it is stored, or else that part of
     * the page drawn. Null when neither works.
     */
    fun picture(number: Int, picture: PagePicture): ByteArray?

    /** The page drawn with its longer side [edge] pixels, on white like paper. Null when it can't be drawn. */
    fun render(number: Int, edge: Int): Bitmap?

    /** [box] of page [number] drawn with its longer side up to [edge] pixels, as JPEG bytes. */
    fun crop(number: Int, box: PageBox, edge: Int = ImageSizing.MAX_COVER_EDGE): ByteArray?
}

/** What opening a PDF came to. */
sealed interface PdfOpened {
    data class Ok(val book: PdfBook) : PdfOpened

    /** It needs a password to open. */
    data object Locked : PdfOpened

    data object Unreadable : PdfOpened
}

/** Opens PDFs: [AndroidPdfBooks] in the app, a stand-in in tests. */
fun interface PdfBooks {
    suspend fun open(file: File): PdfOpened
}

/**
 * PdfBox-Android finds a page's pictures and where they sit (Android's own PdfRenderer only draws pages), and reads
 * its text; PdfRenderer draws a page or part of one. Nothing leaves the phone. A PDF is untrusted: every failure is a
 * page with nothing on it, and the pictures found on one page are capped.
 */
@Singleton
class AndroidPdfBooks @Inject constructor(@param:ApplicationContext private val context: Context) : PdfBooks {
    private val ready by lazy { PDFBoxResourceLoader.init(context) }

    override suspend fun open(file: File): PdfOpened = withContext(Dispatchers.IO) {
        ready
        try {
            PdfOpened.Ok(AndroidPdfBook(file, PDDocument.load(file)))
        } catch (_: InvalidPasswordException) {
            PdfOpened.Locked
        } catch (_: IOException) {
            PdfOpened.Unreadable
        } catch (@Suppress("TooGenericExceptionCaught") _: RuntimeException) {
            // A broken file can throw anything from deep in the parser.
            PdfOpened.Unreadable
        }
    }
}

private class AndroidPdfBook(private val file: File, private val doc: PDDocument) : PdfBook {
    private val found = mutableMapOf<Int, List<Placed>>()
    private val texts = mutableMapOf<Int, String>()
    private var fd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    override val pageCount: Int = doc.numberOfPages

    @Synchronized
    override fun pictures(number: Int): List<PagePicture> = placed(number).map { it.picture }

    @Synchronized
    override fun text(number: Int): String = texts.getOrPut(number) {
        if (number !in 1..pageCount) return@getOrPut ""
        safely("") {
            PDFTextStripper().apply {
                startPage = number
                endPage = number
            }.getText(doc)
        }
    }

    @Synchronized
    override fun picture(number: Int, picture: PagePicture): ByteArray? {
        val placed = placed(number).firstOrNull { it.picture.index == picture.index } ?: return null
        val stored = if (placed.upright) safely(null) { storedJpeg(placed.image) } else null
        return stored ?: crop(number, placed.picture.box, min(max(picture.pixelWidth, picture.pixelHeight), ImageSizing.MAX_COVER_EDGE))
    }

    @Synchronized
    override fun render(number: Int, edge: Int): Bitmap? = draw(number, PageBox.WholePage, edge)

    @Synchronized
    override fun crop(number: Int, box: PageBox, edge: Int): ByteArray? {
        val bitmap = draw(number, box.onPage(), edge) ?: return null
        return try {
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    @Synchronized
    override fun close() {
        renderer?.close()
        fd?.close()
        doc.close()
    }

    private fun placed(number: Int): List<Placed> = found.getOrPut(number) {
        if (number !in 1..pageCount) return@getOrPut emptyList()
        safely(emptyList()) { PictureFinder(doc.getPage(number - 1)).find() }
    }

    /** The JPEG as stored, when it's one Android shows right: RGB or grey (a CMYK one comes out inverted) and readable. */
    private fun storedJpeg(image: PDImageXObject): ByteArray? {
        if (image.suffix != JPG || image.colorSpace.numberOfComponents !in RGB_OR_GREY) return null
        val bytes = image.stream.createInputStream(listOf(COSName.DCT_DECODE.name)).use { readAtMost(it, MAX_STORED_BYTES) } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return bytes.takeIf { bounds.outWidth > 0 && bounds.outHeight > 0 }
    }

    /** Part of a page, drawn by Android at up to [edge] pixels on its longer side and never past [MAX_SCALE]. */
    private fun draw(number: Int, box: PageBox, edge: Int): Bitmap? {
        if (number !in 1..pageCount || box.area <= 0f) return null
        return safely(null) {
            val pdf = renderer ?: PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).also { fd = it }).also { renderer = it }
            pdf.openPage(number - 1).use { page ->
                val width = box.width * page.width
                val height = box.height * page.height
                val scale = min(edge / max(width, height), MAX_SCALE)
                val bitmap = Bitmap.createBitmap(ceil(width * scale).toInt().coerceAtLeast(1), ceil(height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                // A page draws onto transparent: white behind it, like paper.
                bitmap.eraseColor(Color.WHITE)
                val matrix = Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(-box.left * page.width * scale, -box.top * page.height * scale)
                }
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

    private companion object {
        const val JPG = "jpg"
        const val JPEG_QUALITY = 92
        val RGB_OR_GREY = setOf(1, 3)
        const val MAX_STORED_BYTES = 40 * 1024 * 1024

        /** About 300 dpi: past that a PDF's drawing has nothing more to show. */
        const val MAX_SCALE = 300f / 72f
        const val CHUNK = 64 * 1024

        fun readAtMost(input: InputStream, max: Int): ByteArray? {
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(CHUNK)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                out.write(chunk, 0, n)
                if (out.size() > max) return null
            }
            return out.toByteArray()
        }

        /** A broken or crafted PDF can throw anything from deep in the parser, or ask for more memory than there is. */
        @Suppress("TooGenericExceptionCaught")
        inline fun <T> safely(fallback: T, block: () -> T): T = try {
            block()
        } catch (_: IOException) {
            fallback
        } catch (_: RuntimeException) {
            fallback
        } catch (_: OutOfMemoryError) {
            fallback
        }
    }
}

/** A picture found on a page: [upright] when it's drawn the way it's stored, so its stored JPEG can be used as it is. */
private class Placed(val picture: PagePicture, val image: PDImageXObject, val upright: Boolean)

/**
 * Walks a page's drawing like PdfBox's own PrintImageLocations example: only the operators that move things around
 * and draw an object, so no text or font is ever read. Each picture's place comes from the transform at the moment
 * it's drawn: the picture fills the unit square that transform maps.
 */
private class PictureFinder(private val page: PDPage) : PDFStreamEngine() {
    private val found = mutableListOf<Placed>()
    private var forms = 0

    init {
        addOperator(Concatenate())
        addOperator(SetGraphicsStateParameters())
        addOperator(Save())
        addOperator(Restore())
        addOperator(SetMatrix())
    }

    fun find(): List<Placed> {
        processPage(page)
        return found
    }

    override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
        if (operator.name != DRAW_OBJECT) return super.processOperator(operator, operands)
        val name = operands.firstOrNull() as? COSName ?: return
        when (val drawn = resources?.getXObject(name)) {
            is PDImageXObject -> if (found.size < MAX_PICTURES) place(drawn)
            // A form is drawn inside the page, often with the photo in it; deep or looping ones are cut off.
            is PDFormXObject -> if (forms++ < MAX_FORMS) showForm(drawn)
            else -> Unit
        }
    }

    private fun place(image: PDImageXObject) {
        val m = graphicsState.currentTransformationMatrix
        val corners = listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f)
        val xs = corners.map { (x, y) -> m.scaleX * x + m.shearX * y + m.translateX }
        val ys = corners.map { (x, y) -> m.shearY * x + m.scaleY * y + m.translateY }
        val crop = page.cropBox
        val box = PdfPictures.boxOnPage(xs, ys, listOf(crop.lowerLeftX, crop.lowerLeftY, crop.width, crop.height), page.rotation)
        val square = abs(m.shearX) < abs(m.scaleX) * SKEW && abs(m.shearY) < abs(m.scaleY) * SKEW
        val upright = square && m.scaleX > 0f && m.scaleY > 0f && page.rotation % FULL_TURN == 0
        found += Placed(PagePicture(found.size, image.width, image.height, box), image, upright)
    }

    private companion object {
        const val DRAW_OBJECT = "Do"
        const val MAX_PICTURES = 200
        const val MAX_FORMS = 200
        const val SKEW = 0.01f
        const val FULL_TURN = 360
    }
}
