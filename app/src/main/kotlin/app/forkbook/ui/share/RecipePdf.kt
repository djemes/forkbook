package app.forkbook.ui.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import app.forkbook.core.domain.PageFit
import java.io.OutputStream
import java.util.Locale
import kotlin.math.max

/** A line of a recipe's ingredients or steps on its page: a group or section [heading], or the line itself. */
data class PdfLine(val text: String, val heading: Boolean = false)

/** Everything a recipe's page shows, already in words (IMP-15). Built by [RecipePdfContent]. */
data class PdfRecipe(
    val title: String,
    /** "Imported · website", "AI-generated": always shown for AI recipes (rule 14). */
    val origin: String?,
    /** "Plenty, page 12 · By Ana", or the site's name. */
    val source: String?,
    val description: String?,
    /** "4 servings", "Prep 15 min", "Cook 40 min", "Total 55 min", the cuisine. */
    val facts: List<String>,
    val tags: List<String>,
    val ingredients: List<PdfLine>,
    val steps: List<PdfLine>,
    /** Name and value per serving, from food databases (rule 2); empty when there's nothing to show. */
    val nutrition: List<Pair<String, String>>,
    /** Where the numbers come from: calculated, partial or stated by the source. */
    val nutritionNote: String?,
    val notes: String?,
    val cover: Bitmap?,
    /** The bottom line: the source's link, or the personal-use note for a cookbook's recipe (LIB-7). */
    val footer: String?,
)

/** The page's own words, in the app's language. */
data class PdfLabels(val ingredients: String, val steps: String, val nutrition: String, val notes: String, val madeWith: String)

/** A4 everywhere but where Letter is the paper sold (planning/TECHNICAL_DECISIONS.md, 2026-11-03). */
enum class PaperSize(val width: Int, val height: Int) {
    A4(595, 842),
    LETTER(612, 792),
    ;

    companion object {
        private val LETTER_COUNTRIES = setOf("US", "CA", "MX", "PH")

        fun forCountry(country: String): PaperSize = if (country.uppercase(Locale.ROOT) in LETTER_COUNTRIES) LETTER else A4
    }
}

/**
 * Recipes as a PDF for people without Forkbook (IMP-15; owner, 2026-11-03): one page per recipe, always, however long
 * it is. The page's type and spacing shrink together until the recipe fits ([PageFit]); a picture comes first, then
 * the title, the facts, ingredients beside the steps, nutrition and notes. Drawn with Android's own PdfDocument, so
 * nothing leaves the phone and no library is needed. Units are PDF points.
 */
class RecipePdf(private val labels: PdfLabels, private val paper: PaperSize, private val locale: Locale) {

    fun write(recipes: List<PdfRecipe>, out: OutputStream) {
        val document = PdfDocument()
        try {
            recipes.forEachIndexed { i, recipe ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(paper.width, paper.height, i + 1).create())
                drawPage(page.canvas, recipe)
                document.finishPage(page)
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
    }

    /** The scale a recipe's page is drawn at; for tests. */
    internal fun scaleFor(recipe: PdfRecipe): Float = PageFit.largestScale(MIN_SCALE, 1f) { s -> draw(null, recipe, s) <= bodyHeight }

    private val contentWidth get() = paper.width - 2 * MARGIN
    private val bodyHeight get() = paper.height - 2 * MARGIN - FOOTER

    internal fun drawPage(canvas: Canvas, recipe: PdfRecipe) {
        canvas.drawRect(0f, 0f, paper.width.toFloat(), TOP_BAND, fill(TOMATO))
        canvas.save()
        canvas.translate(MARGIN, MARGIN)
        // Past the smallest size the page is cut at its foot rather than run onto another.
        canvas.clipRect(0f, 0f, contentWidth, bodyHeight)
        draw(canvas, recipe, scaleFor(recipe))
        canvas.restore()
        footer(canvas, recipe)
    }

    /** Draws [recipe] at [s] from the top of the body (or only measures, with no [canvas]); returns the height used. */
    @Suppress("LongMethod") // The page from top to bottom, in reading order.
    private fun draw(canvas: Canvas?, recipe: PdfRecipe, s: Float): Float {
        val w = contentWidth
        var y = 0f
        recipe.cover?.let { cover ->
            val h = COVER_HEIGHT * s
            canvas?.let { drawCover(it, cover, RectF(0f, 0f, w, h), CORNER) }
            y += h + 16 * s
        }
        y += text(canvas, recipe.title, paint(26 * s, INK, bold = true), 0f, y, w, spacing = 1.05f) + 4 * s
        val originLine = listOfNotNull(recipe.origin, recipe.source).joinToString(SEPARATOR)
        if (originLine.isNotEmpty()) y += text(canvas, originLine, paint(9.5f * s, TOMATO, bold = true, tracking = 0.03f), 0f, y, w) + 6 * s
        recipe.description?.let { y += text(canvas, it, paint(10.5f * s, MUTED, italic = true), 0f, y, w) + 8 * s }
        if (recipe.tags.isNotEmpty()) y += text(canvas, recipe.tags.joinToString(SEPARATOR), paint(9 * s, MUTED), 0f, y, w) + 8 * s
        if (recipe.facts.isNotEmpty()) {
            y += 4 * s
            val pad = 8 * s
            val layout = layout(recipe.facts.joinToString(FACT_SEPARATOR), paint(10 * s, INK, bold = true), (w - 2 * pad).toInt())
            canvas?.drawRoundRect(RectF(0f, y, w, y + layout.height + 2 * pad), CORNER, CORNER, fill(PORCELAIN))
            canvas?.let { place(it, layout, pad, y + pad) }
            y += layout.height + 2 * pad + 18 * s
        }
        val gap = 22 * s
        val left = (w * LEFT_SHARE).coerceAtLeast(0f)
        val right = w - left - gap
        val leftHeight = ingredients(canvas, recipe, s, 0f, y, left)
        val rightHeight = steps(canvas, recipe, s, left + gap, y, right)
        canvas?.drawRect(left + gap / 2 - 0.25f, y, left + gap / 2 + 0.25f, y + max(leftHeight, rightHeight), fill(RULE))
        y += max(leftHeight, rightHeight)
        val notes = recipe.notes?.takeIf { it.isNotBlank() }
        if (notes != null) {
            y += 20 * s
            y += notes(canvas, notes, s, y, w)
        }
        return y
    }

    private fun ingredients(canvas: Canvas?, recipe: PdfRecipe, s: Float, x: Float, top: Float, w: Float): Float {
        var y = top + heading(canvas, labels.ingredients, s, x, top, w)
        val bullet = 11 * s
        recipe.ingredients.forEach { line ->
            y += if (line.heading) {
                4 * s + text(canvas, line.text, paint(10 * s, INK, bold = true), x, y + 4 * s, w) + 3 * s
            } else {
                val body = paint(10 * s, INK)
                canvas?.drawCircle(x + 2.5f * s, y + body.textSize * 0.62f, 1.8f * s, fill(TOMATO))
                text(canvas, line.text, body, x + bullet, y, w - bullet) + 4 * s
            }
        }
        if (recipe.nutrition.isNotEmpty()) y += 14 * s + nutrition(canvas, recipe, s, x, y + 14 * s, w)
        return y - top
    }

    private fun nutrition(canvas: Canvas?, recipe: PdfRecipe, s: Float, x: Float, top: Float, w: Float): Float {
        val pad = 9 * s
        var y = top + pad
        val inner = w - 2 * pad
        y += text(canvas, labels.nutrition.uppercase(locale), paint(8.5f * s, TOMATO, bold = true, tracking = 0.08f), x + pad, y, inner) + 5 * s
        recipe.nutrition.forEach { (name, value) ->
            val valuePaint = paint(9.5f * s, INK, bold = true)
            val valueWidth = valuePaint.measureText(value)
            val nameHeight = text(canvas, name, paint(9.5f * s, INK), x + pad, y, inner - valueWidth - 6 * s)
            canvas?.drawText(value, x + w - pad - valueWidth, y - valuePaint.ascent(), valuePaint)
            y += nameHeight + 3 * s
        }
        recipe.nutritionNote?.let { y += 2 * s + text(canvas, it, paint(8 * s, MUTED), x + pad, y + 2 * s, inner) }
        y += pad
        // An outline, so drawing it after the words hides nothing.
        canvas?.drawRoundRect(RectF(x, top, x + w, y), CORNER, CORNER, stroke(RULE))
        return y - top
    }

    private fun steps(canvas: Canvas?, recipe: PdfRecipe, s: Float, x: Float, top: Float, w: Float): Float {
        var y = top + heading(canvas, labels.steps, s, x, top, w)
        val indent = 20 * s
        var n = 0
        recipe.steps.forEach { line ->
            y += if (line.heading) {
                4 * s + text(canvas, line.text, paint(10.5f * s, INK, bold = true), x, y + 4 * s, w) + 4 * s
            } else {
                n++
                val number = paint(11 * s, TOMATO, bold = true)
                canvas?.drawText(String.format(locale, "%d", n), x, y - number.ascent(), number)
                text(canvas, line.text, paint(10.5f * s, INK), x + indent, y, w - indent) + 8 * s
            }
        }
        return y - top
    }

    private fun notes(canvas: Canvas?, notes: String, s: Float, top: Float, w: Float): Float {
        val pad = 10 * s
        var y = top + pad
        val headingPaint = paint(8.5f * s, TOMATO, bold = true, tracking = 0.08f)
        y += text(null, labels.notes.uppercase(locale), headingPaint, pad + 4, y, w - 2 * pad - 4) + 4 * s
        val body = layout(notes, paint(10 * s, INK), (w - 2 * pad - 4).toInt())
        val bottom = y + body.height + pad
        canvas?.let {
            it.drawRoundRect(RectF(0f, top, w, bottom), CORNER, CORNER, fill(PORCELAIN))
            it.drawRect(0f, top + CORNER / 2, 3f, bottom - CORNER / 2, fill(TOMATO))
            text(it, labels.notes.uppercase(locale), headingPaint, pad + 4, top + pad, w - 2 * pad - 4)
            place(it, body, pad + 4, y)
        }
        return bottom - top
    }

    /** A column's heading with a hairline under it; returns its height. */
    private fun heading(canvas: Canvas?, label: String, s: Float, x: Float, y: Float, w: Float): Float {
        val h = text(canvas, label.uppercase(locale), paint(11 * s, TOMATO, bold = true, tracking = 0.08f), x, y, w)
        canvas?.drawRect(x, y + h + 3 * s, x + w, y + h + 3 * s + 0.6f, fill(RULE))
        return h + 10 * s
    }

    private fun footer(canvas: Canvas, recipe: PdfRecipe) {
        val y = paper.height - MARGIN / 2 - 4
        val brand = paint(8f, MUTED, bold = true)
        canvas.drawText(labels.madeWith, MARGIN, y, brand)
        val note = recipe.footer ?: return
        val small = paint(8f, MUTED)
        val room = contentWidth - brand.measureText(labels.madeWith) - 16
        val fitted = TextUtils.ellipsize(note, small, room, TextUtils.TruncateAt.MIDDLE).toString()
        canvas.drawText(fitted, paper.width - MARGIN - small.measureText(fitted), y, small)
    }

    private fun drawCover(canvas: Canvas, bitmap: Bitmap, box: RectF, radius: Float) {
        // Centre-cropped to the box, like the app's covers.
        val scale = max(box.width() / bitmap.width, box.height() / bitmap.height)
        val srcW = box.width() / scale
        val srcH = box.height() / scale
        val left = (bitmap.width - srcW) / 2
        val top = (bitmap.height - srcH) / 2
        val src = Rect(left.toInt(), top.toInt(), (left + srcW).toInt(), (top + srcH).toInt())
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(box, radius, radius, Path.Direction.CW) })
        canvas.drawBitmap(bitmap, src, box, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
    }

    /** Lays [value] out in [w] at ([x], [y]), drawing it when there's a [canvas]; returns its height. */
    private fun text(canvas: Canvas?, value: String, paint: TextPaint, x: Float, y: Float, w: Float, spacing: Float = LINE_SPACING): Float {
        val layout = layout(value, paint, w.toInt().coerceAtLeast(1), spacing)
        canvas?.let { place(it, layout, x, y) }
        return layout.height.toFloat()
    }

    private fun place(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun layout(value: String, paint: TextPaint, width: Int, spacing: Float = LINE_SPACING): StaticLayout =
        StaticLayout.Builder.obtain(value, 0, value.length, paint, width.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, spacing)
            .setIncludePad(false)
            .build()

    private fun paint(size: Float, color: Int, bold: Boolean = false, italic: Boolean = false, tracking: Float = 0f) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            letterSpacing = tracking
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold && italic) Typeface.BOLD_ITALIC else if (bold) Typeface.BOLD else if (italic) Typeface.ITALIC else Typeface.NORMAL)
        }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
    }

    private fun stroke(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = 0.8f
    }

    private companion object {
        const val MARGIN = 40f
        const val FOOTER = 18f
        const val TOP_BAND = 6f
        const val CORNER = 10f
        const val COVER_HEIGHT = 210f
        const val LEFT_SHARE = 0.36f
        const val LINE_SPACING = 1.18f

        /** Below this, print gets too small to cook from; a longer recipe is cut at the page's foot. */
        const val MIN_SCALE = 0.5f
        const val SEPARATOR = " · "
        const val FACT_SEPARATOR = "   ·   "

        // Forkbook's light colors (ui/theme/Color.kt): a printed page is always light.
        val TOMATO = Color.rgb(0xB9, 0x36, 0x22)
        val INK = Color.rgb(0x14, 0x20, 0x1B)
        val MUTED = Color.rgb(0x5E, 0x6B, 0x65)
        val PORCELAIN = Color.rgb(0xF3, 0xF6, 0xF4)
        val RULE = Color.rgb(0xD8, 0xDE, 0xDB)
    }
}
