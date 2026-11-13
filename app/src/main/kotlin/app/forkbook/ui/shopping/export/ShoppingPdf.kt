package app.forkbook.ui.shopping.export

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import app.forkbook.ui.share.PaperSize
import app.forkbook.ui.share.PdfColors.INK
import app.forkbook.ui.share.PdfColors.MUTED
import app.forkbook.ui.share.PdfColors.RULE
import app.forkbook.ui.share.PdfColors.TOMATO
import app.forkbook.ui.share.fill
import app.forkbook.ui.share.layout
import app.forkbook.ui.share.paint
import app.forkbook.ui.share.place
import app.forkbook.ui.share.text
import java.io.OutputStream
import java.util.Locale

/** The page's own words, in the app's language: "Made with Forkbook" and "Page 2". */
data class ShoppingPdfLabels(val madeWith: String, val page: (Int) -> String)

/**
 * The shopping list as a PDF to print (Phase 8.17, §8): the title and date, the recipes it's for, then each aisle with
 * a box to tick per row, the total and hint, and what a row is for in small type. No notes. As many pages as it takes,
 * with Forkbook's recipe page's band, headings and footer, and a page number. Drawn with Android's own PdfDocument, so
 * nothing leaves the phone. Units are PDF points.
 */
class ShoppingPdf(private val labels: ShoppingPdfLabels, private val paper: PaperSize, private val locale: Locale) {

    /** Writes [content] to [out]; returns how many pages it took. */
    fun write(content: ShoppingExportContent, out: OutputStream): Int {
        val document = PdfDocument()
        var page: PdfDocument.Page? = null
        try {
            val pages = draw(
                content,
                start = { n -> document.startPage(PdfDocument.PageInfo.Builder(paper.width, paper.height, n).create()).also { page = it }.canvas },
                finish = { page?.let(document::finishPage).also { page = null } },
            )
            document.writeTo(out)
            return pages
        } finally {
            // Stopped midway: PdfDocument won't close with a page open.
            page?.let(document::finishPage)
            document.close()
        }
    }

    /** Draws [content] page by page: [start] gives page n's canvas (from 1), [finish] ends it. Returns the page count. */
    internal fun draw(content: ShoppingExportContent, start: (Int) -> Canvas, finish: () -> Unit): Int {
        val pager = Pager(start, finish)
        pager.text(content.title, paint(TITLE, INK, bold = true), after = 2f)
        pager.text(content.date, paint(BODY, MUTED), after = 2f)
        content.recipes?.let { pager.text(it, paint(SMALL, MUTED), after = 0f) }
        content.sections.forEach { section ->
            pager.space(SECTION_GAP)
            section.heading?.let { pager.heading(it.uppercase(locale), section.rows.firstOrNull()) }
            section.rows.forEach { pager.row(it) }
        }
        pager.done()
        return pager.number
    }

    private inner class Pager(private val start: (Int) -> Canvas, private val finish: () -> Unit) {
        var number = 0
        private var canvas: Canvas? = null
        private var y = 0f
        private val width get() = paper.width - 2 * MARGIN
        private val bottom get() = paper.height - MARGIN - FOOTER

        private fun page(): Canvas = canvas ?: newPage()

        private fun newPage(): Canvas {
            if (canvas != null) endPage()
            number++
            return start(number).also {
                canvas = it
                it.drawRect(0f, 0f, paper.width.toFloat(), TOP_BAND, fill(TOMATO))
                y = MARGIN
            }
        }

        private fun endPage() {
            canvas?.let { footer(it, number) }
            finish()
            canvas = null
        }

        /** A new page unless [height] more fits. */
        private fun room(height: Float) {
            if (canvas == null || y + height > bottom) newPage()
        }

        fun space(points: Float) {
            y += points
        }

        fun text(value: String, paint: TextPaint, after: Float) {
            val l = layout(value, paint, width.toInt())
            room(l.height.toFloat())
            place(page(), l, MARGIN, y)
            y += l.height + after
        }

        /** An aisle's heading with a hairline under it, kept with the first row after it. */
        fun heading(label: String, first: ExportRow?) {
            val headingPaint = paint(HEADING, TOMATO, bold = true, tracking = 0.08f)
            val h = layout(label, headingPaint, width.toInt()).height
            room(h + HEADING_AFTER + (first?.let { rowHeight(it) } ?: 0f))
            val c = page()
            text(c, label, headingPaint, MARGIN, y, width)
            c.drawRect(MARGIN, y + h + 3f, MARGIN + width, y + h + 3.6f, fill(RULE))
            y += h + HEADING_AFTER
        }

        private fun rowHeight(row: ExportRow): Float {
            val w = width - BOX_GAP
            val main = layout(row.text, paint(ROW, INK), w.toInt()).height
            val uses = row.uses?.let { layout(it, paint(SMALL, MUTED), w.toInt()).height + 1f } ?: 0f
            return main + uses + ROW_AFTER
        }

        fun row(row: ExportRow) {
            room(rowHeight(row))
            val c = page()
            val rowPaint = paint(ROW, INK)
            // The box sits on the first line, its top at the letters' cap height.
            val top = y + (rowPaint.fontSpacing - BOX) / 2
            box(c, RectF(MARGIN, top, MARGIN + BOX, top + BOX), row.checked)
            val x = MARGIN + BOX_GAP
            val w = width - BOX_GAP
            y += text(c, row.text, rowPaint, x, y, w)
            row.uses?.let { y += 1f + text(c, it, paint(SMALL, MUTED), x, y + 1f, w) }
            y += ROW_AFTER
        }

        fun done() {
            if (canvas == null) newPage()
            endPage()
        }
    }

    private fun box(canvas: Canvas, r: RectF, checked: Boolean) {
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        canvas.drawRoundRect(r, 1.5f, 1.5f, outline)
        if (!checked) return
        val tick = Path().apply {
            moveTo(r.left + r.width() * 0.2f, r.top + r.height() * 0.52f)
            lineTo(r.left + r.width() * 0.42f, r.top + r.height() * 0.74f)
            lineTo(r.left + r.width() * 0.8f, r.top + r.height() * 0.28f)
        }
        canvas.drawPath(tick, outline.apply { strokeWidth = 1.3f; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND })
    }

    private fun footer(canvas: Canvas, number: Int) {
        val y = paper.height - MARGIN / 2 - 4
        canvas.drawText(labels.madeWith, MARGIN, y, paint(FOOT, MUTED, bold = true))
        val small = paint(FOOT, MUTED)
        val page = labels.page(number)
        canvas.drawText(page, paper.width - MARGIN - small.measureText(page), y, small)
    }

    private companion object {
        const val MARGIN = 40f
        const val FOOTER = 18f
        const val TOP_BAND = 6f
        const val TITLE = 22f
        const val BODY = 11f
        const val SMALL = 9f
        const val HEADING = 10.5f
        const val HEADING_AFTER = 10f
        const val ROW = 11.5f
        const val ROW_AFTER = 6f
        const val SECTION_GAP = 14f
        const val BOX = 9f
        const val BOX_GAP = 18f
        const val FOOT = 8f
    }
}
