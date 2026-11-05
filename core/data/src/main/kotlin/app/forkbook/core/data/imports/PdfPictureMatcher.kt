package app.forkbook.core.data.imports

import android.graphics.BitmapFactory
import app.forkbook.core.data.backup.CoverArchive
import app.forkbook.core.data.backup.OpenedRecipeFile
import app.forkbook.core.data.db.ImportDao
import app.forkbook.core.data.db.ImportJobEntity
import app.forkbook.core.importer.ImageType
import app.forkbook.core.importer.JsonImage
import app.forkbook.core.importer.PdfPageContent
import app.forkbook.core.importer.PdfPictureChoice
import app.forkbook.core.importer.PdfPictures
import app.forkbook.core.model.PdfPictureRef
import app.forkbook.core.model.ReviewNeed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** What picking the PDF with a checklist's pictures came to (Phase 8.11). */
sealed interface PdfPicked {
    /** [file] with the pictures found, [found] of them, and [toChoose] recipes whose picture is chosen in review. */
    data class Matched(val file: OpenedRecipeFile.Drafts, val found: Int, val toChoose: Int) : PdfPicked

    /** It needs a password. */
    data object Locked : PdfPicked

    /** Not a PDF, or one that can't be read. */
    data object Unreadable : PdfPicked
}

/**
 * A recipe file's pictures from the pages of a PDF (Phase 8.11, IMP-19): the checklist's Pick the PDF. Nothing leaves
 * the phone; what's found is staged like a zip's pictures, for [RecipeBundles.add].
 */
@Singleton
class PdfPictureMatcher @Inject constructor(private val archive: CoverArchive, private val pdfs: PdfBooks) {
    /**
     * The PDF the recipes' `image_pdf_page` points into, picked on the checklist (Phase 8.11): each recipe still without
     * a picture takes the one on its page that stands out, with the page numbers moved when the recipes' titles show
     * they were the book's printed ones. When no picture stands out, it goes to review, where one is chosen from that
     * PDF: [OpenedRecipeFile.Drafts.pdf] keeps it until Add.
     */
    suspend fun withPdf(file: OpenedRecipeFile.Drafts, pdf: File): PdfPicked = withContext(Dispatchers.IO) {
        when (val opened = pdfs.open(pdf)) {
            PdfOpened.Locked -> PdfPicked.Locked
            PdfOpened.Unreadable -> PdfPicked.Unreadable
            is PdfOpened.Ok -> opened.book.use { book ->
                if (book.pageCount == 0) PdfPicked.Unreadable else match(file, pdf, book)
            }
        }
    }

    private fun match(file: OpenedRecipeFile.Drafts, pdf: File, book: PdfBook): PdfPicked.Matched {
        val waiting = file.recipes.mapNotNull { row ->
            file.drafts[row.id]?.takeIf { it.picture == null }?.let { staged -> staged.pdfPage?.let { Triple(row, staged, it) } }
        }
        val count = book.pageCount
        val offset = PdfPictures.offset(waiting.map { (_, staged, page) -> staged.draft.title to page }, count, book::text)
        val stage = archive.stage(CoverArchive.RECIPE_FILE_STAGING).apply { mkdirs() }
        fun content(n: Int) = if (n in 1..count) PdfPageContent(n, book.pictures(n), "") else null
        var found = 0
        val rows = file.recipes.associateBy { it.id }.toMutableMap()
        val drafts = file.drafts.toMutableMap()
        for ((row, staged, given) in waiting) {
            val page = given + offset
            val here = content(page)
            val choice = here?.let { PdfPictures.choose(it, content(page - 1), content(page + 1)) }
            val picture = (choice as? PdfPictureChoice.Found)?.let { book.picture(page, it.picture) }?.let { stagePicture(stage, row.id, it) }
            val updated = if (picture != null) {
                found++
                staged.copy(draft = staged.draft.copy(pictureFailed = false, pdfPicture = null), picture = picture, needs = staged.needs - PICTURE_NEEDS)
            } else {
                // The source is named at Add, when the PDF is kept for review.
                val ref = PdfPictureRef(source = "", page = page.coerceIn(1, count))
                staged.copy(draft = staged.draft.copy(pictureFailed = false, pdfPicture = ref), needs = staged.needs - ReviewNeed.PICTURE + ReviewNeed.CHOOSE_PICTURE)
            }
            drafts[row.id] = updated
            rows[row.id] = row.copy(cover = updated.picture, needs = updated.needs)
        }
        val matched = OpenedRecipeFile.Drafts(file.recipes.map { rows.getValue(it.id) }, drafts, pdf)
        return PdfPicked.Matched(matched, found, waiting.size - found)
    }

    private companion object {
        val PICTURE_NEEDS = setOf(ReviewNeed.PICTURE, ReviewNeed.CHOOSE_PICTURE)
    }
}

/** A picture kept for the checklist, if it's a JPEG, PNG or WebP that Android can read. */
internal fun stagePicture(stage: File, id: String, bytes: ByteArray): File? {
    if (bytes.size > JsonImage.MAX_BYTES || ImageType.of(bytes) == null) return null
    val file = File(stage, "$id.img")
    file.writeBytes(bytes)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth > 0 && bounds.outHeight > 0) return file
    file.delete()
    return null
}

/** [job] is done with the PDF its picture was to be chosen from (Phase 8.11): gone once no other import uses it. */
internal suspend fun releasePdf(dao: ImportDao, books: CookbookFiles, job: ImportJobEntity) {
    val source = job.toModel().draft?.pdfPicture?.source ?: return
    if (dao.usingPdf(source) == 0) books.delete(source)
}
