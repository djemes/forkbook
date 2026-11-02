package app.forkbook.core.importer

/** One page of a cookbook's text, as the PDF's text or the OCR gives it. [number] is null for pasted text. */
data class BookPage(val number: Int?, val text: String)

/**
 * A recipe found in a cookbook (IMP-8): its title, the pages it's on, and its own text, which the rules or an AI then
 * read as one recipe. [sure]: a clear title, ingredients and steps. An unsure one may be a chapter's note or half a
 * recipe, so the checklist leaves it unticked.
 */
data class FoundRecipe(val title: String, val firstPage: Int?, val lastPage: Int?, val text: String, val sure: Boolean)

/**
 * Finds where each recipe in a cookbook starts and ends, by rules alone (IMP-8, CLAUDE.md rule 3). Running headers and
 * page numbers go first and wrapped lines are joined. Then each block of ingredients is a recipe, unless no steps came
 * since the last one (then it's that recipe's next group), and its title is the nearest title-like line above it, past
 * the yield, the times and the headnote. A recipe ends where the next one's title starts, or at a page break where its
 * steps don't go on.
 */
object CookbookSegmenter {

    private val PAGE_NUMBER = Regex("""(?i)^(?:page|p\.|pág(?:ina)?\.?)?\s*[-–—|·•\s]*\d{1,4}[-–—|·•\s]*$""")
    private val TIME = Regex(
        """(?i)^\W*(?:prep(?:aration)?(?: time)?|cook(?:ing)?(?: time)?|bake|baking|ready in|total(?: time)?|active|takes|time|chill|rest|""" +
            """preparo|tempo(?: de preparo)?|cozimento|forno|pronto em)\b\s*(?:time)?\s*[:·-]?\s*(?:about\s+|cerca de\s+)?\d.*$""",
    )
    private val YIELD = Regex("""(?i)^\W*(?:serves?|servings?|makes|yields?|for \d|rende|rendimento|porç(?:ão|ões)|\d+\s+(?:servings|porções))\b.{0,40}$""")
    private val DOT_LEADER = Regex("""\.{4,}|…{2,}""")
    private val SENTENCE_END = Regex("""[.!?…]["”')]*$""")
    private val LETTER = Regex("""\p{L}""")
    private val SMALL_WORDS = setOf(
        "a", "an", "and", "the", "of", "with", "in", "on", "for", "to", "or", "de", "da", "do", "das", "dos", "e", "com", "em", "à", "ao", "no", "na",
    )
    private const val MIN_HEADER_PAGES = 3
    private const val EDGE_LINES = 2
    private const val MAX_HEADING = 40
    private const val MAX_TITLE_WORDS = 12
    private const val SENTENCE_CHARS = 60
    private const val SENTENCE_WORDS = 4
    private const val FULL_LINE = 0.75
    private const val WIDTH_PERCENTILE = 0.9
    private const val TITLE_CASE_SHARE = 0.6
    private const val PAGE_TOP_LINES = 3
    private const val MIN_INGREDIENTS = 2

    fun split(pages: List<BookPage>): List<FoundRecipe> {
        val lines = unwrap(withoutHeaders(pages))
        if (lines.isEmpty()) return emptyList()
        val kinds = lines.map { kind(it.text) }
        val blocks = blocks(kinds)
        val recipes = mutableListOf<Span>()
        var previousEnd = 0
        for (block in blocks) {
            val stepsSince = recipes.isNotEmpty() && (previousEnd until block.first).any { kinds[it].isStep }
            if (recipes.isNotEmpty() && !stepsSince) {
                previousEnd = block.last + 1
                continue // the same recipe's next group of ingredients
            }
            val title = title(lines, kinds, from = previousEnd, before = block.first)
            if (title == null && recipes.isNotEmpty() && !lines[block.first].nearPageTop(lines, block.first)) {
                previousEnd = block.last + 1
                continue // no title of its own: more of the recipe above
            }
            recipes += Span(start = title?.index ?: block.first, block = block, title = title)
            previousEnd = block.last + 1
        }
        return recipes.mapIndexed { i, span ->
            val limit = recipes.getOrNull(i + 1)?.start ?: lines.size
            found(lines, kinds, span, end(lines, kinds, span, limit))
        }
    }

    /** Pasted text: one page with no number. */
    fun split(text: String): List<FoundRecipe> = split(listOf(BookPage(null, text)))

    // ---- Pages to lines

    private class Line(val text: String, val page: Int?, val pageIndex: Int, val pageStart: Boolean)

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
            page to lines.filterIndexed { i, line ->
                !(i in edge && (PAGE_NUMBER.matches(line) || (headerKey(line) in repeated && !protectedLine(line))))
            }
        }
    }

    private fun headerKey(line: String) = line.lowercase().replace(Regex("""[\d\s|·•–—-]+"""), " ").trim()

    /** Only a short line that's nothing else can be a header: never a heading, an ingredient, a step or a sentence. */
    private fun protectedLine(line: String) = kind(line) != Kind.OTHER

    /**
     * Joins the lines a page wrapped: a line that reaches the page's right margin, followed by one that starts in
     * lowercase, is one line. A short line ("salt and pepper") followed by a lowercase one stays two.
     */
    private fun unwrap(pages: List<Pair<BookPage, List<String>>>): List<Line> = pages.flatMapIndexed { pageIndex, (page, lines) ->
        val width = lines.map { it.length }.sorted().let { if (it.isEmpty()) 0 else it[((it.size - 1) * WIDTH_PERCENTILE).toInt()] }
        val joined = mutableListOf<String>()
        for (line in lines) {
            val prev = joined.lastOrNull()
            val continues = prev != null && line.first().isLowerCase() && !prev.endsWith(":") && kind(prev) != Kind.HEADING &&
                (prev.length >= width * FULL_LINE || prev.endsWith("-") || prev.endsWith(","))
            when {
                prev == null || !continues -> joined += line
                prev.endsWith("-") && !prev.endsWith(" -") -> joined[joined.lastIndex] = prev.dropLast(1) + line
                else -> joined[joined.lastIndex] = "$prev $line"
            }
        }
        joined.mapIndexed { i, text -> Line(text, page.number, pageIndex, pageStart = i == 0) }
    }

    private fun Line.nearPageTop(lines: List<Line>, index: Int): Boolean {
        val start = (index downTo 0).firstOrNull { lines[it].pageStart && lines[it].pageIndex == pageIndex } ?: return false
        return index - start < PAGE_TOP_LINES
    }

    // ---- What each line is

    private enum class Kind(val isStep: Boolean = false) {
        INGREDIENTS_HEADING,
        STEPS_HEADING(isStep = true),
        HEADING,
        INGREDIENT,
        STEP(isStep = true),
        SENTENCE(isStep = true),
        YIELD,
        TIME,
        OTHER,
    }

    private fun kind(line: String): Kind = when {
        // "Cook 15 min" is a time; "Cook 5 minutes, stirring." is a step.
        line.length <= SENTENCE_CHARS && TIME.matches(line) && !SENTENCE_END.containsMatchIn(line) -> Kind.TIME
        line.length <= SENTENCE_CHARS && YIELD.matches(line) -> Kind.YIELD
        line.length <= MAX_HEADING && TextRecipe.INGREDIENTS.matches(line) -> Kind.INGREDIENTS_HEADING
        line.length <= MAX_HEADING && TextRecipe.STEPS.matches(line) -> Kind.STEPS_HEADING
        line.length <= MAX_HEADING && TextRecipe.STOP.matches(line) -> Kind.HEADING
        TextRecipe.NUMBERED.containsMatchIn(line) -> Kind.STEP
        TextRecipe.readsAsIngredient(line) -> Kind.INGREDIENT
        isSentence(line) -> Kind.SENTENCE
        else -> Kind.OTHER
    }

    private fun isSentence(line: String): Boolean {
        val words = line.split(' ').count { it.isNotBlank() }
        return line.length > SENTENCE_CHARS || (SENTENCE_END.containsMatchIn(line) && words >= SENTENCE_WORDS)
    }

    /**
     * Each run of ingredients: from an "Ingredients" heading, or two ingredient lines close together, to the first
     * step, steps heading or sentence. Short lines inside it stay in it ("For the salsa", "Salt and pepper").
     */
    private fun blocks(kinds: List<Kind>): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var i = 0
        while (i < kinds.size) {
            val starts = kinds[i] == Kind.INGREDIENTS_HEADING ||
                (kinds[i] == Kind.INGREDIENT && (i + 1..minOf(i + 2, kinds.lastIndex)).any { kinds[it] == Kind.INGREDIENT })
            if (!starts) {
                i++
                continue
            }
            var end = i
            var j = i + 1
            while (j < kinds.size && !kinds[j].isStep && kinds[j] != Kind.INGREDIENTS_HEADING) {
                if (kinds[j] == Kind.INGREDIENT) end = j
                j++
                // Past a few lines with no ingredient, the block is over.
                if (j - end > MAX_GAP) break
            }
            val count = (i..end).count { kinds[it] == Kind.INGREDIENT }
            if (count >= MIN_INGREDIENTS || kinds[i] == Kind.INGREDIENTS_HEADING && count >= 1) out += i..end
            i = end + 1
        }
        return out
    }

    private const val MAX_GAP = 3

    // ---- Titles

    private class Title(val index: Int, val text: String, val strong: Boolean)

    /** The nearest title-like line above [before], past the yield, the times and the headnote, never above [from]. */
    private fun title(lines: List<Line>, kinds: List<Kind>, from: Int, before: Int): Title? {
        for (j in before - 1 downTo from) {
            val text = lines[j].text
            // A numbered step or a steps heading is the recipe above: no title past it.
            if (kinds[j] == Kind.STEP || kinds[j] == Kind.STEPS_HEADING) return null
            if (kinds[j] != Kind.OTHER || !titleShape(text)) continue
            val above = lines.getOrNull(j - 1)
            val opensABlock = j == from || lines[j].pageStart || above == null || kinds[j - 1].isStep ||
                SENTENCE_END.containsMatchIn(above.text) || above.page != lines[j].page
            return Title(j, text, strong = titleCase(text) || opensABlock)
        }
        return null
    }

    private fun titleShape(text: String): Boolean {
        val words = text.split(' ').filter { it.isNotBlank() }
        return text.length in 2..TextRecipe.MAX_TITLE && words.size <= MAX_TITLE_WORDS && LETTER.containsMatchIn(text) &&
            !text.last().let { it == '.' || it == ',' || it == ';' || it == ':' } && !DOT_LEADER.containsMatchIn(text) &&
            (text.first().isUpperCase() || text.first().isDigit())
    }

    private fun titleCase(text: String): Boolean {
        val words = text.split(' ').filter { w -> w.any { it.isLetter() } }
        if (words.isEmpty()) return false
        if (text.none { it.isLowerCase() }) return true
        val big = words.filter { it.lowercase() !in SMALL_WORDS }
        return big.isNotEmpty() && big.count { it.first().isUpperCase() } >= big.size * TITLE_CASE_SHARE && big.size > 1
    }

    // ---- Where a recipe ends

    private class Span(val start: Int, val block: IntRange, val title: Title?)

    /**
     * The line after the recipe's last. Once its steps have started, a page break ends it unless the next page goes
     * on with them: the next numbered step, a sentence that carries on, or a steps heading.
     */
    private fun end(lines: List<Line>, kinds: List<Kind>, span: Span, limit: Int): Int {
        var lastNumber = 0
        var stepsStarted = false
        for (i in span.block.last + 1 until limit) {
            val line = lines[i]
            if (line.pageStart && stepsStarted) {
                val prev = lines[i - 1].text
                val number = TextRecipe.NUMBERED.find(line.text)?.value?.filter(Char::isDigit)?.toIntOrNull()
                val goesOn = kinds[i] == Kind.STEPS_HEADING || number == lastNumber + 1 ||
                    (number == null && lastNumber == 0 && !SENTENCE_END.containsMatchIn(prev)) || line.text.first().isLowerCase()
                if (!goesOn) return i
            }
            if (kinds[i].isStep) stepsStarted = true
            TextRecipe.NUMBERED.find(line.text)?.value?.filter(Char::isDigit)?.toIntOrNull()?.let { lastNumber = it }
        }
        return limit
    }

    private fun found(lines: List<Line>, kinds: List<Kind>, span: Span, end: Int): FoundRecipe {
        val own = lines.subList(span.start, end)
        val text = own.joinToString("\n") { it.text }
        // No title of its own: its first line that isn't a heading, a yield or an amount.
        val title = span.title?.text
            ?: (span.start until end).firstOrNull { kinds[it] == Kind.OTHER || kinds[it] == Kind.SENTENCE }?.let { lines[it].text.take(TextRecipe.MAX_TITLE) }
            ?: own.first().text.take(TextRecipe.MAX_TITLE)
        val ingredients = (span.block).count { kinds[it] == Kind.INGREDIENT }
        val hasSteps = (span.block.last + 1 until end).any { kinds[it].isStep }
        val sure = span.title?.strong == true && ingredients >= MIN_INGREDIENTS && hasSteps && TextRecipe.read(text, title) != null
        return FoundRecipe(
            title = title,
            firstPage = own.firstNotNullOfOrNull { it.page },
            lastPage = own.lastOrNull { it.page != null }?.page,
            text = text,
            sure = sure,
        )
    }
}
