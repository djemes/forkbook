package app.forkbook.core.importer

/** One line of a cookbook, after headers are dropped and wrapped lines joined. */
internal class BookLine(val text: String, val page: Int?, val pageIndex: Int, val pageStart: Boolean)

/** A cookbook's pages to its lines (IMP-8): running headers and page numbers dropped, wrapped lines joined. */
internal object BookLines {
    private val PAGE_NUMBER = Regex("""(?i)^(?:page|p\.|pág(?:ina)?\.?)?\s*[-–—|·•\s]*\d{1,4}[-–—|·•\s]*$""")
    private val HEADER_NOISE = Regex("""[\d\s|·•–—-]+""")
    private const val MIN_HEADER_PAGES = 3
    private const val EDGE_LINES = 2
    private const val FULL_LINE = 0.75
    private const val WIDTH_PERCENTILE = 0.9
    private const val PAGE_TOP_LINES = 3

    fun read(pages: List<BookPage>): List<BookLine> = withoutHeaders(pages).flatMapIndexed { i, (page, lines) -> unwrap(i, page, lines) }

    /** Lines a book repeats at the top or bottom of its pages (its title, the chapter), and bare page numbers. */
    private fun withoutHeaders(pages: List<BookPage>): List<Pair<BookPage, List<String>>> {
        val split = pages.map { page -> page to page.text.lines().map { it.trim() }.filter { it.isNotEmpty() } }
        val repeated = split
            .flatMap { (_, lines) -> (lines.take(EDGE_LINES) + lines.takeLast(EDGE_LINES)).map(::headerKey).toSet() }
            .groupingBy { it }
            .eachCount()
            .filter { (key, count) -> count >= MIN_HEADER_PAGES && key.isNotEmpty() }
            .keys
        return split.map { (page, lines) ->
            val edge = lines.indices.filter { it < EDGE_LINES || it >= lines.size - EDGE_LINES }.toSet()
            // Only a short line that's nothing else can be a header: never a heading, an ingredient, a step or a sentence.
            page to lines.filterIndexed { i, line ->
                !(i in edge && (PAGE_NUMBER.matches(line) || (headerKey(line) in repeated && LineKinds.kind(line) == LineKind.OTHER)))
            }
        }
    }

    private fun headerKey(line: String) = line.lowercase().replace(HEADER_NOISE, " ").trim()

    /**
     * Joins the lines a page wrapped: a line that reaches the page's right margin, followed by one that starts in
     * lowercase, is one line. A short line ("salt and pepper") followed by a lowercase one stays two.
     */
    private fun unwrap(pageIndex: Int, page: BookPage, lines: List<String>): List<BookLine> {
        val width = lines.map { it.length }.sorted().let { if (it.isEmpty()) 0 else it[((it.size - 1) * WIDTH_PERCENTILE).toInt()] }
        val joined = mutableListOf<String>()
        for (line in lines) {
            val prev = joined.lastOrNull()
            when {
                prev == null || !continues(prev, line, width) -> joined += line
                prev.endsWith("-") && !prev.endsWith(" -") -> joined[joined.lastIndex] = prev.dropLast(1) + line
                else -> joined[joined.lastIndex] = "$prev $line"
            }
        }
        return joined.mapIndexed { i, text -> BookLine(text, page.number, pageIndex, pageStart = i == 0) }
    }

    private fun continues(prev: String, line: String, width: Int): Boolean =
        line.first().isLowerCase() && !prev.endsWith(":") && LineKinds.kind(prev) != LineKind.HEADING &&
            (prev.length >= width * FULL_LINE || prev.endsWith("-") || prev.endsWith(","))

    /** Whether line [index] is among its page's first few. */
    fun nearPageTop(lines: List<BookLine>, index: Int): Boolean {
        val pageIndex = lines[index].pageIndex
        val start = (index downTo 0).firstOrNull { lines[it].pageStart && lines[it].pageIndex == pageIndex } ?: return false
        return index - start < PAGE_TOP_LINES
    }
}
