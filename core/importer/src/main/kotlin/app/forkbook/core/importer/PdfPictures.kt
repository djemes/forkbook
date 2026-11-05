package app.forkbook.core.importer

import java.text.Normalizer

/** A rectangle on a page as fractions of its width and height, from its top left, as the page is shown. */
data class PageBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val area: Float get() = if (width <= 0f || height <= 0f) 0f else width * height

    /** The part of it on the page. */
    fun onPage(): PageBox = PageBox(left.coerceIn(0f, 1f), top.coerceIn(0f, 1f), right.coerceIn(0f, 1f), bottom.coerceIn(0f, 1f))

    companion object {
        val WholePage = PageBox(0f, 0f, 1f, 1f)
    }
}

/** A picture drawn on a PDF page: [index] in the page's drawing order, its size in pixels, and where it shows. */
data class PagePicture(val index: Int, val pixelWidth: Int, val pixelHeight: Int, val box: PageBox)

/** One PDF page, counted from 1: the pictures drawn on it and its text, empty when it has none (a scan). */
data class PdfPageContent(val number: Int, val pictures: List<PagePicture>, val text: String)

/** What a recipe's page of a PDF gives as its picture (Phase 8.11). */
sealed interface PdfPictureChoice {
    val page: Int

    /** One picture stands out: the recipe's. */
    data class Found(override val page: Int, val picture: PagePicture) : PdfPictureChoice

    /** Nothing to take without asking: review shows the pictures of the page and the pages around it. */
    data class Doubtful(override val page: Int, val reason: Reason) : PdfPictureChoice

    enum class Reason {
        /** No picture there big enough to be a recipe's. */
        NONE,

        /** The page is one picture, as are the pages beside it: a scanned book, where only a crop will do. */
        SCANNED,

        /** Two or more pictures of about the same size. */
        SEVERAL,

        /** The page isn't in the file. */
        NO_PAGE,
    }
}

/**
 * Which picture on a PDF page is a recipe's, and where the file's page numbers stand against the ones an AI chat gave
 * (Phase 8.11). Pure rules, no PDF code: the app reads the pages, this decides. Doubt sends the recipe to review rather
 * than guessing, since a wrong picture is worse than none.
 */
object PdfPictures {
    /** Smaller than this share of the page: an icon, a logo, a border. */
    const val MIN_AREA = 0.03f

    /** A picture's shorter side, in pixels: below this it's too small to be a cover. */
    const val MIN_PIXELS = 150

    /** Longer than this many times its width (or the other way round): a rule, a banner, a strip. */
    const val MAX_ASPECT = 4f

    /** A picture this much of the page fills it: a full-page photo, or a scan of the page. */
    const val FULL_PAGE = 0.8f

    /** The second picture is at least this share of the first: no single one stands out. */
    const val SEVERAL = 0.6f

    /** How far from the page given to look for a recipe's title when looking for an offset. */
    const val MAX_OFFSET = 40

    /** Recipes looked for far from their page: enough to see an offset, few enough to stay quick. */
    const val OFFSET_SAMPLES = 6

    /** Recipes whose titles are looked for on and beside their page. */
    const val SAMPLE = 12

    /** Recipes not found at all, before giving up on an offset. */
    private const val MISSES = 3

    /** Titles shorter than this, once tidied, match too much. */
    const val MIN_TITLE = 4

    /** The pictures on [page] that could be a recipe's, largest first. */
    fun usable(page: PdfPageContent): List<PagePicture> = page.pictures
        .map { it.copy(box = it.box.onPage()) }
        .filter { p ->
            val short = minOf(p.pixelWidth, p.pixelHeight)
            val long = maxOf(p.pixelWidth, p.pixelHeight)
            p.box.area >= MIN_AREA && short >= MIN_PIXELS && long <= short * MAX_ASPECT
        }
        .sortedByDescending { it.box.area }

    /** [page]'s picture, with the pages beside it ([before], [after]) to tell a full-page photo from a scanned book. */
    fun choose(page: PdfPageContent, before: PdfPageContent?, after: PdfPageContent?): PdfPictureChoice {
        val pictures = usable(page)
        val best = pictures.firstOrNull() ?: return PdfPictureChoice.Doubtful(page.number, PdfPictureChoice.Reason.NONE)
        val beside = listOfNotNull(before, after)
        if (isScanLike(pictures) && beside.isNotEmpty() && beside.all { isScanLike(usable(it)) }) {
            return PdfPictureChoice.Doubtful(page.number, PdfPictureChoice.Reason.SCANNED)
        }
        val second = pictures.getOrNull(1)
        if (second != null && second.box.area >= best.box.area * SEVERAL) {
            return PdfPictureChoice.Doubtful(page.number, PdfPictureChoice.Reason.SEVERAL)
        }
        return PdfPictureChoice.Found(page.number, best)
    }

    private fun isScanLike(pictures: List<PagePicture>) = pictures.size == 1 && pictures[0].box.area >= FULL_PAGE

    /**
     * How many pages to add to each page given, when they're the numbers printed in the book rather than the file's own
     * (a cover and a contents page put them off by a few). 0 unless the recipes' titles say so: most of them are on or
     * beside their page, or the file has no text to tell. [recipes]: each recipe's title and page; [text] reads one
     * page of the [pageCount], counted from 1.
     */
    fun offset(recipes: List<Pair<String?, Int>>, pageCount: Int, text: (Int) -> String): Int {
        // A sample of the recipes is enough to tell, and keeps a long book quick.
        val titled = recipes.mapNotNull { (title, page) -> tidy(title).takeIf { it.length >= MIN_TITLE }?.let { it to page } }.take(SAMPLE)
        if (titled.isEmpty()) return 0
        val pages = mutableMapOf<Int, String>()
        fun has(n: Int, title: String) = n in 1..pageCount && hasWords(pages.getOrPut(n) { tidy(text(n)) }, title)
        val (near, far) = titled.partition { (title, p) -> (p - 1..p + 1).any { has(it, title) } }
        val noText = titled.flatMap { (_, p) -> listOf(p - 1, p, p + 1) }.all { pages[it].isNullOrBlank() }
        if (near.size * 2 >= titled.size || noText) return 0
        // The first two recipes found the same distance away settle it; three not found at all mean the titles aren't there.
        val found = mutableListOf<Int>()
        var missed = 0
        for ((title, p) in far.take(OFFSET_SAMPLES)) {
            val d = (2..MAX_OFFSET).asSequence().flatMap { sequenceOf(it, -it) }.firstOrNull { has(p + it, title) }
            if (d == null) missed++ else found += d
            if (d != null && found.count { it == d } >= 2) return d
            if (found.isEmpty() && missed >= MISSES) return 0
        }
        return 0
    }

    /**
     * Where something drawn at the PDF points [xs], [ys] (its corners, y up, as a PDF counts) shows on the page as it's
     * displayed: [crop] is the page's crop box (left, bottom, width, height) and [rotation] its turn clockwise in degrees.
     */
    fun boxOnPage(xs: List<Float>, ys: List<Float>, crop: List<Float>, rotation: Int): PageBox {
        val (cropLeft, cropBottom, cropWidth, cropHeight) = crop
        // Unturned: from the top left, as fractions of the page.
        val us = xs.map { (it - cropLeft) / cropWidth }
        val vs = ys.map { (cropBottom + cropHeight - it) / cropHeight }
        val (left, right) = us.min() to us.max()
        val (top, bottom) = vs.min() to vs.max()
        return when (Math.floorMod(rotation, FULL_TURN)) {
            QUARTER -> PageBox(1f - bottom, left, 1f - top, right)
            HALF -> PageBox(1f - right, 1f - bottom, 1f - left, 1f - top)
            THREE_QUARTERS -> PageBox(top, 1f - right, bottom, 1f - left)
            else -> PageBox(left, top, right, bottom)
        }
    }

    private const val QUARTER = 90
    private const val HALF = 180
    private const val THREE_QUARTERS = 270
    private const val FULL_TURN = 360

    /** Whether a page's [text] has the [title] in it, as whole words, both already [tidy]. */
    fun hasWords(text: String, title: String): Boolean = title.isNotEmpty() && " $text ".contains(" $title ")

    /** Lower case, no accents or ligatures, words separated by single spaces: so a title matches across line breaks. */
    fun tidy(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val plain = Normalizer.normalize(text, Normalizer.Form.NFKD).replace(MARKS, "")
        return plain.lowercase().replace(NOT_WORD, " ").trim()
    }

    private val MARKS = Regex("\\p{M}+")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
}
