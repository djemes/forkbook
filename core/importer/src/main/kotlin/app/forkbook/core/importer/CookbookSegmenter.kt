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
 * page numbers go first and wrapped lines are joined ([BookLines]). Then each block of ingredients is a recipe, unless
 * no steps came since the last one (then it's that recipe's next group), and its title is the nearest title-like line
 * above it, past the yield, the times and the headnote. A recipe ends where the next one's title starts, or at a page
 * break where its steps don't go on.
 */
object CookbookSegmenter {

    private const val MIN_INGREDIENTS = 2
    private const val MAX_GAP = 3

    fun split(pages: List<BookPage>): List<FoundRecipe> {
        val lines = BookLines.read(pages)
        if (lines.isEmpty()) return emptyList()
        val kinds = lines.map { LineKinds.kind(it.text) }
        val recipes = mutableListOf<Span>()
        var previousEnd = 0
        for (block in blocks(kinds)) {
            span(lines, kinds, block, previousEnd, first = recipes.isEmpty())?.let { recipes += it }
            previousEnd = block.last + 1
        }
        return recipes.mapIndexed { i, span ->
            val limit = recipes.getOrNull(i + 1)?.start ?: lines.size
            found(lines, kinds, span, end(lines, kinds, span, limit))
        }
    }

    /** Pasted text: one page with no number. */
    fun split(text: String): List<FoundRecipe> = split(listOf(BookPage(null, text)))

    private class Title(val index: Int, val text: String, val strong: Boolean)

    private class Span(val start: Int, val block: IntRange, val title: Title?)

    /**
     * The recipe [block] starts, or null when it's more of the one above: no steps since that one's ingredients (its
     * next group, "For the salsa"), or no title of its own and not at the top of a page.
     */
    private fun span(lines: List<BookLine>, kinds: List<LineKind>, block: IntRange, previousEnd: Int, first: Boolean): Span? {
        if (!first && (previousEnd until block.first).none { kinds[it].isStep }) return null
        val title = title(lines, kinds, from = previousEnd, before = block.first)
        if (title == null && !first && !BookLines.nearPageTop(lines, block.first)) return null
        return Span(start = title?.index ?: block.first, block = block, title = title)
    }

    /**
     * Each run of ingredients: from an "Ingredients" heading, or two ingredient lines close together, to the first
     * step, steps heading or sentence. Short lines inside it stay in it ("For the salsa", "Salt and pepper").
     */
    private fun blocks(kinds: List<LineKind>): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var i = 0
        while (i < kinds.size) {
            if (startsBlock(kinds, i)) {
                val end = blockEnd(kinds, i)
                val count = (i..end).count { kinds[it] == LineKind.INGREDIENT }
                if (count >= MIN_INGREDIENTS || kinds[i] == LineKind.INGREDIENTS_HEADING && count >= 1) out += i..end
                i = end
            }
            i++
        }
        return out
    }

    private fun startsBlock(kinds: List<LineKind>, i: Int) = kinds[i] == LineKind.INGREDIENTS_HEADING ||
        (kinds[i] == LineKind.INGREDIENT && (i + 1..minOf(i + 2, kinds.lastIndex)).any { kinds[it] == LineKind.INGREDIENT })

    /** The block's last ingredient: past a few lines with none, or at a step, the block is over. */
    private fun blockEnd(kinds: List<LineKind>, start: Int): Int {
        var end = start
        var j = start + 1
        while (j < kinds.size && j - end <= MAX_GAP && kinds[j].inBlock) {
            if (kinds[j] == LineKind.INGREDIENT) end = j
            j++
        }
        return end
    }

    /** The nearest title-like line above [before], past the yield, the times and the headnote, never above [from]. */
    private fun title(lines: List<BookLine>, kinds: List<LineKind>, from: Int, before: Int): Title? {
        // A numbered step or a steps heading is the recipe above: no title past it.
        val j = (before - 1 downTo from)
            .takeWhile { kinds[it] != LineKind.STEP && kinds[it] != LineKind.STEPS_HEADING }
            .firstOrNull { kinds[it] == LineKind.OTHER && LineKinds.titleShape(lines[it].text) } ?: return null
        val text = lines[j].text
        val above = lines.getOrNull(j - 1)
        val opensABlock = j == from || lines[j].pageStart || above == null || kinds[j - 1].isStep ||
            LineKinds.SENTENCE_END.containsMatchIn(above.text) || above.page != lines[j].page
        return Title(j, text, strong = LineKinds.titleCase(text) || opensABlock)
    }

    /**
     * The line after the recipe's last. Once its steps have started, a page break ends it unless the next page goes
     * on with them: the next numbered step, a sentence that carries on, or a steps heading.
     */
    private fun end(lines: List<BookLine>, kinds: List<LineKind>, span: Span, limit: Int): Int {
        var lastNumber = 0
        var stepsStarted = false
        for (i in span.block.last + 1 until limit) {
            val line = lines[i]
            val number = TextRecipe.NUMBERED.find(line.text)?.value?.filter(Char::isDigit)?.toIntOrNull()
            if (line.pageStart && stepsStarted) {
                val carriesOn = number == null && lastNumber == 0 && !LineKinds.SENTENCE_END.containsMatchIn(lines[i - 1].text)
                val goesOn = kinds[i] == LineKind.STEPS_HEADING || number == lastNumber + 1 || carriesOn || line.text.first().isLowerCase()
                if (!goesOn) return i
            }
            if (kinds[i].isStep) stepsStarted = true
            number?.let { lastNumber = it }
        }
        return limit
    }

    private fun found(lines: List<BookLine>, kinds: List<LineKind>, span: Span, end: Int): FoundRecipe {
        val own = lines.subList(span.start, end)
        val text = own.joinToString("\n") { it.text }
        // No title of its own: its first line that isn't a heading, a yield or an amount.
        val title = span.title?.text
            ?: (span.start until end).firstOrNull { kinds[it] == LineKind.OTHER || kinds[it] == LineKind.SENTENCE }
                ?.let { lines[it].text.take(TextRecipe.MAX_TITLE) }
            ?: own.first().text.take(TextRecipe.MAX_TITLE)
        val ingredients = span.block.count { kinds[it] == LineKind.INGREDIENT }
        val hasSteps = (span.block.last + 1 until end).any { kinds[it].isStep }
        // Sure is about being a recipe, not about the rules reading it: an AI can read what they can't.
        val sure = span.title?.strong == true && ingredients >= MIN_INGREDIENTS && hasSteps
        return FoundRecipe(
            title = title,
            firstPage = own.firstNotNullOfOrNull { it.page },
            lastPage = own.lastOrNull { it.page != null }?.page,
            text = text,
            sure = sure,
        )
    }
}
